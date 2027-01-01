package com.factorioplanner.construction;

import com.factorioplanner.world.GameSession;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class BalancerGameTest {
    private record Case(int width, int inputMask, int outputMask) {}

    @Test
    @EnabledIfEnvironmentVariable(named = "FACTORIO_EXECUTABLE", matches = ".+")
    void unequalInputsAndBlockedOutputsInTheRealGame() throws Exception {
        List<Case> cases = List.of(
                new Case(5, 1, 31), new Case(6, 3, 63), new Case(7, 64, 127),
                new Case(8, 15, 255), new Case(8, 15, 240), new Case(8, 255, 15),
                new Case(10, 7, 1023), new Case(12, 15, 3840));
        var mapper = new ObjectMapper();
        var data = mapper.createArrayNode();
        for (Case c : cases) {
            var fixture = BalancerNetworkTest.fixture(c.width);
            var entry = data.addObject().put("inputMask", c.inputMask).put("outputMask", c.outputMask).put("bottom", fixture.bottom());
            entry.set("columns", mapper.valueToTree(fixture.columns()));
            entry.set("blueprint", fixture.blueprint());
        }
        try (GameSession session = new GameSession(Path.of(System.getenv("FACTORIO_EXECUTABLE")))) {
            String name = "balancer-game-test";
            Path mod = Files.createDirectories(session.mods().resolve(name));
            Files.writeString(mod.resolve("info.json"), """
                    {"name":"balancer-game-test","version":"1.0.0","title":"Balancer regression","author":"Factory Planner",
                    "factorio_version":"2.1","dependencies":["base"]}
                    """);
            Files.writeString(mod.resolve("cases.lua"), "return [==[" + data + "]==]");
            Files.writeString(mod.resolve("control.lua"),
                    new ClassPathResource("balancer-game/control.lua").getContentAsString(StandardCharsets.UTF_8));
            session.enable(List.of(name), part -> false);
            Path save = session.folder().resolve("balancer.zip");
            String created = session.run(List.of("--create", save.toString()), Duration.ofMinutes(3), n -> {}, () -> false);
            assertThat(save).as(created).exists();
            Path report = session.output().resolve("balancers.json");
            String played = session.play(save, 18002, Duration.ofMinutes(4), n -> {}, () -> GameSession.isFinished(report));
            assertThat(report).as(played).exists();
            var counts = mapper.readTree(report.toFile()).path("counts");
            assertThat(counts.size()).isEqualTo(cases.size());
            for (int i = 0; i < cases.size(); i++) {
                Case c = cases.get(i);
                int activeOutputs = Integer.bitCount(c.outputMask);
                double expected = 15.0 * Math.min(Integer.bitCount(c.inputMask), activeOutputs);
                List<Double> actual = new ArrayList<>();
                counts.get(i).forEach(n -> actual.add(n.asInt() / 120.0));
                assertThat(actual).as(c.toString()).hasSize(activeOutputs);
                assertThat(actual.stream().mapToDouble(Double::doubleValue).sum()).as(c.toString()).isCloseTo(expected, within(expected * 0.02));
                for (double rate : actual) {
                    assertThat(rate).as(c.toString()).isCloseTo(expected / activeOutputs, within(Math.max(0.15, expected / activeOutputs * 0.05)));
                }
            }
        }
    }
}
