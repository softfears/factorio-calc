package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.FactoryBuilder;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.LayoutAnalyzer;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.factory.LayoutGenerator;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.support.GameSimulation;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import java.util.zip.InflaterInputStream;

import static org.assertj.core.api.Assertions.assertThat;

/** Exports plans and plays the blueprints in {@link GameSimulation}. */
final class ExportedGames {

    private ExportedGames() {
    }

    static BlueprintExporter exporter() {
        LayoutAnalyzer analyzer = new LayoutAnalyzer();
        return new BlueprintExporter(new FactoryBuilder(analyzer), new BlueprintWriter(), new BlueprintDecoder(), new BlueprintImporter(analyzer));
    }

    static FactoryLayout layout(GameDataset dataset, ProductionPlan plan, LayoutArrangement arrangement) {
        return new LayoutGenerator().generate(dataset, plan, new ProductionCalculator().calculate(dataset, plan), arrangement);
    }

    static JsonNode json(ExportedBlueprint exported) {
        try (InflaterInputStream in = new InflaterInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(exported.text().substring(1))))) {
            return new ObjectMapper().readTree(in.readAllBytes()).path("blueprint");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The blueprint with endless supplies at its inputs and empty belts behind its outputs. Every machine has to be connected. */
    static GameSimulation game(GameDataset dataset, ProductionPlan plan, ExportedBlueprint exported) {
        GameSimulation game = new GameSimulation(dataset, plan, json(exported));
        int left = game.left();
        int top = game.top();
        // Display panels came with 2.0.
        if (!dataset.content().gameVersion().startsWith("1.")) {
            assertHasSigns(exported, left, top);
        }
        for (Port port : exported.ports()) {
            if (port.isInput()) {
                game.supply(port.itemId(), port.x() + left, port.y() + top);
            } else {
                game.collect(port.itemId(), port.x() + left, port.y() + top);
            }
        }
        assertThat(game.brokenConnections()).as("machines without some ingredient and items that block others").isEmpty();
        return game;
    }

    /** A player finds every end by its sign. Between belts with the same item one at the outer ones is enough. */
    static void assertHasSigns(ExportedBlueprint exported, int left, int top) {
        List<JsonNode> signs = StreamSupport.stream(json(exported).path("entities").spliterator(), false).filter(e -> e.path("name").asText().equals("display-panel")).toList();
        assertThat(exported.ports()).allSatisfy(port -> assertThat(Stream.concat(
                signs.stream().filter(s -> s.path("icon").path("name").asText().equals(port.itemId()))
                        .filter(s -> Math.abs(s.path("position").path("x").asDouble() - 0.5 - left - port.x()) <= 1
                                && Math.abs(s.path("position").path("y").asDouble() - 0.5 - top - port.y()) <= 1),
                exported.ports().stream().filter(p -> p.itemId().equals(port.itemId()) && Math.abs(p.x() - port.x()) + Math.abs(p.y() - port.y()) == 1)))
                .as("sign of " + port).isNotEmpty());
    }

    /** Plays the blueprint and compares what leaves it with the plan. Slow machines deliver in bursts, so large factories count longer. */
    static void assertWorks(ProductionPlan plan, GameSimulation game, int warmUpSeconds) {
        int countedSeconds = Math.max(120, warmUpSeconds / 5);
        Map<String, Double> made = game.run(warmUpSeconds, countedSeconds);
        plan.targets().forEach(t -> assertThat(made.getOrDefault(t.itemId(), 0.0) / t.perSecond())
                .as(t.itemId() + " " + game.crafts(countedSeconds)).isGreaterThan(0.95));
    }
}
