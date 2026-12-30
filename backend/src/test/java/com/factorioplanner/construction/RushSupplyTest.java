package com.factorioplanner.construction;

import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.LayoutAnalyzer;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.factory.LayoutGenerator;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.support.Plans;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static com.factorioplanner.support.Datasets.SPACE_AGE;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class RushSupplyTest {

    /**
     * Machines for processing units and electric furnaces, rounded up in each of three equal factories, took so many red circuits
     * that those for productivity modules, the last ones on the bus, went short for hours.
     */
    @Test
    void redCircuitsSufficeForAllUsersAtFullSpeed() {
        BuildTask planned = sixPacks(200).divided(3);
        assertThat(made(planned, "advanced-circuit")).isLessThan(taken(planned, "advanced-circuit"));

        BuildTask task = RushSupply.onBus(planned);

        assertThat(List.of("advanced-circuit", "electronic-circuit", "copper-cable", "plastic-bar", "copper-plate", "steel-plate"))
                .allSatisfy(item -> assertThat(made(task, item)).as(item).isGreaterThanOrEqualTo(taken(task, item) * 0.999));
        assertThat(made(task, "petroleum-gas")).as("gas for more plastic").isGreaterThan(made(planned, "petroleum-gas") * 1.05);
        assertThat(task.tasks()).allSatisfy((id, t) -> assertThat(t.machines() * t.utilization()).as(id)
                .isCloseTo(planned.tasks().get(id).machines() * planned.tasks().get(id).utilization(), within(1e-6)));
    }

    /** A compact factory of three equal parts rounds the users up in each of them, but must not grow more than it has to. */
    @Test
    void redCircuitsSufficeInEachPartOfACompactFactory() {
        BuildTask planned = sixPacks(500).divided(3).divided(3);
        assertThat(made(planned, "advanced-circuit") * 1.05).isLessThan(taken(planned, "advanced-circuit"));

        Map<String, RowTask> parts = RushSupply.inParts(List.copyOf(planned.tasks().values()), planned.nets()).stream().collect(Collectors.toMap(RowTask::nodeId, t -> t));
        BuildTask task = new BuildTask(parts, planned.nets(), planned.laboratories(), planned.omissions(), planned.copies());

        assertThat(made(task, "advanced-circuit") * 1.05).isGreaterThanOrEqualTo(taken(task, "advanced-circuit") * 0.999);
        assertThat(parts.values()).filteredOn(t -> t.machine().categories().contains("smelting"))
                .allSatisfy(t -> assertThat(t.machines()).isEqualTo(planned.tasks().get(t.nodeId()).machines()));
    }

    /** A machine that works a tenth of the time does not need ten times as many makers. */
    @Test
    void smallFactoriesStaySmall() {
        BuildTask planned = sixPacks(10);
        BuildTask task = RushSupply.onBus(planned);

        assertThat(task.tasks()).allSatisfy((id, t) -> {
            RowTask before = planned.tasks().get(id);
            if (!t.machine().categories().contains("smelting")) {
                double working = before.machines() * before.utilization();
                int extra = t.fluids().isEmpty() ? 0 : 1;
                assertThat(t.machines()).as(id).isLessThanOrEqualTo(Math.max(before.machines(), Math.max((int) Math.ceil(working * 1.15), (int) Math.ceil(working) + extra)));
            }
        });
    }

    /** One sulfur plant that worked at full speed until its belts were full took the gas from the plastic for almost an hour. */
    @Test
    void aSmallFactoryGetsASpareRefinery() {
        BuildTask planned = sixPacks(20);
        BuildTask task = RushSupply.onBus(planned);

        assertThat(made(planned, "petroleum-gas")).isLessThan(taken(planned, "petroleum-gas"));
        assertThat(made(task, "petroleum-gas")).isGreaterThan(made(planned, "petroleum-gas") * 1.1);
    }

    private static BuildTask sixPacks(double perMinute) {
        Plans plans = plan(SPACE_AGE);
        for (String pack : List.of("automation", "logistic", "military", "chemical", "production", "utility")) {
            plans = plans.perMinute(pack + "-science-pack", perMinute);
        }
        ProductionPlan plan = plans.build();
        FactoryLayout layout = new LayoutGenerator().generate(SPACE_AGE, plan, new ProductionCalculator().calculate(SPACE_AGE, plan), LayoutArrangement.MAIN_BUS);
        return new PlanReader(SPACE_AGE, plan, layout, new LayoutAnalyzer().analyze(SPACE_AGE, plan, layout), FactoryPart.ALL, 0).task();
    }

    private static double made(BuildTask task, String item) {
        return peak(task, item, true);
    }

    private static double taken(BuildTask task, String item) {
        return peak(task, item, false);
    }

    private static double peak(BuildTask task, String item, boolean isOutput) {
        return task.tasks().values().stream().mapToDouble(t -> PlanReader.rate(t, item, isOutput) / t.utilization()).sum();
    }
}
