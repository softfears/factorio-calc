package com.factorioplanner.trial;

import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.trial.TrialStatus.Product;
import com.factorioplanner.trial.TrialStatus.Report;
import com.factorioplanner.world.CensusFile;
import com.factorioplanner.world.ExportMod;
import com.factorioplanner.world.GameSession;
import com.factorioplanner.world.GameVersion;
import com.factorioplanner.world.WorldAssessor;
import com.factorioplanner.world.WorldCensus;
import com.factorioplanner.world.WorldCensus.Place;
import com.factorioplanner.world.WorldReview;
import com.factorioplanner.world.WorldReview.Finding;
import com.factorioplanner.world.WorldReview.FindingKind;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Stream;

/** Builds a blueprint in an empty world of the real game and plays it until it reaches its plan or its time is over. */
@Component
class TrialRunner {

    private static final Logger log = LoggerFactory.getLogger(TrialRunner.class);
    private static final String MOD = "factory-planner-trial";
    private static final String SPACE_AGE = "SPACE_AGE";
    private static final Duration PREPARATION = Duration.ofMinutes(3);
    /** Length of a measurement, as in the mod. */
    private static final int WINDOW_MINUTES = 5;
    private static final double TICKS_PER_MINUTE = 3600;
    /** Problems of a factory that is short of something. The rest says nothing about why a new one stays below its plan. */
    private static final Set<FindingKind> CAUSES = Set.of(FindingKind.NOT_PRODUCED, FindingKind.TOO_FEW_MACHINES, FindingKind.NOT_DELIVERED,
            FindingKind.BY_PRODUCT_BLOCKED, FindingKind.LOOP_EMPTY, FindingKind.NO_POWER, FindingKind.NO_FUEL, FindingKind.NO_RECIPE,
            FindingKind.BUILDING_FAULT);
    private static final Set<String> HARMLESS_FAULTS = Set.of("no_modules", "no_ammo");

    private final TrialProperties properties;
    private final WorldAssessor assessor;
    private final ObjectMapper json = new ObjectMapper();

    TrialRunner(TrialProperties properties, WorldAssessor assessor) {
        this.properties = properties;
        this.assessor = assessor;
    }

    /**
     * Plays twice. First with something on the belts, which soon shows whether the factory works. Then from empty belts, as
     * the player will start it: that takes longer, but tells how long the start takes or how much a faulty factory makes, and
     * has the last word.
     *
     * @param measuresFaulty whether a factory that the first game finds faulty is played from empty belts too, for the exact result
     * @param onChange       gets the newest measurements
     */
    TrialStatus run(Path game, GameDataset dataset, TrialCase trial, TrialStatus waiting, boolean measuresFaulty, Consumer<TrialStatus> onChange)
            throws IOException, InterruptedException {
        onChange.accept(waiting.at(TrialStatus.Stage.BUILDING));
        Played quick = play(game, dataset, trial, trial.hasStock(), (minutes, products) -> onChange.accept(waiting.after(minutes, products)));
        TrialStatus first = waiting.done(quick.minutes(), quick.products(), quick.report());
        if (!quick.report().isComplete() || !quick.report().works() && !measuresFaulty) {
            return first;
        }
        if (!trial.hasStock()) {
            return quick.report().works() ? waiting.done(quick.minutes(), quick.products(), quick.report().startingFor(quick.minutes())) : first;
        }
        onChange.accept(first.starting(0));
        try {
            Played whole = play(game, dataset, trial, false, (minutes, products) -> onChange.accept(first.starting(minutes)));
            if (whole.report().works()) {
                return waiting.done(whole.minutes(), whole.products(), whole.report().startingFor(whole.minutes()));
            }
            // Out of time it may still be filling its belts, which proves nothing against the first game.
            boolean hasSettled = whole.report().isComplete() && whole.minutes() < properties.gameMinutes();
            return hasSettled ? waiting.done(whole.minutes(), whole.products(), whole.report()) : first;
        } catch (IOException | InvalidRequestException e) {
            log.warn("The factory could not be measured from its start", e);
            return first;
        }
    }

