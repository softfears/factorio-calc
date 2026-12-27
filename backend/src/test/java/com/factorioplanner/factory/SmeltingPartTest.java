package com.factorioplanner.factory;

import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.ProductionPlan;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;

import static com.factorioplanner.support.Datasets.SPACE_AGE;
import static com.factorioplanner.support.Datasets.VANILLA_1;
import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;

class SmeltingPartTest {

    private static FactoryLayout generate(GameDataset dataset, ProductionPlan plan, LayoutArrangement arrangement) {
        return new LayoutGenerator().generate(dataset, plan, new ProductionCalculator().calculate(dataset, plan), arrangement);
    }

    @Test
    void furnacesSmeltPlatesSteelAndBricks() {
        for (GameDataset dataset : List.of(SPACE_AGE, VANILLA_2, VANILLA_1)) {
            SmeltingPart smelting = new SmeltingPart(dataset);
            assertThat(List.of("iron-plate", "copper-plate", "steel-plate", "stone-brick")).allMatch(smelting::contains);
            assertThat(List.of("iron-gear-wheel", "copper-cable", "concrete", "landfill")).noneMatch(smelting::contains);
        }
    }

    @Test
    void foundriesSmeltMetalButGearsArePartOfTheFactory() {
        SmeltingPart smelting = new SmeltingPart(SPACE_AGE);

        assertThat(List.of("molten-iron-from-lava", "iron-ore-melting", "casting-iron", "casting-steel", "tungsten-plate")).allMatch(smelting::contains);
        assertThat(List.of("casting-iron-gear-wheel", "casting-pipe", "metallurgic-science-pack", "holmium-plate", "lithium-plate", "foundry"))
                .noneMatch(smelting::contains);
    }

    @ParameterizedTest
    @EnumSource(LayoutArrangement.class)
    void separateFurnacesFormAGroupWithTheirMines(LayoutArrangement arrangement) {
        FactoryLayout layout = generate(VANILLA_2, plan(VANILLA_2).perMinute("logistic-science-pack", 60).perMinute("plastic-bar", 60)
                .perMinute("rail", 60).separateSmelting().build(), arrangement);

        // Coal and stone are needed elsewhere too.
        assertThat(layout.groups()).singleElement().satisfies(g -> assertThat(g.nodeIds()).containsExactlyInAnyOrder("recipe/iron-plate",
                "recipe/copper-plate", "recipe/steel-plate", "recipe/mine:iron-ore", "recipe/mine:copper-ore"));
    }

    @ParameterizedTest
    @EnumSource(LayoutArrangement.class)
    void theChoiceChangesNeitherMachinesNorStreams(LayoutArrangement arrangement) {
        FactoryLayout separate = generate(SPACE_AGE, plan(SPACE_AGE).perMinute("chemical-science-pack", 60).separateSmelting().build(), arrangement);
        FactoryLayout included = generate(SPACE_AGE, plan(SPACE_AGE).perMinute("chemical-science-pack", 60).build(), arrangement);

        assertThat(included.groups()).isEmpty();
        assertThat(separate.nodes()).isEqualTo(included.nodes());
        assertThat(separate.edges()).isEqualTo(included.edges());
    }

    @Test
    void factoryWithoutOreHasNoSmeltingGroup() {
        ProductionPlan plan = plan(VANILLA_2).perMinute("iron-gear-wheel", 60).imported("iron-plate").separateSmelting().build();

        assertThat(generate(VANILLA_2, plan, LayoutArrangement.CHAIN).groups()).isEmpty();
    }
}
