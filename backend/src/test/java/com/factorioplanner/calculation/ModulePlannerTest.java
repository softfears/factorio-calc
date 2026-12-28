package com.factorioplanner.calculation;

import com.factorioplanner.calculation.CalculationResult.Step;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.LayoutAnalysis;
import com.factorioplanner.factory.LayoutAnalyzer;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.factory.LayoutGenerator;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.production.ModuleGoal;
import com.factorioplanner.production.ModuleSelection;
import com.factorioplanner.production.PowerSettings;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.support.Plans;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static com.factorioplanner.support.Datasets.SPACE_AGE;
import static com.factorioplanner.support.Datasets.VANILLA_1;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;

class ModulePlannerTest {

    private static CalculationResult calculate(GameDataset dataset, Plans plan) {
        return new ProductionCalculator().calculate(dataset, plan.build());
    }

    private static Step step(CalculationResult result, String recipeId) {
        return result.steps().stream().filter(s -> s.recipeId().equals(recipeId)).findFirst().orElseThrow();
    }

    private static int machines(CalculationResult result) {
        return result.steps().stream().mapToInt(Step::machinesBuilt).sum();
    }

    private static double watts(CalculationResult result) {
        return result.power().averageElectricWatts();
    }

    private static double ore(CalculationResult result) {
        return step(result, "mine:iron-ore").craftsPerSecond();
    }

    private static Plans circuits() {
        return plan(SPACE_AGE).on("nauvis").perMinute("electronic-circuit", 600);
    }

    private static Plans science() {
        return plan(SPACE_AGE).on("nauvis").perMinute("automation-science-pack", 60).perMinute("logistic-science-pack", 60)
                .perMinute("chemical-science-pack", 60);
    }

    @Test
    void nothingChangesUntilThePlayerAsksForModules() {
        assertThat(calculate(SPACE_AGE, science()).steps()).allSatisfy(s ->
                assertThat(s.setup() == null || s.setup().modules().isEmpty()).isTrue());
    }

    @Test
    void speedModulesSaveMachines() {
        // 600/min needs 6.67 machines at speed 0.75. Two speed modules make it 4.76, so 5 machines.
        Step step = step(calculate(SPACE_AGE, circuits().modules(ModuleGoal.FEWER_MACHINES, 1)), "electronic-circuit");
        assertThat(step.setup().modules()).containsExactly(new ModuleSelection("speed-module", null, 2));
        assertThat(step.machinesBuilt()).isEqualTo(5);
    }

    @Test
    void aMachineThatHasTimeToSpareSavesPowerInstead() {
        Step step = step(calculate(SPACE_AGE, plan(SPACE_AGE).perMinute("electronic-circuit", 30)
                .modules(ModuleGoal.FEWER_MACHINES, 1)), "electronic-circuit");
        assertThat(step.machinesBuilt()).isEqualTo(1);
        assertThat(step.setup().modules()).containsExactly(new ModuleSelection("efficiency-module", null, 2));
    }

    @Test
    void doesNotWasteModulesBelowTheLowestConsumption() {
        // 20% is the least a machine can use. Two of the three slots of a drill reach it with the third tier.
        Step drills = step(calculate(SPACE_AGE, circuits().modules(ModuleGoal.LESS_POWER, 3)), "mine:iron-ore");
        assertThat(drills.setup().modules()).containsExactly(new ModuleSelection("efficiency-module-3", null, 2));
        assertThat(drills.consumptionMultiplier()).isEqualTo(0.2);
    }

    @Test
    void everyGoalReachesWhatItPromises() {
        CalculationResult none = calculate(SPACE_AGE, science());
        assertThat(machines(calculate(SPACE_AGE, science().modules(ModuleGoal.FEWER_MACHINES, 1)))).isLessThan(machines(none));
        assertThat(watts(calculate(SPACE_AGE, science().modules(ModuleGoal.LESS_POWER, 1)))).isLessThan(0.6 * watts(none));
        assertThat(ore(calculate(SPACE_AGE, science().modules(ModuleGoal.FEWER_RESOURCES, 1)))).isLessThan(0.85 * ore(none));
        CalculationResult auto = calculate(SPACE_AGE, science().modules(ModuleGoal.AUTO, 1));
        assertThat(ore(auto)).isLessThan(0.95 * ore(none));
        assertThat(machines(auto)).isLessThan(machines(none));
    }

    @Test
    void automaticChoiceDependsOnThePlace() {
        CalculationResult result = calculate(SPACE_AGE, science().modules(ModuleGoal.AUTO, 1));
        assertThat(step(result, "chemical-science-pack").setup().modules()).containsExactly(new ModuleSelection("productivity-module", null, 2));
        assertThat(step(result, "mine:iron-ore").setup().modules()).containsExactly(new ModuleSelection("efficiency-module", null, 3));
        assertThat(step(result, "electronic-circuit").setup().modules()).extracting(ModuleSelection::moduleId).contains("speed-module");
    }

