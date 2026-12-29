package com.factorioplanner.production;

import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.gamedata.LabResearch;
import com.factorioplanner.gamedata.ProductivityResearch;
import com.factorioplanner.machine.Beacon;
import com.factorioplanner.machine.Effect;
import com.factorioplanner.machine.Machine;
import com.factorioplanner.machine.MachineKind;
import com.factorioplanner.machine.Module;
import com.factorioplanner.machine.Quality;
import com.factorioplanner.recipe.Recipe;
import com.factorioplanner.recipe.RecipeKind;

import java.util.List;
import java.util.Map;

/** The game's rules for modules, beacons, quality and research applied to one machine. */
public final class MachinePerformanceCalculator {

    /** Neither speed nor energy use can fall below 20 %. */
    static final double MINIMUM_MULTIPLIER = 0.2;

    private final GameDataset dataset;

    public MachinePerformanceCalculator(GameDataset dataset) {
        this.dataset = dataset;
    }

    public MachinePerformance calculate(Recipe recipe, MachineSetup setup, Map<String, Integer> researchLevels) {
        Machine machine = dataset.machine(setup.machineId());
        Quality quality = dataset.quality(setup.qualityId());

        double speedBonus = effect(Effect.SPEED, setup);
        double speedMultiplier = recipe.fixedDuration() ? 1 : Math.max(MINIMUM_MULTIPLIER, 1 + speedBonus);
        double qualityMultiplier = machine.qualityAffectsSpeed() && !recipe.fixedDuration() ? quality.multiplier() : 1;
        double speed = recipe.fixedDuration() ? 1 : machine.speed() * qualityMultiplier * speedMultiplier * researchSpeed(machine, researchLevels);

        double consumption = consumption(setup);
        double activeWatts = recipe.powerWatts() != null
                ? recipe.powerWatts()
                : machine.energy().activeWatts() * consumption;

        return new MachinePerformance(
                machine, setup, speed, speedBonus,
                productivity(recipe, machine, setup, researchLevels),
                consumption,
                Math.max(0, effect(Effect.QUALITY, setup)),
                speed / recipe.seconds(),
                activeWatts,
                machine.energy().drainWatts());
    }

    /** Energy use of a working machine compared with one without modules and beacons. */
    public double consumption(MachineSetup setup) {
        return Math.max(MINIMUM_MULTIPLIER, 1 + effect(Effect.CONSUMPTION, setup));
    }

    private double productivity(Recipe recipe, Machine machine, MachineSetup setup, Map<String, Integer> researchLevels) {
        if (recipe.fixedDuration()) {
            return 0;
        }
        double bonus = machine.baseProductivity()
                + Math.max(0, effect(Effect.PRODUCTIVITY, setup))
                + researchBonus(recipe, researchLevels);
        return recipe.maximumProductivity() == null ? bonus : Math.min(bonus, recipe.maximumProductivity());
    }

    private double researchBonus(Recipe recipe, Map<String, Integer> levels) {
        double bonus = 0;
        for (ProductivityResearch research : dataset.content().productivityResearch()) {
            int level = levels.getOrDefault(research.id(), 0);
            bonus += level * research.recipes().getOrDefault(recipe.id(), 0.0);
            if (recipe.kind() == RecipeKind.MINING) {
                bonus += level * research.miningPerLevel();
            } else if (recipe.kind() == RecipeKind.RESEARCH) {
                bonus += level * research.researchPerLevel();
            }
        }
        return bonus;
    }

    /** Multiplies the effect of modules instead of adding to it, as measured in the game. */
    private double researchSpeed(Machine machine, Map<String, Integer> levels) {
        LabResearch research = dataset.content().labResearch();
        return machine.kind() == MachineKind.LABORATORY ? 1 + research.speedBonus(levels.getOrDefault(research.id(), 0)) : 1;
    }

    private double effect(Effect effect, MachineSetup setup) {
        double total = sum(effect, setup.modules());
        for (BeaconSelection selection : setup.beacons()) {
            Beacon beacon = dataset.beacon(selection.beaconId());
            // Weaker transmission applies to every beacon, so all beacons of the same type count together.
            int sameType = setup.beacons().stream()
                    .filter(b -> b.beaconId().equals(selection.beaconId())).mapToInt(BeaconSelection::count).sum();
            double transmission = beacon.transmission(sameType, dataset.quality(selection.qualityId()));
            total += selection.count() * transmission * sum(effect, selection.modules());
        }
        return total;
    }

    private double sum(Effect effect, List<ModuleSelection> modules) {
        double total = 0;
        for (ModuleSelection selection : modules) {
            Module module = dataset.module(selection.moduleId());
            total += selection.count() * module.effect(effect, dataset.quality(selection.qualityId()));
        }
        return total;
    }
}
