package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintContent.DrawnEntity;
import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.FactoryBuilder;
import com.factorioplanner.construction.FactoryBuilder.PoleChoice;
import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.LayoutAnalyzer;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.factory.LayoutGenerator;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.simulation.GameSimulation;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;
import java.util.zip.InflaterInputStream;

import static org.assertj.core.api.Assertions.assertThat;

/** Exports plans and plays the blueprints in {@link GameSimulation}. */
public final class ExportedGames {

    private ExportedGames() {
    }

    static BlueprintExporter exporter() {
        LayoutAnalyzer analyzer = new LayoutAnalyzer();
        return new BlueprintExporter(new FactoryBuilder(analyzer), new BlueprintWriter(), new BlueprintDecoder(), new BlueprintImporter(analyzer));
    }

    /** A compact factory with everything in it. */
    public static ExportedBlueprint compact(GameDataset dataset, ProductionPlan plan) {
        return exporter().export(dataset, plan, layout(dataset, plan, LayoutArrangement.CHAIN), "Test", PoleChoice.DEFAULT, FactoryPart.ALL, FactoryStyle.COMPACT);
    }

    /** Same exporter as the application, including separate/central smelting and bus orientation. */
    public static ExportedBlueprint export(GameDataset dataset, ProductionPlan plan, FactoryPart part, FactoryStyle style) {
        return exporter().export(dataset, plan, layout(dataset, plan,
                style == FactoryStyle.MAIN_BUS ? LayoutArrangement.MAIN_BUS : LayoutArrangement.CHAIN),
                "Throughput test", PoleChoice.DEFAULT, part, style);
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

    /** Width and height without the panels, which stand on free land in front of the factory. */
    static List<Integer> size(ExportedBlueprint exported) {
        List<DrawnEntity> buildings = exported.content().drawing().stream().filter(e -> !e.name().equals("display-panel")).toList();
        double width = buildings.stream().mapToDouble(e -> e.x() + e.width()).max().orElseThrow() - buildings.stream().mapToDouble(DrawnEntity::x).min().orElseThrow();
        double height = buildings.stream().mapToDouble(e -> e.y() + e.height()).max().orElseThrow() - buildings.stream().mapToDouble(DrawnEntity::y).min().orElseThrow();
        return List.of((int) Math.round(width), (int) Math.round(height));
    }

    /** Every end has its own panel in front of it, with a free tile between them for the player's belt. */
    static void assertHasSigns(ExportedBlueprint exported, int left, int top) {
        List<JsonNode> signs = StreamSupport.stream(json(exported).path("entities").spliterator(), false).filter(e -> e.path("text").asText().contains("/min")).toList();
        assertThat(signs).hasSameSizeAs(exported.ports());
        assertThat(exported.ports()).allSatisfy(port -> assertThat(signs).as("sign of " + port).anySatisfy(sign -> {
            int x = (int) Math.floor(sign.at("/position/x").asDouble()) - left - port.x();
            int y = (int) Math.floor(sign.at("/position/y").asDouble()) - top - port.y();
            assertThat(switch (port.edge()) {
                case NORTH -> x == 0 ? -y : 0;
                case SOUTH -> x == 0 ? y : 0;
                case WEST -> y == 0 ? -x : 0;
                case EAST -> y == 0 ? x : 0;
            }).isBetween(2, 12);
            assertThat(sign.path("icon").path("name").asText()).isEqualTo(port.itemId());
            assertThat(sign.path("text").asText()).startsWith(port.isInput() ? "Wejście" : "Wyjście").contains("=" + port.itemId() + "]");
        }));
    }

    /** Plays the blueprint and compares what leaves it with the plan. Slow machines deliver in bursts, so large factories count longer. */
    static void assertWorks(ProductionPlan plan, GameSimulation game, int warmUpSeconds) {
        int countedSeconds = Math.max(120, warmUpSeconds / 5);
        Map<String, Double> made = game.run(warmUpSeconds, countedSeconds);
        plan.targets().forEach(t -> assertThat(made.getOrDefault(t.itemId(), 0.0) / t.perSecond())
                .as(t.itemId() + " " + game.crafts(countedSeconds)).isGreaterThan(0.95));
    }
}
