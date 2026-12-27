package com.factorioplanner.production;

import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.machine.Effect;
import com.factorioplanner.machine.Module;
import com.factorioplanner.machine.Quality;
import com.factorioplanner.support.Datasets;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Expected values follow the module and beacon rules of the game, worked out by hand in the comments. */
class MachinePerformanceCalculatorTest {

    private static final List<ModuleSelection> FOUR_PRODUCTIVITY_3 =
            List.of(new ModuleSelection("productivity-module-3", null, 4));
    private static final List<BeaconSelection> EIGHT_BEACONS = List.of(
            new BeaconSelection("beacon", null, 8, null, List.of(new ModuleSelection("speed-module-3", null, 2))));

    private static MachinePerformance calculate(GameDataset dataset, String recipe, MachineSetup setup, Map<String, Integer> research) {
        MachineSetup complete = new MachineSetup(setup.machineId(), setup.qualityId(),
                setup.modules() == null ? List.of() : setup.modules(), setup.beacons() == null ? List.of() : setup.beacons());
        return new MachinePerformanceCalculator(dataset).calculate(dataset.recipe(recipe), complete, research);
    }

    private static MachinePerformance calculate(GameDataset dataset, String recipe, MachineSetup setup) {
        return calculate(dataset, recipe, setup, Map.of());
    }

    @Test
    void plainMachineWorksAtItsCraftingSpeed() {
        MachinePerformance p = calculate(Datasets.VANILLA_2, "electronic-circuit",
                new MachineSetup("assembling-machine-2", null, null, null));

        assertThat(p.speed()).isEqualTo(0.75);
        assertThat(p.craftsPerSecond()).isEqualTo(1.5);
        assertThat(p.activeWatts()).isEqualTo(150_000);
        assertThat(p.drainWatts()).isEqualTo(5_000);
    }

    @Test
    void beaconsBeforeVersion2AddUpLinearly() {
        // 1.25 * (1 - 4*0.15 + 8 beacons * 2 modules * 0.5 effect * 0.5 transmission) = 5.5
        MachinePerformance p = calculate(Datasets.VANILLA_1, "electronic-circuit",
                new MachineSetup("assembling-machine-3", null, FOUR_PRODUCTIVITY_3, EIGHT_BEACONS));

        assertThat(p.speed()).isCloseTo(5.5, within(1e-9));
        assertThat(p.productivity()).isCloseTo(0.4, within(1e-9));
        // 1 + 4*0.8 + 8*2*0.7*0.5
        assertThat(p.consumptionMultiplier()).isCloseTo(9.8, within(1e-9));
    }

    @Test
    void beaconsSinceVersion2HaveDiminishingReturns() {
        // 1.25 * (1 - 0.6 + 8 * 1.5 * 0.3535 * 2 * 0.5) = 5.8025
        MachinePerformance p = calculate(Datasets.VANILLA_2, "electronic-circuit",
                new MachineSetup("assembling-machine-3", null, FOUR_PRODUCTIVITY_3, EIGHT_BEACONS));

        assertThat(p.speed()).isCloseTo(5.8025, within(1e-9));
    }

    @Test
    void beaconsOfOneTypeShareTheirProfileEvenWithDifferentModules() {
        List<BeaconSelection> split = List.of(
                new BeaconSelection("beacon", null, 4, null, List.of(new ModuleSelection("speed-module-3", null, 2))),
                new BeaconSelection("beacon", null, 4, null, List.of(new ModuleSelection("speed-module-3", null, 2))));

        assertThat(calculate(Datasets.VANILLA_2, "electronic-circuit",
                new MachineSetup("assembling-machine-3", null, FOUR_PRODUCTIVITY_3, split)).speed())
                .isCloseTo(5.8025, within(1e-9));
    }

    @Test
    void qualityImprovesMachineModuleAndBeacon() {
        // machine 1.25*2.5, modules 4*0.5*2.5 = 5, one beacon (1.5 + 5*0.2) * 2 * 0.5 = 2.5
        MachinePerformance p = calculate(Datasets.SPACE_AGE, "electronic-circuit", new MachineSetup(
                "assembling-machine-3", "legendary", List.of(new ModuleSelection("speed-module-3", "legendary", 4)),
                List.of(new BeaconSelection("beacon", "legendary", 1, null, List.of(new ModuleSelection("speed-module-3", null, 2))))));

        assertThat(p.speed()).isCloseTo(3.125 * 8.5, within(1e-9));
    }

    @Test
    void qualityDoesNotWorsenPenalties() {
        MachinePerformance p = calculate(Datasets.SPACE_AGE, "electronic-circuit", new MachineSetup(
                "assembling-machine-3", null, List.of(new ModuleSelection("productivity-module-3", "legendary", 4)), null));

        assertThat(p.productivity()).isCloseTo(1.0, within(1e-9));
        assertThat(p.speed()).isCloseTo(1.25 * 0.4, within(1e-9));
    }

