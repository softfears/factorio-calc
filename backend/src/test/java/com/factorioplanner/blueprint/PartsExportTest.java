package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintContent.DrawnEntity;
import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.blueprint.BlueprintExporter.Stock;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.FactoryBuilder.PoleChoice;
import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.DefenceSettings;
import com.factorioplanner.production.LogisticsSettings;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.RobotNetwork;
import com.factorioplanner.simulation.GameSimulation;
import com.factorioplanner.support.Plans;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;

import static com.factorioplanner.blueprint.ExportedGames.game;
import static com.factorioplanner.blueprint.ExportedGames.json;
import static com.factorioplanner.blueprint.ExportedGames.layout;
import static com.factorioplanner.support.Datasets.SPACE_AGE;
import static com.factorioplanner.support.Datasets.VANILLA_1;
import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;

/** Factories of building parts, whose products wait for the player in chests. */
class PartsExportTest {

    private static ExportedBlueprint export(GameDataset dataset, ProductionPlan plan, FactoryStyle style) {
        LayoutArrangement arrangement = style == FactoryStyle.MAIN_BUS ? LayoutArrangement.MAIN_BUS : LayoutArrangement.CHAIN;
        return ExportedGames.exporter().export(dataset, plan, layout(dataset, plan, arrangement), "Test", PoleChoice.DEFAULT, FactoryPart.ALL, style);
    }

    /** What a player needs first, made of nothing but plates. */
    private static Plans firstParts(GameDataset dataset) {
        return plan(dataset).machine("crafting", "assembling-machine-1").stocked("transport-belt", 20, 200).stocked("underground-belt", 5, 50)
                .stocked("splitter", 2, 50).stocked("inserter", 5, 50).stocked("pipe", 10, 100).stocked("assembling-machine-1", 1, 50);
    }

    @ParameterizedTest
    @EnumSource(FactoryStyle.class)
    void everyPartFillsItsChestAndThenStops(FactoryStyle style) {
        ProductionPlan plan = firstParts(VANILLA_2).build();
        ExportedBlueprint exported = export(VANILLA_2, plan, style);

        assertThat(exported.ports()).allMatch(Port::isInput);
        assertThat(exported.stocks()).extracting(Stock::itemId)
                .containsExactlyInAnyOrder("transport-belt", "underground-belt", "splitter", "inserter", "pipe", "assembling-machine-1");
        assertFills(plan, exported, style);
    }

    private static void assertFills(ProductionPlan plan, ExportedBlueprint exported, FactoryStyle style) {
        GameSimulation game = game(VANILLA_2, plan, exported);
        // In a city every station between two blocks fills its chests first.
        game.run(style == FactoryStyle.CITY_BLOCKS ? 9000 : 3600, 60);
        for (Stock stock : exported.stocks()) {
            double wanted = plan.targets().stream().filter(t -> t.itemId().equals(stock.itemId())).findFirst().orElseThrow().perSecond() * 3600;
            int stored = game.stored(stock.x() + game.left(), stock.y() + game.top());
            // The simulation counts 100 items as a stack, so chests of parts with smaller stacks take longer to fill.
            assertThat(stored).as(stock.itemId()).isGreaterThanOrEqualTo((int) Math.min(stock.count(), wanted * 0.9));
        }
    }

    @Test
    void aChestTakesOnlyWholeStacks() {
        ProductionPlan plan = firstParts(VANILLA_2).stocked("fast-inserter", 1, 60).build();
        ExportedBlueprint exported = export(VANILLA_2, plan, FactoryStyle.COMPACT);

        assertThat(exported.stocks()).filteredOn(s -> s.itemId().equals("fast-inserter")).extracting(Stock::count).containsExactly(100);
        assertThat(exported.stocks()).filteredOn(s -> s.itemId().equals("transport-belt")).extracting(Stock::count).containsExactly(200);
        List<JsonNode> chests = json(exported).path("entities").valueStream().filter(e -> e.path("name").asText().equals("iron-chest")).toList();
        assertThat(chests).hasSize(7).allMatch(c -> c.path("bar").asInt() > 0);
        assertThat(json(exported).path("description").asText()).contains("Skrzynie na gotowe części", "Fast inserter");
    }

    /** A player at the start of the game has no fast inserters, so slower machines share the work. */
    @ParameterizedTest
    @EnumSource(FactoryStyle.class)
    void usesOnlyInsertersThatThePlayerHas(FactoryStyle style) {
        ProductionPlan plan = firstParts(VANILLA_2).logistics(new LogisticsSettings(null, null, null, null, null, null, null, null, "inserter")).build();
        ExportedBlueprint exported = export(VANILLA_2, plan, style);

        assertThat(exported.content().drawing()).extracting(DrawnEntity::name).contains("inserter", "long-handed-inserter")
                .doesNotContain("fast-inserter", "bulk-inserter");
        assertThat(exported.warnings()).isEmpty();
        assertFills(plan, exported, style);
    }

    /** A product without a stock still leaves on a belt. */
    @Test
    void stocksAndBeltsGoTogether() {
        ProductionPlan plan = plan(VANILLA_1).stocked("transport-belt", 30, 100).perMinute("automation-science-pack", 30).build();
        ExportedBlueprint exported = export(VANILLA_1, plan, FactoryStyle.COMPACT);

        assertThat(exported.ports()).filteredOn(p -> !p.isInput()).extracting(Port::itemId).containsOnly("automation-science-pack");
        assertThat(exported.stocks()).extracting(Stock::itemId).containsOnly("transport-belt");
    }

    @ParameterizedTest
    @EnumSource(FactoryStyle.class)
    void chestsStandInsideTheDefence(FactoryStyle style) {
        ProductionPlan plan = firstParts(SPACE_AGE).on("nauvis").robots(RobotNetwork.WORKSHOP).defendedBy(new DefenceSettings(List.of("stone-wall", "gun-turret"), null, null)).build();
        ExportedBlueprint exported = export(SPACE_AGE, plan, style);

        var inside = exported.defence().factory();
        assertThat(exported.stocks()).hasSize(6).allMatch(s -> s.x() >= inside.x() && s.x() < inside.x() + inside.width() && s.y() >= inside.y() && s.y() < inside.y() + inside.height());
        game(SPACE_AGE, plan, exported).run(60, 60);
    }
}
