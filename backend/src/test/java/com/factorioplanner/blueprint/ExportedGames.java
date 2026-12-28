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
import java.util.Map;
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

    /** The blueprint with endless supplies at its inputs and empty belts behind its outputs. */
    static GameSimulation game(GameDataset dataset, ProductionPlan plan, ExportedBlueprint exported) {
        GameSimulation game = new GameSimulation(dataset, plan, json(exported));
        int left = game.left();
        int top = game.top();
        for (Port port : exported.ports()) {
            if (port.isInput()) {
                game.supply(port.itemId(), port.x() + left, port.y() + top);
            } else {
                game.collect(port.itemId(), port.x() + left, port.y() + top);
            }
        }
        return game;
    }

    /** Plays the blueprint and compares what leaves it with the plan. Slow machines deliver in bursts, so large factories count longer. */
    static void assertWorks(ProductionPlan plan, GameSimulation game, int warmUpSeconds) {
        int countedSeconds = Math.max(120, warmUpSeconds / 5);
        Map<String, Double> made = game.run(warmUpSeconds, countedSeconds);
        plan.targets().forEach(t -> assertThat(made.getOrDefault(t.itemId(), 0.0) / t.perSecond())
                .as(t.itemId() + " " + game.crafts(countedSeconds)).isGreaterThan(0.95));
    }
}
