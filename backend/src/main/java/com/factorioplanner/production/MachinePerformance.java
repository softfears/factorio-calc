package com.factorioplanner.production;

import com.factorioplanner.machine.EnergyType;
import com.factorioplanner.machine.Machine;

/**
 * What one machine does with a given recipe and equipment.
 *
 * @param speed                 effective crafting speed
 * @param speedBonus            sum of module and beacon speed effects, before the lower limit
 * @param productivity          total productivity bonus after the recipe's cap
 * @param consumptionMultiplier factor for energy use after the lower limit
 * @param qualityChance         chance of a better product
 * @param craftsPerSecond       crafts finished by one machine working without breaks
 * @param activeWatts           draw while working, without drain
 * @param setup                 equipment that really applies to this recipe
 */
public record MachinePerformance(
        Machine machine,
        MachineSetup setup,
        double speed,
        double speedBonus,
        double productivity,
        double consumptionMultiplier,
        double qualityChance,
        double craftsPerSecond,
        double activeWatts,
        double drainWatts) {

    public EnergyType energyType() {
        return machine.energy().type();
    }

    /** Fuel energy burned per craft, in joules. */
    public double fuelJoulesPerCraft() {
        return energyType() == EnergyType.BURNER
                ? activeWatts / machine.energy().effectivity() / craftsPerSecond
                : 0;
    }
}
