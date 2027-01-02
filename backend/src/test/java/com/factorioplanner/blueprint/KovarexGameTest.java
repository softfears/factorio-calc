package com.factorioplanner.blueprint;

import com.factorioplanner.construction.FactoryBuilder.PoleChoice;
import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.production.BusDirection;
import com.factorioplanner.production.LogisticsSettings;
import com.factorioplanner.production.PowerSettings;
import com.factorioplanner.production.Reinforcement;
import com.factorioplanner.production.Smelting;
import com.factorioplanner.world.GameSession;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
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

class KovarexGameTest {
    @ParameterizedTest
    @EnumSource(value = Smelting.class, names = {"INCLUDED", "CENTRE_WEST"})
    @EnabledIfEnvironmentVariable(named = "FACTORIO_EXECUTABLE", matches = ".+")
    void surplusSeedsTheNextCentrifugeAndStillSuppliesFuelInTheRealGame(Smelting smelting) throws Exception {
        var plan = plan(VANILLA_2).perMinute("automation-science-pack", 45).perMinute("logistic-science-pack", 45)
                .smelting(smelting)
                .poweredBy(new PowerSettings("nuclear", null, true, 0.0, true, true))
                .logistics(new LogisticsSettings(null, null, null, null, null, null, null, BusDirection.HORIZONTAL)).build()
                .withReinforcement(new Reinforcement(Map.of("kovarex-enrichment-process", 1.0), null));
        var layout = ExportedGames.layout(VANILLA_2, plan, LayoutArrangement.MAIN_BUS);
        var blueprint = ExportedGames.exporter().export(VANILLA_2, plan, layout, "Cascade", PoleChoice.DEFAULT,
                FactoryPart.ALL, FactoryStyle.MAIN_BUS, true);

        try (GameSession session = new GameSession(Path.of(System.getenv("FACTORIO_EXECUTABLE")))) {
            String name = "kovarex-game-test";
            Path mod = Files.createDirectories(session.mods().resolve(name));
            Files.writeString(mod.resolve("info.json"), """
                    {"name":"kovarex-game-test","version":"1.0.0","title":"Kovarex regression","author":"Factory Planner",
                    "factorio_version":"2.1","dependencies":["base"]}
                    """);
            Files.writeString(mod.resolve("blueprint.lua"), "return \"" + blueprint.text() + "\"");
            Files.writeString(mod.resolve("control.lua"),
                    new ClassPathResource("kovarex-game/control.lua").getContentAsString(StandardCharsets.UTF_8));
            session.enable(List.of(name), part -> false);
            Path save = session.folder().resolve("cascade.zip");
            String created = session.run(List.of("--create", save.toString()), Duration.ofMinutes(3), n -> {}, () -> false);
            assertThat(save).as(created).exists();
            Path report = session.output().resolve("kovarex.json");
            String played = session.play(save, 54002, Duration.ofMinutes(8), n -> {}, () -> GameSession.isFinished(report));
            assertThat(report).as(played).exists();
            var counts = new ObjectMapper().readTree(report.toFile());
            assertThat(counts.path("drawn").asInt()).as(counts.toString()).isPositive();
            assertThat(counts.path("first").asInt()).as(counts.toString()).isGreaterThanOrEqualTo(10);
            assertThat(counts.path("follower").asInt()).as(counts.toString()).isGreaterThanOrEqualTo(1);
            assertThat(counts.path("fuel").asInt()).as(counts.toString()).isGreaterThanOrEqualTo(1);
        }
    }
}