    @Test
    void packsForLaboratoriesGetProductivityToo() {
        CalculationResult result = calculate(SPACE_AGE, plan(SPACE_AGE).on("nauvis")
                .perMinute("laboratories:60:automation+logistic", 60).modules(ModuleGoal.AUTO, 1));
        assertThat(result.steps()).filteredOn(s -> s.recipeId().startsWith("laboratories:") || s.recipeId().endsWith("science-pack"))
                .hasSize(3).allSatisfy(s -> assertThat(s.productivity()).isGreaterThan(0));
    }

    @Test
    void productivityStaysOutOfEndProducts() {
        // Belts are not intermediate products, so the game refuses productivity modules there.
        CalculationResult result = calculate(SPACE_AGE, plan(SPACE_AGE).perMinute("transport-belt", 600).modules(ModuleGoal.FEWER_RESOURCES, 2));
        assertThat(step(result, "transport-belt").productivity()).isZero();
        assertThat(step(result, "iron-gear-wheel").productivity()).isEqualTo(0.12);
    }

    @Test
    void manyProductivityModulesDoNotStopTheMachine() {
        // Eight third-tier modules alone would leave the lowest speed the game allows.
        Step step = step(calculate(SPACE_AGE, plan(SPACE_AGE).on("aquilo").perMinute("cryogenic-science-pack", 60).modules(ModuleGoal.FEWER_RESOURCES, 3)), "cryogenic-science-pack");
        assertThat(step.setup().modules()).containsExactly(
                new ModuleSelection("productivity-module-3", null, 7), new ModuleSelection("speed-module-3", null, 1));
    }

    @Test
    void choicesOfThePlayerStay() {
        List<ModuleSelection> own = List.of(new ModuleSelection("quality-module", null, 1));
        CalculationResult result = calculate(SPACE_AGE, circuits().modules(ModuleGoal.AUTO, 3)
                .recipeSetup("electronic-circuit", new MachineSetup(null, null, own, null))
                .machineSetup("electric-mining-drill", new MachineSetup(null, null, List.of(), null)));
        assertThat(step(result, "electronic-circuit").setup().modules()).isEqualTo(own);
        assertThat(step(result, "mine:iron-ore").setup().modules()).isEmpty();
        assertThat(step(result, "copper-cable").setup().modules()).isNotEmpty();
    }

    @Test
    void olderGameHasItsOwnModules() {
        CalculationResult result = calculate(VANILLA_1, plan(VANILLA_1).perMinute("electronic-circuit", 600).modules(ModuleGoal.LESS_POWER, 1));
        assertThat(step(result, "electronic-circuit").setup().modules()).containsExactly(new ModuleSelection("effectivity-module", null, 2));
    }

    @ParameterizedTest
    @CsvSource({"AUTO, CHAIN", "AUTO, MAIN_BUS", "FEWER_MACHINES, CHAIN", "LESS_POWER, MAIN_BUS", "FEWER_RESOURCES, MAIN_BUS"})
    void theDrawingKeepsTheChosenModules(ModuleGoal goal, LayoutArrangement arrangement) {
        ProductionPlan plan = science().modules(goal, 2).build();
        CalculationResult result = new ProductionCalculator().calculate(SPACE_AGE, plan);
        FactoryLayout layout = new LayoutGenerator().generate(SPACE_AGE, plan, result, arrangement);
        result.steps().stream().filter(s -> s.machineId() != null && SPACE_AGE.machine(s.machineId()).moduleSlots() > 0)
                .forEach(s -> assertThat(layout.nodes()).filteredOn(n -> s.recipeId().equals(n.recipeId()))
                        .isNotEmpty().allSatisfy(n -> assertThat(n.setup().modules()).isEqualTo(s.setup().modules())));
        // The settings may change for the next factory, and this one still reaches its goals.
        ProductionPlan later = science().build();
        LayoutAnalysis analysis = new LayoutAnalyzer().analyze(SPACE_AGE, later, layout);
        assertThat(analysis.targets()).isNotEmpty().allSatisfy(t -> assertThat(t.delivered()).isGreaterThan(0.999 * t.demanded()));
    }

    @Test
    void theOwnPowerPlantFollowsTheModules() {
        PowerSettings plant = new PowerSettings("steam", null, true, 0.0, true);
        CalculationResult none = calculate(SPACE_AGE, circuits().poweredBy(plant));
        CalculationResult fast = calculate(SPACE_AGE, circuits().poweredBy(plant).modules(ModuleGoal.FEWER_MACHINES, 1));
        CalculationResult saving = calculate(SPACE_AGE, circuits().poweredBy(plant).modules(ModuleGoal.LESS_POWER, 1));
        assertThat(fast.powerPlant().capacityWatts()).isGreaterThan(none.powerPlant().capacityWatts());
        assertThat(saving.powerPlant().capacityWatts()).isLessThan(none.powerPlant().capacityWatts());
    }
}
