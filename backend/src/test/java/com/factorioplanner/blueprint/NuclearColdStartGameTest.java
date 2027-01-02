package com.factorioplanner.blueprint;

import com.factorioplanner.construction.FactoryBuilder.PoleChoice;
import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.production.BusDirection;
import com.factorioplanner.production.LogisticsSettings;
import com.factorioplanner.production.PowerSettings;
import com.factorioplanner.world.GameSession;
import com.factorioplanner.machine.EnergyType;
import com.factorioplanner.power.NuclearModules;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Slow, natural cold starts under the requested demand, with water and raw inputs only. */
@EnabledIfEnvironmentVariable(named = "FACTORIO_EXECUTABLE", matches = ".+")
@EnabledIfEnvironmentVariable(named = "FACTORIO_NUCLEAR_ENDURANCE", matches = "true")
class NuclearColdStartGameTest {
    private static final int TICKS_PER_HOUR = 60 * 60 * 60;

    /** A local diagnostic can use a short window; the workflow always requests 10 or 20 hours. */
    private static int sustainedTicks() {
        String hours = System.getenv("FACTORIO_NUCLEAR_HOURS");
        if (hours == null || hours.isBlank()) return TICKS_PER_HOUR / 3;
        int n = Integer.parseInt(hours);
        if (n != 10 && n != 20) throw new IllegalArgumentException("Nuclear endurance must be 10 or 20 hours");
        return n * TICKS_PER_HOUR;
    }

    /** Installed cooling/heat capacity minus a conservative upper bound for every consumer.
     * Do not count nameplate capacity that the installed exchangers cannot actually deliver. */
    private static double peakMegawatts(JsonNode blueprint, int reactors, double requested) {
        var modules = NuclearModules.of(VANILLA_2, true);
        int remaining = reactors;
        double heatWatts = 0;
        while (remaining > 0) {
            int size = remaining >= 4 ? 4 : remaining >= 2 ? 2 : 1;
            heatWatts += modules.usableWatts(size) + modules.ownWattsPerReactor() * size;
            remaining -= size;
        }
        double coolingWatts = blueprint.path("entities").valueStream()
                .filter(e -> e.path("name").asText().equals("heat-exchanger")).count() * modules.exchangerWatts();
        double consumers = blueprint.path("entities").valueStream().mapToDouble(e -> {
            String name = e.path("name").asText();
            var machine = VANILLA_2.findMachine(name).orElse(null);
            if (machine != null && machine.energy().type() == EnergyType.ELECTRIC)
                return machine.energy().activeWatts() + machine.energy().drainWatts();
            var arm = VANILLA_2.findInserter(name).orElse(null);
            if (arm != null) return arm.activeWatts() + arm.drainWatts();
            return name.endsWith("combinator") ? 1000 : 0;
        }).sum();
        return Math.max(requested, (0.99 * Math.min(heatWatts, coolingWatts) - consumers) / 1e6);
    }

    @ParameterizedTest(name = "{0} reactors at {1} MW external demand")
    @CsvSource({"1,20", "2,100", "4,300", "8,800", "12,1000"})
    void startsFromOreAndSuppliesDemand(int reactors, double megawatts) throws Exception {
        String selected = System.getenv("FACTORIO_NUCLEAR_REACTORS");
        assumeTrue(selected == null || selected.isBlank() || selected.equals(Integer.toString(reactors)));
        var plan = plan(VANILLA_2).perMinute("automation-science-pack", 45).perMinute("logistic-science-pack", 45)
                .poweredBy(new PowerSettings("nuclear", null, true, megawatts, true, true))
                .logistics(new LogisticsSettings(null, null, null, null, null, null, null, BusDirection.HORIZONTAL)).build();
        var blueprint = ExportedGames.exporter().export(VANILLA_2, plan, ExportedGames.layout(VANILLA_2, plan, LayoutArrangement.MAIN_BUS),
                "Cold start", PoleChoice.DEFAULT, FactoryPart.ALL, FactoryStyle.MAIN_BUS, true);
        int sustained = sustainedTicks();
        boolean seeded = "true".equals(System.getenv("FACTORIO_NUCLEAR_PRESEED"));
        // The separate, explicitly seeded local diagnostic tests maximum load only; the endurance
        // workflow never sets this flag and must start from natural ore without external power.
        int maxTicks = (seeded ? TICKS_PER_HOUR : 6 * TICKS_PER_HOUR) + sustained;
        double peak = peakMegawatts(ExportedGames.json(blueprint), reactors, megawatts);
        String scenario = new ObjectMapper().writeValueAsString(Map.of("text", blueprint.text(),
                "ports", blueprint.ports(), "reactors", reactors, "megawatts", megawatts,
                "peakMegawatts", peak, "sustainedTicks", sustained, "maxTicks", maxTicks, "seeded", seeded));
        try (GameSession session = new GameSession(Path.of(System.getenv("FACTORIO_EXECUTABLE")))) {
            String name = "nuclear-endurance-test";
            Path mod = Files.createDirectories(session.mods().resolve(name));
            Files.writeString(mod.resolve("info.json"), """
                    {"name":"nuclear-endurance-test","version":"1.0.0","title":"Nuclear endurance","author":"Factory Planner",
                    "factorio_version":"2.1","dependencies":["base"]}
                    """);
            Files.writeString(mod.resolve("scenario.lua"), "return [=[" + scenario + "]=]");
            for (String file : List.of("data.lua", "control.lua")) {
                Files.writeString(mod.resolve(file), new ClassPathResource("nuclear-game/" + file).getContentAsString(StandardCharsets.UTF_8));
            }
            session.enable(List.of(name), part -> false);
            Path save = session.folder().resolve("cold-start.zip");
            String created = session.run(List.of("--create", save.toString()), Duration.ofMinutes(3), n -> {}, () -> false);
            assertThat(save).as(created).exists();
            Path report = session.output().resolve("nuclear.json");
            String played = session.play(save, maxTicks + 100, Duration.ofMinutes(sustained > TICKS_PER_HOUR ? 280 : 35), n -> {}, () -> GameSession.isFinished(report));
            assertThat(report).as(played).exists();
            var counts = new ObjectMapper().readTree(report.toFile());
            System.out.println("Nuclear " + reactors + ": " + counts);
            assertThat(counts.path("enrichment").asInt()).as(counts.toString()).isPositive();
            assertThat(counts.path("recycling").asInt()).as(counts.toString()).isPositive();
            assertThat(counts.path("peak").asBoolean()).as(counts.toString()).isTrue();
            assertThat(counts.path("sustained").asInt()).as(counts.toString()).isGreaterThanOrEqualTo(sustained);
            assertThat(counts.path("windowRecycling").asInt()).as(counts.toString()).isPositive();
            assertThat(counts.path("minRefuels").asInt()).as(counts.toString()).isGreaterThanOrEqualTo(2);
            // A later successful window must not conceal an earlier outage.
            assertThat(counts.required("goodSamples").asInt()).as(counts.toString())
                    .isEqualTo(counts.required("samples").asInt());
            assertThat(counts.path("windowFuel").asInt()).as(counts.toString()).isPositive();
        }
    }
}
