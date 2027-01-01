package com.factorioplanner.blueprint;

import com.factorioplanner.construction.FactoryBuilder.PoleChoice;
import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.production.BusDirection;
import com.factorioplanner.production.LogisticsSettings;
import com.factorioplanner.production.PowerSettings;
import com.factorioplanner.world.GameSession;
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
    private static final int MAX_TICKS = 6 * 60 * 60 * 60;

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
        String scenario = new ObjectMapper().writeValueAsString(Map.of("text", blueprint.text(),
                "ports", blueprint.ports(), "reactors", reactors, "megawatts", megawatts, "maxTicks", MAX_TICKS));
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
            String played = session.play(save, MAX_TICKS + 100, Duration.ofMinutes(18), n -> {}, () -> GameSession.isFinished(report));
            assertThat(report).as(played).exists();
            var counts = new ObjectMapper().readTree(report.toFile());
            System.out.println("Nuclear " + reactors + ": " + counts);
            assertThat(counts.path("enrichment").asInt()).as(counts.toString()).isPositive();
            assertThat(counts.path("recycling").asInt()).as(counts.toString()).isPositive();
            assertThat(counts.path("sustained").asInt()).as(counts.toString()).isGreaterThanOrEqualTo(72000);
        }
    }
}
