package com.factorioplanner.world;

import com.factorioplanner.common.BackgroundQueue;
import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.common.NotFoundException;
import com.factorioplanner.gamedata.DatasetRegistry;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.world.WorldBase.BaseBlueprint;
import com.factorioplanner.world.WorldBase.BaseSummary;
import com.factorioplanner.world.WorldBase.Placement;
import com.factorioplanner.world.WorldController.PlacementRequest;
import com.factorioplanner.world.WorldPlan.PlannedWorld;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;

/** Reads uploaded worlds one after another in the background and keeps the results. */
@Service
class WorldService {

    private static final Logger log = LoggerFactory.getLogger(WorldService.class);
    private static final int LONGEST_NAME = 200;
    /** Each keeps a save of up to 500 MB on the disk. */
    private static final int LONGEST_QUEUE = 5;

    enum Stage {
        WAITING, DOWNLOADING_GAME, OPENING, WATCHING, DONE, FAILED
    }

    /**
     * @param progress part of the current stage, from 0 to 1; {@code null} when it is not known
     * @param problem  why it failed
     */
    record WorldStatus(UUID id, String name, Instant createdAt, Stage stage, Double progress, String problem) {

        WorldStatus at(Stage next, Double part) {
            return new WorldStatus(id, name, createdAt, next, part, null);
        }

        WorldStatus failed(String reason) {
            return new WorldStatus(id, name, createdAt, Stage.FAILED, null, reason);
        }
    }

    /** What is needed to draw the map; the rest is in the review. */
    record WorldMap(List<WorldCensus.NamedEntity> names, List<double[]> drawing, List<MapMachine> machines) {
    }

    /** @param state the largest part of its time: working, blocked, starved, noPower or idle */
    record MapMachine(int surface, String name, String recipeId, double x, double y, int width, int height, String state, double working) {
    }

    private final GameLibrary library;
    private final GameRunner runner;
    private final WorldRepository repository;
    private final DatasetRegistry datasets;
    private final WorldAssessor assessor;
    private final WorldPlan planner;
    private final PowerSurvey powerSurvey;
    private final Clock clock;
    private final BackgroundQueue queue = new BackgroundQueue("worlds", LONGEST_QUEUE);
    /** Worlds that are not in the database: waiting, being read or failed. */
    private final Map<UUID, WorldStatus> open = new ConcurrentHashMap<>();
    private final Map<UUID, Reading> readings = new ConcurrentHashMap<>();
    /** Serializes registering a saved file with closing the queue. */
    private final Object lifecycle = new Object();

    /** @param save the copy of the uploaded file */
    private record Reading(Future<?> work, Path save) {
    }

    WorldService(GameLibrary library, GameRunner runner, WorldRepository repository, DatasetRegistry datasets, WorldAssessor assessor,
                 WorldPlan planner, PowerSurvey powerSurvey, Clock clock) {
        this.library = library;
        this.runner = runner;
        this.repository = repository;
        this.datasets = datasets;
        this.assessor = assessor;
        this.planner = planner;
        this.powerSurvey = powerSurvey;
        this.clock = clock;
    }

    @PreDestroy
    void stop() {
        synchronized (lifecycle) {
            queue.close();
            // The worker's finally block handles active work. A discarded task never gets there.
            readings.forEach((id, reading) -> {
                if (reading.work().isCancelled() && readings.remove(id, reading)) {
                    delete(reading.save());
                }
            });
            open.clear();
        }
    }

    /** Takes a save, or a file written by the export mod, which needs no game to be read. */
    WorldStatus add(String fileName, InputStream content) throws IOException {
        String name = nameOf(fileName);
        WorldStatus status = new WorldStatus(UUID.randomUUID(), name, clock.instant(), Stage.WAITING, null, null);
        if (fileName.toLowerCase(Locale.ROOT).endsWith(".json")) {
            repository.save(entry(status, CensusFile.read(content), List.of()));
            return status.at(Stage.DONE, null);
        }
        Path save = Files.createTempFile("factorio-save-", ".zip");
        try {
            Files.copy(content, save, StandardCopyOption.REPLACE_EXISTING);
            SaveFile header = SaveFile.read(save);
            synchronized (lifecycle) {
                open.put(status.id(), status);
                // In one step, so that work that ends at once does not leave its entry behind.
                readings.compute(status.id(), (id, none) -> new Reading(queue.submit(() -> read(status, header, save)), save));
            }
        } catch (IOException | RuntimeException e) {
            open.remove(status.id());
            delete(save);
            throw e;
        }
        return status;
    }

    private static String nameOf(String fileName) {
        String name = fileName.replaceFirst("^.*[/\\\\]", "").replaceFirst("(?i)\\.(zip|json)$", "").strip();
        return name.isEmpty() ? "Świat bez nazwy" : name.substring(0, Math.min(LONGEST_NAME, name.length()));
    }

