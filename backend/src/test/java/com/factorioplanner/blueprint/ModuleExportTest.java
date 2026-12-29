package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.construction.FactoryBuilder.PoleChoice;
import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.production.ModuleGoal;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.simulation.GameSimulation;
import com.factorioplanner.support.Plans;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static com.factorioplanner.blueprint.ExportedGames.assertWorks;
import static com.factorioplanner.blueprint.ExportedGames.game;
import static com.factorioplanner.blueprint.ExportedGames.json;
import static com.factorioplanner.blueprint.ExportedGames.layout;
import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;

/** Factories whose modules the program has chosen, built and played by {@link GameSimulation}. */
class ModuleExportTest {

    private static ExportedBlueprint export(ProductionPlan plan, FactoryStyle style) {
        LayoutArrangement arrangement = style == FactoryStyle.MAIN_BUS ? LayoutArrangement.MAIN_BUS : LayoutArrangement.CHAIN;
        return ExportedGames.exporter().export(VANILLA_2, plan, layout(VANILLA_2, plan, arrangement), "Test", PoleChoice.DEFAULT, FactoryPart.ALL, style);
    }

    private static Plans threePacks() {
        return plan(VANILLA_2).perMinute("automation-science-pack", 30).perMinute("logistic-science-pack", 30)
                .perMinute("chemical-science-pack", 30);
    }

    @ParameterizedTest
    @CsvSource({"COMPACT, AUTO, 1", "MAIN_BUS, AUTO, 1", "COMPACT, FEWER_MACHINES, 3", "MAIN_BUS, FEWER_RESOURCES, 3", "MAIN_BUS, FEWER_RESOURCES, 1", "COMPACT, FEWER_RESOURCES, 3"})
    void factoryWithModulesWorks(FactoryStyle style, ModuleGoal goal, int tier) {
        ProductionPlan plan = threePacks().modules(goal, tier).build();
        GameSimulation game = game(VANILLA_2, plan, export(plan, style));
        // Few fast machines round up to much more than the plan. Without a limit the first pack would use up what the others need.
        plan.targets().forEach(t -> game.limitUse(t.itemId(), t.perSecond()));
        // Packs stand at the end of the bus. The first one gets its gears only when the belts to all other areas are full, after 80 minutes.
        assertWorks(plan, game, style == FactoryStyle.MAIN_BUS ? 5400 : 3600);
    }

    @Test
    void speedModulesMakeTheFactorySmallerAndTravelWithTheBlueprint() {
        ExportedBlueprint plain = export(threePacks().build(), FactoryStyle.COMPACT);
        ExportedBlueprint fast = export(threePacks().modules(ModuleGoal.FEWER_MACHINES, 3).build(), FactoryStyle.COMPACT);
        assertThat(fast.content().width() * fast.content().height()).isLessThan(plain.content().width() * plain.content().height());
        assertThat(json(plain).toString()).doesNotContain("speed-module");
        assertThat(json(fast).toString()).contains("speed-module-3");
    }
}