    @Test
    void speedAndEnergyNeverFallBelowOneFifth() {
        MachinePerformance slow = calculate(Datasets.VANILLA_1, "rocket-part",
                new MachineSetup("rocket-silo", null, FOUR_PRODUCTIVITY_3, null));
        assertThat(slow.speed()).isCloseTo(0.4, within(1e-9));

        MachinePerformance frugal = calculate(Datasets.VANILLA_2, "electronic-circuit", new MachineSetup(
                "assembling-machine-3", null, List.of(new ModuleSelection("efficiency-module-3", null, 4)), null));
        assertThat(frugal.consumptionMultiplier()).isEqualTo(0.2);
    }

    @Test
    void builtInAndResearchedProductivityAreCapped() {
        MachineSetup foundry = new MachineSetup("foundry", null, List.of(new ModuleSelection("productivity-module-3", null, 4)), null);

        assertThat(calculate(Datasets.SPACE_AGE, "casting-steel", foundry).productivity()).isCloseTo(0.9, within(1e-9));
        assertThat(calculate(Datasets.SPACE_AGE, "casting-steel", foundry, Map.of("steel-plate-productivity", 5)).productivity())
                .isCloseTo(1.4, within(1e-9));
        assertThat(calculate(Datasets.SPACE_AGE, "casting-steel", foundry, Map.of("steel-plate-productivity", 100)).productivity())
                .isEqualTo(3.0);
    }

    @Test
    void miningResearchAppliesToDrillsOnly() {
        Map<String, Integer> research = Map.of("mining-productivity", 3);

        assertThat(calculate(Datasets.VANILLA_2, "mine:iron-ore", new MachineSetup("electric-mining-drill", null, null, null), research)
                .productivity()).isCloseTo(0.3, within(1e-9));
        assertThat(calculate(Datasets.VANILLA_2, "iron-plate", new MachineSetup("stone-furnace", null, null, null), research)
                .productivity()).isZero();
    }

    /** Values shown by the game, https://wiki.factorio.com/Module */
    @Test
    void qualityOfModulesIsRoundedDown() {
        Map<String, List<Double>> shown = Map.of(
                "productivity-module", List.of(0.04, 0.05, 0.06, 0.07, 0.1),
                "productivity-module-2", List.of(0.06, 0.07, 0.09, 0.11, 0.15),
                "productivity-module-3", List.of(0.1, 0.13, 0.16, 0.19, 0.25),
                "speed-module-3", List.of(0.5, 0.65, 0.8, 0.95, 1.25),
                "efficiency-module", List.of(-0.3, -0.39, -0.48, -0.57, -0.75),
                "quality-module-3", List.of(0.025, 0.032, 0.04, 0.047, 0.062));

        shown.forEach((id, values) -> {
            Module module = Datasets.SPACE_AGE.module(id);
            Effect main = Effect.valueOf(id.startsWith("efficiency") ? "CONSUMPTION" : module.category().toUpperCase(Locale.ROOT));
            List<Quality> qualities = Datasets.SPACE_AGE.content().qualities();
            for (int i = 0; i < values.size(); i++) {
                assertThat(module.effect(main, qualities.get(i))).as(id + " " + qualities.get(i).id()).isCloseTo(values.get(i), within(1e-9));
            }
        });
    }

    /** Two slots whatever the quality of the furnace; quality makes the furnace and the modules stronger. */
    @Test
    void electricFurnaceWithModules() {
        assertThat(Datasets.SPACE_AGE.machine("electric-furnace").moduleSlots()).isEqualTo(2);

        // 2 * 2.5 * (1 + 2 * 1.25), 180 kW * (1 + 2 * 0.7)
        MachinePerformance fast = calculate(Datasets.SPACE_AGE, "iron-plate", new MachineSetup(
                "electric-furnace", "legendary", List.of(new ModuleSelection("speed-module-3", "legendary", 2)), null));
        assertThat(fast.speed()).isCloseTo(17.5, within(1e-9));
        assertThat(fast.activeWatts()).isCloseTo(432_000, within(1e-6));

        // 2 * (1 - 2 * 0.15), 180 kW * (1 + 2 * 0.8)
        MachinePerformance productive = calculate(Datasets.SPACE_AGE, "iron-plate", new MachineSetup(
                "electric-furnace", null, List.of(new ModuleSelection("productivity-module-3", null, 2)), null));
        assertThat(productive.speed()).isCloseTo(1.4, within(1e-9));
        assertThat(productive.productivity()).isCloseTo(0.2, within(1e-9));
        assertThat(productive.activeWatts()).isCloseTo(468_000, within(1e-6));
    }
}
