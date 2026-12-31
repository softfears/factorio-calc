package com.factorioplanner.blueprint;

import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.ConstructedFactory.Reason;
import com.factorioplanner.construction.FactoryBuilder.PoleChoice;
import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.production.PowerSettings;
import com.factorioplanner.production.ProductionPlan;
import org.junit.jupiter.api.Test;

import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;

class IntegratedPowerExportTest {

    private static ProductionPlan science(String source, double extraMw) {
        return plan(VANILLA_2).perMinute("automation-science-pack", 45).perMinute("logistic-science-pack", 45)
                .poweredBy(new PowerSettings(source, null, true, extraMw, true)).build();
    }

    private static BlueprintExporter.ExportedBlueprint export(ProductionPlan plan, boolean includePower) {
        return ExportedGames.exporter().export(VANILLA_2, plan, ExportedGames.layout(VANILLA_2, plan, LayoutArrangement.CHAIN),
                "Integrated", PoleChoice.DEFAULT, FactoryPart.ALL, FactoryStyle.COMPACT, includePower);
    }

    private static long count(BlueprintExporter.ExportedBlueprint blueprint, String name) {
        return blueprint.content().drawing().stream().filter(e -> e.name().equals(name)).count();
    }

    @Test
    void joinsReactorWithFuelProductionAndSharedWater() {
        var blueprint = export(science("nuclear", 0), true);
        assertThat(count(blueprint, "nuclear-reactor")).isEqualTo(1);
        assertThat(count(blueprint, "heat-exchanger")).isGreaterThanOrEqualTo(4);
        assertThat(count(blueprint, "heat-pipe")).isPositive();
        assertThat(count(blueprint, "steam-turbine")).isPositive();
        assertThat(count(blueprint, "steel-chest")).isPositive();
        assertThat(blueprint.ports()).noneMatch(p -> p.itemId().equals("uranium-fuel-cell") || p.itemId().equals("depleted-uranium-fuel-cell"));
        assertThat(blueprint.ports().stream().filter(Port::isInput).filter(p -> p.itemId().equals("water"))).hasSize(1);
        assertThat(blueprint.omissions()).noneMatch(o -> o.reason() == Reason.POWER_PLANT);
        assertThat(ExportedGames.json(blueprint).path("wires").isEmpty()).isFalse();
    }

    @Test
    void suppliesBothRowsOfAFourReactorPlant() {
        var blueprint = export(science("nuclear", 300), true);
        assertThat(count(blueprint, "nuclear-reactor")).isEqualTo(4);
        assertThat(count(blueprint, "steel-chest")).isGreaterThanOrEqualTo(2);
        assertThat(count(blueprint, "splitter")).isPositive();
        assertThat(blueprint.ports()).noneMatch(p -> p.itemId().equals("uranium-fuel-cell"));
    }

    @Test
    void sharesCoalDeliveryWithSteamPlant() {
        var blueprint = export(science("steam", 0), true);
        assertThat(count(blueprint, "boiler")).isPositive();
        assertThat(count(blueprint, "steam-engine")).isPositive();
        assertThat(blueprint.ports().stream().filter(Port::isInput).filter(p -> p.itemId().equals("coal"))).hasSize(1);
    }

    @Test
    void includesSolarPanelsAndAccumulatorsAndAllowsOptOut() {
        ProductionPlan plan = science("solar", 0);
        var with = export(plan, true);
        assertThat(count(with, "solar-panel")).isPositive();
        assertThat(count(with, "accumulator")).isPositive();
        var without = export(plan, false);
        assertThat(count(without, "solar-panel")).isZero();
        assertThat(without.omissions()).anyMatch(o -> o.reason() == Reason.POWER_PLANT);
    }
}