    private void read(WorldStatus status, SaveFile header, Path save) {
        try {
            Path game = library.find(header.version(), () -> show(status.at(Stage.DOWNLOADING_GAME, null)));
            show(status.at(Stage.OPENING, null));
            WorldCensus census = runner.run(game, header, save, part -> show(status.at(Stage.WATCHING, part)));
            keep(status, census, header.otherMods());
        } catch (InvalidRequestException e) {
            show(status.failed(e.getMessage()));
        } catch (IOException e) {
            log.warn("Could not read a world", e);
            show(status.failed("Nie udało się pobrać albo uruchomić Factorio. Sprawdź połączenie z internetem i miejsce na dysku, a potem spróbuj ponownie."));
        } catch (InterruptedException e) {
            log.debug("Reading a world was stopped");
        } catch (RuntimeException | Error e) {
            log.error("Could not read a world", e);
            show(status.failed("Wystąpił nieoczekiwany błąd przy odczycie świata. Szczegóły są w logach backendu."));
        } finally {
            readings.remove(status.id());
            delete(save);
        }
    }

    private static void delete(Path save) {
        try {
            Files.deleteIfExists(save);
        } catch (IOException e) {
            log.warn("Could not delete {}", save, e);
        }
    }

    /** A world removed by the user in the meantime stays removed. */
    private void show(WorldStatus status) {
        open.computeIfPresent(status.id(), (id, old) -> status);
    }

    /** Moves the world to the database, in one step for {@link #delete}: it finds the world in one of the two places. */
    private void keep(WorldStatus status, WorldCensus census, List<String> missingMods) {
        WorldEntry entry = entry(status, census, missingMods);
        open.computeIfPresent(status.id(), (id, old) -> {
            repository.save(entry);
            return null;
        });
    }

    private static WorldEntry entry(WorldStatus status, WorldCensus census, List<String> missingMods) {
        return new WorldEntry(status.id(), status.name(), String.join("\n", missingMods), CensusFile.pack(census), status.createdAt());
    }

    List<WorldStatus> list() {
        // Copied before the database is read: a world that moves there in the meantime is not lost, only listed once.
        Map<UUID, WorldStatus> worlds = new HashMap<>(open);
        repository.titles().forEach(t -> worlds.put(t.id(), new WorldStatus(t.id(), t.name(), t.createdAt(), Stage.DONE, null, null)));
        List<WorldStatus> all = new ArrayList<>(worlds.values());
        all.sort((a, b) -> b.createdAt().compareTo(a.createdAt()));
        return all;
    }

    WorldReview review(UUID id) {
        WorldEntry entry = entry(id);
        WorldCensus census = CensusFile.unpack(entry.census);
        return assessor.assess(dataset(census), census, entry.missingMods.lines().toList());
    }

    PowerNeed power(UUID id) {
        WorldCensus census = CensusFile.unpack(entry(id).census);
        return powerSurvey.read(dataset(census), census);
    }

    WorldMap map(UUID id) {
        WorldCensus census = CensusFile.unpack(entry(id).census);
        return new WorldMap(census.names(), census.drawing(), census.machines().stream().map(m -> {
            MachineTime time = MachineTime.of(m);
            return new MapMachine(m.surface(), m.name(), m.recipe(), m.x(), m.y(), m.width(), m.height(), time.mostly(), time.working());
        }).toList());
    }

    /** @param withLayout {@code false} for the settings alone, to plan something new for this world */
    PlannedWorld plan(UUID id, int surface, boolean withLayout) {
        WorldCensus census = CensusFile.unpack(entry(id).census);
        requireSurface(census, surface);
        return withLayout ? planner.draw(dataset(census), census, surface) : planner.settings(dataset(census), census, surface);
    }

    BaseSummary base(UUID id, int surface) {
        return base(entry(id), surface).summary();
    }

    BaseBlueprint blueprint(UUID id, int surface, String flooringId) {
        WorldEntry entry = entry(id);
        return base(entry, surface).blueprint(entry.name, flooringId);
    }

    Placement place(UUID id, PlacementRequest request) {
        WorldCensus.Place chosen = request.x() == null || request.y() == null ? null : new WorldCensus.Place(request.x(), request.y());
        return base(entry(id), request.surface()).place(request.name(), request.text(), request.withBase(), request.flooringId(), chosen);
    }

    private WorldBase base(WorldEntry entry, int surface) {
        WorldCensus census = CensusFile.unpack(entry.census);
        requireSurface(census, surface);
        return new WorldBase(dataset(census), census, surface);
    }

    private static void requireSurface(WorldCensus census, int surface) {
        if (surface < 0 || surface >= census.surfaces().size()) {
            throw new NotFoundException("W tym świecie nie ma takiego miejsca.");
        }
    }

    @Transactional
    void delete(UUID id) {
        synchronized (lifecycle) {
            open.remove(id);
            Reading reading = readings.remove(id);
            if (reading != null) {
                reading.work().cancel(true);
                // Work that has not begun will never delete it.
                delete(reading.save());
            }
        }
        repository.remove(id);
    }

    private WorldEntry entry(UUID id) {
        return repository.findById(id).orElseThrow(() -> new NotFoundException("Nie ma już tego świata. Wgraj go jeszcze raz."));
    }

    private GameDataset dataset(WorldCensus census) {
        return datasets.get(WorldAssessor.datasetFor(census));
    }
}
