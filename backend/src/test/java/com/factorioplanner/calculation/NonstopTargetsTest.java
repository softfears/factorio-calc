package com.factorioplanner.calculation;

import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.ProductionTarget;
import com.factorioplanner.production.RateUnit;
import com.factorioplanner.support.Plans;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;

class NonstopTargetsTest {

    private static final Offset<Double> TOLERANCE = Offset.offset(1e-6);
    /** Inserters bring ingredients for one craft in a second, whatever the machine. */
    private static final MachinePace ONE_CRAFT_A_SECOND = (dataset, plan, process) -> Math.min(1, 1 / process.performance().craftsPerSecond());

    private static Plans parts(String machine) {
        return plan(VANILLA_2).machine("crafting", machine);
    }

    private static double perSecond(ProductionPlan plan, String item) {
        return plan.targets().stream().filter(t -> t.itemId().equals(item)).mapToDouble(ProductionTarget::perSecond).findFirst().orElseThrow();
    }

    private static ProductionPlan raised(GameDataset dataset, ProductionPlan plan, MachinePace pace) {
        return new NonstopTargets(dataset, plan, pace).raise();
    }

    @Test
    void anOrdinaryPlanStays() {
        ProductionPlan plan = parts("assembling-machine-1").stocked("pipe", 1, 100).build();

        assertThat(raised(VANILLA_2, plan, MachinePace.FULL)).isSameAs(plan);
    }

    @Test
    void oneMachineWorksAllTheTime() {
        // A pipe takes half a second, and assembling machine 1 has a speed of 0.5.
        ProductionPlan plan = raised(VANILLA_2, parts("assembling-machine-1").nonstop("pipe", 100).build(), MachinePace.FULL);

        assertThat(perSecond(plan, "pipe")).isCloseTo(1, TOLERANCE);
        assertThat(plan.targets().getFirst().stock()).isEqualTo(100);
    }

    @Test
    void asManyMachinesAsThePlayersRateNeeds() {
        List<ProductionTarget> targets = List.of(new ProductionTarget("pipe", 1.5, RateUnit.PER_SECOND, 100, true));
        ProductionPlan plan = raised(VANILLA_2, parts("assembling-machine-1").build().withTargets(targets), MachinePace.FULL);

        assertThat(perSecond(plan, "pipe")).isCloseTo(2, TOLERANCE);
    }

    /** Machines of underground belts take belts, and some have to be left for the chest. */
    @Test
    void aPartThatGoesIntoAnotherStillFillsItsChest() {
        ProductionPlan plan = raised(VANILLA_2, parts("assembling-machine-1").nonstop("transport-belt", 100).nonstop("underground-belt", 50).build(), MachinePace.FULL);

        assertThat(perSecond(plan, "underground-belt")).isCloseTo(1, TOLERANCE);
        // Five belts for two underground belts, so 2.5 a second. Two machines make 4.
        assertThat(perSecond(plan, "transport-belt")).isCloseTo(1.5, TOLERANCE);
    }

    @Test
    void aSlowerMachineReplacesOneThatWaitsForInserters() {
        ProductionPlan plan = raised(VANILLA_2, parts("assembling-machine-2").nonstop("pipe", 100).build(), ONE_CRAFT_A_SECOND);

        assertThat(plan.recipeSetups().get("pipe").machineId()).isEqualTo("assembling-machine-1");
        assertThat(perSecond(plan, "pipe")).isCloseTo(1, TOLERANCE);
    }
}