    /**
     * Checks sustained production from empty belts and machine inventories, without the usual
     * fast, pre-stocked trial or its fallback. A successful report cannot come from that fallback.
     */
    TrialStatus runCold(Path game, GameDataset dataset, TrialCase trial, TrialStatus waiting,
                        int requiredWindows, Consumer<TrialStatus> onChange) throws IOException, InterruptedException {
        onChange.accept(waiting.at(TrialStatus.Stage.BUILDING));
        Played result = play(game, dataset, trial, false, requiredWindows,
                (minutes, products) -> onChange.accept(waiting.after(minutes, products)));
        return waiting.done(result.minutes(), result.products(), result.report().works()
                ? result.report().startingFor(result.minutes()) : result.report());
    }

    private record Played(int minutes, List<Product> products, Report report) {
    }

    private Played play(Path game, GameDataset dataset, TrialCase trial, boolean isStocked, BiConsumer<Double, List<Product>> onChange) throws IOException, InterruptedException {
        return play(game, dataset, trial, isStocked, 1, onChange);
    }

    private Played play(Path game, GameDataset dataset, TrialCase trial, boolean isStocked, int requiredWindows,
                        BiConsumer<Double, List<Product>> onChange) throws IOException, InterruptedException {
        try (GameSession session = new GameSession(game)) {
            GameVersion version = version(session, dataset);
            install(session, dataset, trial, isStocked, version, requiredWindows);
            Path save = session.folder().resolve("trial.zip");
            String created = session.run(List.of("--create", save.toString()), PREPARATION, u -> { }, () -> false);
            Path folder = session.output().resolve("trial");
            if (!GameSession.isFinished(folder.resolve("built.json")) || !Files.isRegularFile(save)) {
                throw failure(created, folder);
            }
            onChange.accept(0.0, trial.goals());
            Path end = folder.resolve("done.json");
            // The export mod writes in the same tick, but maybe after the end.
            Path census = session.output().resolve("factory-planner").resolve("world.json");
            String output = session.play(save, (int) (properties.gameMinutes() * TICKS_PER_MINUTE), properties.timeLimit(),
                    part -> onChange.accept(part * properties.gameMinutes(), measured(trial, windows(folder))),
                    () -> GameSession.isFinished(end) && (json(end).path("works").asBoolean() || GameSession.isFinished(census)));
            List<JsonNode> windows = windows(folder);
            if (windows.isEmpty()) {
                if (output.contains("Error")) {
                    throw failure(output, folder);
                }
                throw new InvalidRequestException("Ta fabryka jest tak duża, że gra nie zdążyła rozegrać nawet pięciu minut. Wypróbuj mniejszą.", List.of());
            }
            boolean works = json(end).path("works").asBoolean();
            WorldReview review = works || !GameSession.isFinished(census) ? null : review(dataset, census);
            return new Played(windows.getLast().path("minutes").asInt(), measured(trial, windows),
                    report(trial, json(folder.resolve("built.json")), windows.getLast(), works, json(end).path("lacking").asText(null), GameSession.isFinished(end), version, review));
        }
    }

    private GameVersion version(GameSession session, GameDataset dataset) throws IOException, InterruptedException {
        GameVersion planned = GameVersion.find(dataset.content().gameVersion()).orElseThrow();
        GameVersion version = GameVersion.find(session.run(List.of("--version"), PREPARATION, u -> { }, () -> false))
                .orElseThrow(() -> new InvalidRequestException("Factorio nie uruchomiło się. Szczegóły są w logach backendu.", List.of()));
        if (version.major() != planned.major()) {
            throw new InvalidRequestException("Ten plan jest dla Factorio " + planned.series() + ", a na tym komputerze jest wersja " + version
                    + ". Nie da się go w niej wypróbować.", List.of());
        }
        if (SPACE_AGE.equals(dataset.content().variant()) && !session.has("space-age")) {
            throw new InvalidRequestException("Ten plan potrzebuje dodatku Space Age, a Factorio na tym komputerze go nie ma.", List.of());
        }
        return version;
    }

