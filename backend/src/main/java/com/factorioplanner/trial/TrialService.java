package com.factorioplanner.trial;

import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.common.BackgroundQueue;
import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.common.NotFoundException;
import com.factorioplanner.gamedata.DatasetRegistry;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.trial.TrialController.TrialRequest;
import com.factorioplanner.trial.TrialStatus.Stage;
import com.factorioplanner.world.GameLibrary;
import com.factorioplanner.world.GameVersion;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Future;

/** Tries blueprints one after another in the background. Results are kept until the program is closed. */
@Service
class TrialService {

    private static final Logger log = LoggerFactory.getLogger(TrialService.class);
    private static final int KEPT = 20;
    /** Each holds a whole blueprint and may take twenty minutes. */
    private static final int LONGEST_QUEUE = 10;

    private final GameLibrary library;
    private final TrialRunner runner;
    private final DatasetRegistry datasets;
    private final ProductionCalculator calculator;
    private final TrialProperties properties;
    private final BackgroundQueue queue = new BackgroundQueue("trials", LONGEST_QUEUE);
    /** From the oldest. Guarded by itself, like the work. */
    private final Map<UUID, TrialStatus> trials = new LinkedHashMap<>();
    /** The blueprints of these trials. */
    private final Map<UUID, String> texts = new HashMap<>();
    private final Map<UUID, Future<?>> work = new LinkedHashMap<>();

    TrialService(GameLibrary library, TrialRunner runner, DatasetRegistry datasets, ProductionCalculator calculator, TrialProperties properties) {
        this.library = library;
        this.runner = runner;
        this.datasets = datasets;
        this.calculator = calculator;
        this.properties = properties;
    }

    @PreDestroy
    void stop() {
        queue.close();
    }

    TrialStatus start(TrialRequest request) {
        GameDataset dataset = datasets.get(request.plan().datasetId());
        request.ports().forEach(p -> dataset.item(p.itemId()));
        request.stocks().forEach(s -> dataset.item(s.itemId()));
        TrialCase trial = new TrialCase(dataset, request, calculator.calculate(dataset, request.plan()));
        if (trial.goals().isEmpty()) {
            throw new InvalidRequestException("Z tego blueprintu nic nie wychodzi, więc nie ma czego mierzyć.", List.of());
        }
        TrialStatus status = new TrialStatus(UUID.randomUUID(), Stage.WAITING, 0, properties.gameMinutes(), trial.goals(), null, null);
        synchronized (trials) {
            // First, because a full queue refuses it. The work cannot show anything before this block ends.
            work.put(status.id(), queue.submit(() -> run(dataset, trial, status)));
            trials.put(status.id(), status);
            List<UUID> old = trials.values().stream().filter(t -> t.stage().isOver()).map(TrialStatus::id).toList();
            old.stream().limit(Math.max(0, trials.size() - KEPT)).forEach(trials::remove);
            texts.keySet().retainAll(trials.keySet());
            texts.put(status.id(), request.text());
        }
        return status;
    }

    /** Runs when the games before it have ended. */
    Future<?> enqueue(Runnable task) {
        return queue.submit(task);
    }

    /** Keeps the result of a game that was played for something else, so that it can be read like any other. */
    void keep(TrialStatus status, String text) {
        synchronized (trials) {
            trials.put(status.id(), status);
            texts.put(status.id(), text);
        }
    }

    /** @param text the blueprint that was tried */
    record Tried(String text, TrialStatus status) {
    }

    /** Ends the trial and returns its report. Empty when it has none yet. */
    Optional<Tried> finish(UUID id) {
        synchronized (trials) {
            TrialStatus status = trials.get(id);
            String text = texts.get(id);
            stop(id);
            return status == null || status.report() == null ? Optional.empty() : Optional.of(new Tried(text, status));
        }
    }

    private void run(GameDataset dataset, TrialCase trial, TrialStatus status) {
        try {
            Path game = library.find(GameVersion.find(dataset.content().gameVersion()).orElseThrow(), () -> show(status.at(Stage.DOWNLOADING_GAME)));
            show(runner.run(game, dataset, trial, status, true, this::show));
        } catch (InvalidRequestException e) {
            show(status.failed(e.getMessage()));
        } catch (IOException e) {
            log.warn("Could not try a blueprint", e);
            show(status.failed("Nie udało się pobrać albo uruchomić Factorio. Sprawdź połączenie z internetem i miejsce na dysku, a potem spróbuj ponownie."));
        } catch (InterruptedException e) {
            log.debug("A trial was stopped");
        } catch (RuntimeException | Error e) {
            log.error("Could not try a blueprint", e);
            show(status.failed("Wystąpił nieoczekiwany błąd podczas próby. Szczegóły są w logach backendu."));
        } finally {
            synchronized (trials) {
                work.remove(status.id());
            }
        }
    }

    /** A trial that the player stopped in the meantime stays removed. */
    private void show(TrialStatus status) {
        synchronized (trials) {
            trials.computeIfPresent(status.id(), (id, old) -> status);
        }
    }

    TrialStatus get(UUID id) {
        synchronized (trials) {
            TrialStatus status = trials.get(id);
            if (status == null) {
                throw new NotFoundException("Nie ma już tej próby. Uruchom ją jeszcze raz.");
            }
            return status;
        }
    }

    void stop(UUID id) {
        synchronized (trials) {
            trials.remove(id);
            texts.remove(id);
            Future<?> running = work.remove(id);
            if (running != null) {
                running.cancel(true);
            }
        }
    }
}
