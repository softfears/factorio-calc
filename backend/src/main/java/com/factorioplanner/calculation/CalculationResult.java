package com.factorioplanner.calculation;

import com.factorioplanner.logistics.Bottleneck;
import com.factorioplanner.logistics.ItemTransport;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.recipe.RecipeKind;

import java.util.List;

/**
 * Complete answer of the engine. All rates are per second, all power values are watts.
 *
 * @param powerPlant {@code null} when power comes from outside
 */
public record CalculationResult(
        String datasetId,
        List<Step> steps,
        List<ItemBalance> items,
        List<Flow> flows,
        List<MachineSummary> machines,
        Power power,
        PowerPlant powerPlant,
        List<Bottleneck> bottlenecks,
        List<Cycle> cycles,
        List<Notice> notices) {

    public record Amount(String itemId, double perSecond) {
    }

    /**
     * One production step.
     *
     * @param machinesRequired theoretical need, e.g. 2.35
     * @param machinesBuilt    machines to place, e.g. 3; zero for processes without a machine
     * @param utilization      share of time the built machines work
     * @param itemsInProcess   for processes without a machine: items waiting at any moment (spoiling)
     * @param fuel             {@code null} when the step burns no fuel item
     */
    public record Step(
            String recipeId,
            RecipeKind kind,
            String machineId,
            MachineSetup setup,
            double craftsPerSecond,
            double machinesRequired,
            int machinesBuilt,
            double utilization,
            double speed,
            double speedBonus,
            double productivity,
            double consumptionMultiplier,
            double qualityChance,
            List<Amount> inputs,
            List<Amount> outputs,
            Amount fuel,
            StepPower power,
            int beaconsBuilt,
            InserterNeed inserters,
            double itemsInProcess) {
    }

    /**
     * @param averageElectricWatts machines at the calculated load, with drain and beacons
     * @param peakElectricWatts    all built machines working at once
     * @param averageInserterWatts inserters of these machines at the calculated load, not included above
     * @param peakInserterWatts    inserters that keep all built machines working
     * @param fuelWatts            energy taken from fuel
     * @param heatWatts            energy taken from heat pipes
     */
    public record StepPower(
            double averageElectricWatts, double peakElectricWatts, double averageInserterWatts, double peakInserterWatts,
            double fuelWatts, double heatWatts) {

        public double averageWithInserters() {
            return averageElectricWatts + averageInserterWatts;
        }

        public double peakWithInserters() {
            return peakElectricWatts + peakInserterWatts;
        }
    }

    /** @param inputPerMachine inserters feeding one machine; fluids need none */
    public record InserterNeed(int inputPerMachine, int outputPerMachine, int total) {
    }

    /**
     * @param imported taken from outside: raw resources and imported items
     * @param demanded part of the output that is a target of the plan
     * @param surplus  by-product nobody uses
     */
    public record ItemBalance(
            String itemId, double produced, double consumed, double imported, double demanded, double surplus,
            boolean raw, ItemTransport transport) {
    }

    /**
     * A connection of the dependency diagram. {@code null} source: from outside; {@code null} target: see role.
     */
    public record Flow(String sourceRecipeId, String targetRecipeId, String itemId, double perSecond, FlowRole role) {
    }

    public enum FlowRole {
        INGREDIENT, FUEL, TARGET, SURPLUS
    }

    public record MachineSummary(
            String machineId, double required, int built, double averageElectricWatts, double peakElectricWatts,
            double fuelWatts) {
    }

    /**
     * @param averageElectricWatts machines, beacons and inserters at the calculated load
     * @param peakElectricWatts    the same with all built machines working at once
     * @param inserterWatts        part of the peak taken by inserters
     */
    public record Power(
            double averageElectricWatts, double peakElectricWatts, double inserterWatts, double beaconWatts, double fuelWatts, double heatWatts) {
    }

    /**
     * The factory's own power plant.
     *
     * @param demandWatts   what it has to deliver
     * @param capacityWatts what the placed generators can deliver, on average over a day
     * @param accumulators  accumulators that carry the factory through the night or the day
     */
    public record PowerPlant(String sourceId, double demandWatts, double capacityWatts, int accumulators) {
    }

    public record Notice(String code, String message) {
    }
}
