package com.factorioplanner.trial;

import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.blueprint.BlueprintPress;
import com.factorioplanner.blueprint.BlueprintPress.CheckedBlueprint;
import com.factorioplanner.blueprint.BlueprintPress.ExportRequest;
import com.factorioplanner.calculation.CalculationResult;
import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.common.NotFoundException;
import com.factorioplanner.gamedata.DatasetRegistry;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.trial.RepairController.RepairRequest;
import com.factorioplanner.trial.RepairStatus.Stage;
import com.factorioplanner.trial.TrialController.TrialRequest;
import com.factorioplanner.world.GameLibrary;
import com.factorioplanner.world.GameVersion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Future;
import java.util.function.Consumer;

/** Repairs factories in the background, one after another and never while a trial is played. Results are kept until the program is closed. */
@Service
class RepairService {

    private static final Logger log = LoggerFactory.getLogger(RepairService.class);
    /** Each has a whole blueprint. */
    private static final int KEPT = 3;

    private final GameLibrary library;
    private final TrialRunner runner;
    private final TrialService trials;
    private final BlueprintPress press;
    private final DatasetRegistry datasets;
    private final ProductionCalculator calculator;
    private final TrialProperties properties;

    /** @param blueprint the repaired one, once it is there */
    private record Job(RepairStatus status, CheckedBlueprint blueprint) {
    }

    /** From the oldest. Guarded by itself, like the work. */
    private final Map<UUID, Job> jobs = new LinkedHashMap<>();
    private final Map<UUID, Future<?>> work = new LinkedHashMap<>();

    RepairService(GameLibrary library, TrialRunner runner, TrialService trials, BlueprintPress press, DatasetRegistry datasets, ProductionCalculator calculator,
                  TrialProperties properties) {
        this.library = library;
        this.runner = runner;
        this.trials = trials;
        this.press = press;
        this.datasets = datasets;
        this.calculator = calculator;
        this.properties = properties;
    }

    RepairStatus start(RepairRequest request) {
        if (request.supply() == Supply.REDUCED) {
            throw new InvalidRequestException("Przy mniejszych dostawach fabryka nie zrobi całego planu, choćby była bez błędów. Wybierz inne surowce w próbie.", List.of());
        }
        GameDataset dataset = datasets.get(request.factory().plan().datasetId());
        CalculationResult calculated = calculator.calculate(dataset, request.factory().plan());
        // Its second game would only keep the repair waiting.
        TrialService.Tried tried = request.trialId() == null ? null : trials.finish(request.trialId()).orElse(null);
        RepairStatus status = new RepairStatus(UUID.randomUUID(), Stage.WAITING, properties.repairAttempts(), null, List.of(), null, null);
        synchronized (jobs) {
            // First, because a full queue refuses it. The work cannot show anything before this block ends.
            work.put(status.id(), trials.enqueue(() -> run(dataset, calculated, request, tried, status)));
            jobs.put(status.id(), new Job(status, null));
            List<UUID> old = jobs.values().stream().map(Job::status).filter(s -> s.stage().isOver()).map(RepairStatus::id).toList();
            old.stream().limit(Math.max(0, jobs.size() - KEPT)).forEach(jobs::remove);
        }
        return status;
    }

    private void run(GameDataset dataset, CalculationResult calculated, RepairRequest request, TrialService.Tried tried, RepairStatus waiting) {
        try {
            Path game = library.find(GameVersion.find(dataset.content().gameVersion()).orElseThrow(), () -> show(waiting.at(Stage.DOWNLOADING_GAME, null, List.of()), null));
            Repair.Workshop workshop = new Repair.Workshop() {
                @Override
                public CheckedBlueprint export(ExportRequest factory) {
                    return press.export(factory.withoutOptimization());
                }

                @Override
                public TrialStatus known(ExportedBlueprint blueprint) {
                    return tried != null && tried.text().equals(blueprint.text()) ? tried.status() : null;
                }

                @Override
                public TrialStatus play(TrialRequest blueprint, Consumer<TrialStatus> onChange) throws IOException, InterruptedException {
                    TrialCase trial = new TrialCase(dataset, blueprint, calculated);
                    if (trial.goals().isEmpty()) {
                        throw new InvalidRequestException("Z tego blueprintu nic nie wychodzi, więc nie ma czego mierzyć.", List.of());
                    }
                    TrialStatus start = new TrialStatus(UUID.randomUUID(), TrialStatus.Stage.WAITING, 0, properties.gameMinutes(), trial.goals(), null, null);
                    return runner.run(game, dataset, trial, start, false, onChange);
                }
            };
            // The last status comes with the blueprint, so nobody can see one without the other.
            RepairStatus[] last = {waiting};
            Repair.Built best = new Repair(dataset, calculated, request.factory(), request.supply(), waiting, workshop, status -> {
                last[0] = status;
                if (!status.stage().isOver()) {
                    show(status, null);
                }
            }).run();
            if (best.trial() != null) {
                trials.keep(best.trial(), best.blueprint().blueprint().text());
            }
            show(last[0], best.blueprint());
        } catch (InvalidRequestException e) {
            fail(waiting, e.getMessage());
        } catch (IOException e) {
            log.warn("Could not repair a factory", e);
            fail(waiting, "Nie udało się pobrać albo uruchomić Factorio. Sprawdź połączenie z internetem i miejsce na dysku, a potem spróbuj ponownie.");
        } catch (InterruptedException e) {
            log.debug("A repair was stopped");
        } catch (RuntimeException | Error e) {
            log.error("Could not repair a factory", e);
            fail(waiting, "Wystąpił nieoczekiwany błąd podczas naprawy. Szczegóły są w logach backendu.");
        } finally {
            synchronized (jobs) {
                work.remove(waiting.id());
            }
        }
    }

    private void fail(RepairStatus status, String reason) {
        show(status.failed(reason), null);
    }

    /** A repair that the player stopped in the meantime stays removed. */
    private void show(RepairStatus status, CheckedBlueprint blueprint) {
        synchronized (jobs) {
            jobs.computeIfPresent(status.id(), (id, old) -> new Job(status, blueprint));
        }
    }

    RepairStatus get(UUID id) {
        return job(id).status();
    }

    CheckedBlueprint blueprint(UUID id) {
        CheckedBlueprint blueprint = job(id).blueprint();
        if (blueprint == null) {
            throw new NotFoundException("Ta naprawa nie ma jeszcze blueprintu.");
        }
        return blueprint;
    }

    private Job job(UUID id) {
        synchronized (jobs) {
            Job job = jobs.get(id);
            if (job == null) {
                throw new NotFoundException("Nie ma już tej naprawy. Uruchom ją jeszcze raz.");
            }
            return job;
        }
    }

    void stop(UUID id) {
        synchronized (jobs) {
            jobs.remove(id);
            Future<?> running = work.remove(id);
            if (running != null) {
                running.cancel(true);
            }
        }
    }
}
