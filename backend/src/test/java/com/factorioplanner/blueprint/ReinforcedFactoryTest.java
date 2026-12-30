package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.FactoryBuilder.PoleChoice;
import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.Reinforcement;
import com.factorioplanner.production.Smelting;
import com.factorioplanner.support.Plans;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Map;
import java.util.stream.StreamSupport;

import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;

/** Factories that got more machines and belts after a trial in the game. */
class ReinforcedFactoryTest {

    private static final String GEARS = "iron-gear-wheel";
    private static final Reinforcement STRONGER = new Reinforcement(Map.of(GEARS, 0.5, "iron-plate", 0.4), Map.of("iron-ore", 1.0, "iron-plate", 0.4));

    private static Plans packs() {
        return plan(VANILLA_2).machine("crafting", "assembling-machine-2").perMinute("automation-science-pack", 90).perMinute("logistic-science-pack", 90);
    }

    private static ExportedBlueprint export(ProductionPlan plan, FactoryStyle style) {
        ExportedBlueprint exported = ExportedGames.exporter().export(VANILLA_2, plan, ExportedGames.layout(VANILLA_2, plan,
                style == FactoryStyle.MAIN_BUS ? LayoutArrangement.MAIN_BUS : LayoutArrangement.CHAIN), "Test", PoleChoice.DEFAULT, FactoryPart.ALL, style);
        // Whatever was added has to be connected.
        ConnectionCheck check = ConnectionCheck.of(VANILLA_2, plan, exported, new BlueprintDecoder().raw(exported.text()));
        assertThat(check.state()).as(check.toString()).isEqualTo(ConnectionCheck.State.FINE);
        return exported;
    }

    private static long count(ExportedBlueprint exported, String recipe) {
        return StreamSupport.stream(ExportedGames.json(exported).path("entities").spliterator(), false).filter(e -> e.path("recipe").asText().equals(recipe)).count();
    }

    private static long furnaces(ExportedBlueprint exported) {
        return StreamSupport.stream(ExportedGames.json(exported).path("entities").spliterator(), false).filter(e -> e.path("name").asText().endsWith("-furnace")).count();
    }

    private static long inputs(ExportedBlueprint exported, String item) {
        return exported.ports().stream().filter(Port::isInput).filter(p -> p.itemId().equals(item)).count();
    }

    @ParameterizedTest
    @EnumSource(FactoryStyle.class)
    void whatRanShortGetsMoreMachinesAndBelts(FactoryStyle style) {
        ExportedBlueprint before = export(packs().build(), style);
        ExportedBlueprint after = export(packs().build().withReinforcement(STRONGER), style);

        assertThat(count(after, GEARS)).isGreaterThan(count(before, GEARS));
        assertThat(furnaces(after)).isGreaterThan(furnaces(before));
        assertThat(inputs(after, "iron-ore")).isGreaterThan(inputs(before, "iron-ore"));
    }

    @Test
    void theSmeltingCentreGetsMoreFurnaces() {
        ProductionPlan plan = packs().smelting(Smelting.CENTRE_LEFT).build();

        assertThat(furnaces(export(plan.withReinforcement(STRONGER), FactoryStyle.MAIN_BUS))).isGreaterThan(furnaces(export(plan, FactoryStyle.MAIN_BUS)));
    }

    @Test
    void recipesOfAnotherFactoryDoNothing() {
        ProductionPlan plan = packs().build();

        assertThat(export(plan.withReinforcement(new Reinforcement(Map.of("no-such-recipe", 0.5), Map.of("uranium-ore", 1.0))), FactoryStyle.COMPACT).text())
                .isEqualTo(export(plan, FactoryStyle.COMPACT).text());
    }
}