    private void install(GameSession session, GameDataset dataset, TrialCase trial, boolean isStocked, GameVersion version, int requiredWindows) throws IOException {
        Path folder = Files.createDirectories(session.mods().resolve(MOD));
        Files.writeString(folder.resolve("info.json"), """
                {"name": "%s", "version": "1.0.0", "title": "Factory Planner: trial", "author": "Factory Planner",
                 "factorio_version": "%s", "dependencies": ["base", "%s"]}
                """.formatted(MOD, version.series(), ExportMod.NAME));
        for (String file : List.of("data.lua", "control.lua")) {
            Files.writeString(folder.resolve(file), new ClassPathResource("blueprint-trial/" + file).getContentAsString(StandardCharsets.UTF_8));
        }
        Files.writeString(folder.resolve("case.lua"), trial.lua(properties.gameMinutes(), isStocked, requiredWindows));
        ExportMod.installWaiting(session.mods(), version, WINDOW_MINUTES);
        session.enable(List.of(MOD, ExportMod.NAME), part -> SPACE_AGE.equals(dataset.content().variant()));
    }

    private JsonNode json(Path file) {
        try {
            return GameSession.isFinished(file) ? json.readTree(file.toFile()) : json.createObjectNode();
        } catch (IOException e) {
            return json.createObjectNode();
        }
    }

    /** From the first to the last. */
    private List<JsonNode> windows(Path folder) {
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(f -> f.getFileName().toString().startsWith("window-")).map(this::json).filter(w -> w.has("minutes"))
                    .sorted(Comparator.comparingInt(w -> w.path("minutes").asInt())).toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    static List<Product> measured(TrialCase trial, List<JsonNode> windows) {
        if (windows.isEmpty()) {
            return trial.goals();
        }
        JsonNode moved = windows.getLast().path("moved");
        return trial.goals().stream().map(g -> new Product(g.itemId(), g.kind(), g.planned(), moved.path(TrialCase.key(g)).asDouble())).toList();
    }

    private WorldReview review(GameDataset dataset, Path census) throws IOException {
        try (InputStream input = Files.newInputStream(census)) {
            WorldCensus seen = CensusFile.read(input);
            return assessor.assess(dataset, seen, List.of());
        }
    }

    static Report report(TrialCase trial, JsonNode built, JsonNode window, boolean works, String lacking, boolean isComplete, GameVersion version, WorldReview review) {
        Map<String, Integer> notBuilt = new LinkedHashMap<>();
        built.path("failed").properties().forEach(e -> notBuilt.put(e.getKey(), e.getValue().asInt()));
        Map<String, Double> shortItems = new TreeMap<>();
        if (!works) {
            window.path("short").properties().forEach(e -> shortItems.put(e.getKey(), trial.share(e.getKey(), e.getValue().asDouble(), WINDOW_MINUTES)));
        }
        int left = built.path("left").asInt();
        int top = built.path("top").asInt();
        Set<String> inputs = trial.inputs();
        Set<String> shortInputs = new LinkedHashSet<>();
        List<Finding> findings = new ArrayList<>();
        for (Finding finding : review == null || review.surfaces().isEmpty() ? List.<Finding>of() : review.surfaces().getFirst().findings()) {
            if (!CAUSES.contains(finding.kind()) || finding.status() != null && HARMLESS_FAULTS.contains(finding.status())) {
                continue;
            }
            if (finding.kind() == FindingKind.NOT_PRODUCED && inputs.containsAll(finding.items())) {
                shortInputs.addAll(finding.items());
            } else {
                findings.add(moved(finding, -left, -top));
            }
        }
        return new Report(works, lacking, null, isComplete, version.toString(), notBuilt, built.path("lostPorts").asInt(), List.copyOf(shortInputs),
                shortItems, findings);
    }

    private static Finding moved(Finding f, int x, int y) {
        return new Finding(f.kind(), f.severity(), f.items(), f.recipeId(), f.buildingId(), f.status(), f.count(), f.lost(), f.perMinute(), f.stopsScience(),
                f.affected(), f.steps(), f.spare(), f.upgrade(), f.hoursLeft(), f.watts(), f.capacityWatts(),
                f.places().stream().map(p -> new Place(p.x() + x, p.y() + y)).toList());
    }

    private InvalidRequestException failure(String output, Path folder) {
        log.warn("Factorio did not try the blueprint:\n{}", output.substring(Math.max(0, output.length() - 4000)));
        if ("import".equals(json(folder.resolve("done.json")).path("problem").asText())) {
            return new InvalidRequestException("Ta wersja Factorio nie przyjęła blueprintu. Plan jest pewnie dla nowszej wersji gry.", List.of());
        }
        return new InvalidRequestException("Próba w grze się nie udała, bo Factorio przerwało działanie. Szczegóły są w logach backendu.", List.of());
    }
}
