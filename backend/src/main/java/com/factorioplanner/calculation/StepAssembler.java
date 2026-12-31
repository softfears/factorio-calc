package com.factorioplanner.calculation;

import com.factorioplanner.calculation.CalculationResult.Amount;
import com.factorioplanner.calculation.CalculationResult.InserterNeed;
import com.factorioplanner.calculation.CalculationResult.Step;
import com.factorioplanner.calculation.CalculationResult.StepPower;
import com.factorioplanner.common.WholeUnits;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.LogisticsCalculator;
import com.factorioplanner.machine.EnergyType;
import com.factorioplanner.production.BeaconSelection;
import com.factorioplanner.production.MachinePerformance;

import java.util.List;
import java.util.Map;

/** Turns the rate of a process into machines, power and inserters. */
public final class StepAssembler {

    private final GameDataset dataset;
    private final LogisticsCalculator logistics;

    public StepAssembler(GameDataset dataset, LogisticsCalculator logistics) {
        this.dataset = dataset;
        this.logistics = logistics;
    }

    Step assemble(Process process, double crafts, Map<String, Integer> reactors, int atLeast) {
        List<Amount> inputs = amounts(process.inputs(), crafts);
        List<Amount> outputs = amounts(process.production(), crafts);
        MachinePerformance performance = process.performance();
        if (performance == null) {
            return new Step(process.id(), process.recipe().kind(), null, null, crafts, 0, 0, 0, 0, 0, 0, 0, 0,
                    inputs, outputs, null, new StepPower(0, 0, 0, 0, 0, 0), 0, new InserterNeed(0, 0, 0),
                    crafts * process.recipe().seconds());
        }
        double required = crafts / performance.craftsPerSecond();
        int built = Math.max(atLeast, built(process, required, reactors));
        return new Step(
                process.id(), process.recipe().kind(), performance.machine().id(), performance.setup(), crafts,
                required, built, built == 0 ? 0 : required / built,
                performance.speed(), performance.speedBonus(), performance.productivity(),
                performance.consumptionMultiplier(), performance.qualityChance(),
                inputs, outputs,
                process.fuelItem() == null ? null : new Amount(process.fuelItem(), process.fuelPerCraft() * crafts),
                power(process, required, built), beacons(performance, built),
                inserters(process, crafts, built), 0);
    }

    /** Machines to place. Reactors of a group are all needed, because each of them adds to its neighbours. */
    static int built(Process process, double required, Map<String, Integer> reactors) {
        Integer group = reactors.get(process.performance().machine().id());
        return group != null ? group : WholeUnits.toBuild(required);
    }

    public StepPower power(Process process, double required, int built) {
        MachinePerformance performance = process.performance();
        double crafts = performance.craftsPerSecond();
        // As many as machines at full speed need, whatever the current load.
        int inserters = inserters(process, crafts * built, built).total();
        double active = performance.activeWatts();
        double beacons = beaconWatts(performance, built);
        EnergyType type = performance.energyType();
        boolean electric = type == EnergyType.ELECTRIC;
        return new StepPower(
                (electric ? required * active + built * performance.drainWatts() : 0) + beacons,
                (electric ? built * (active + performance.drainWatts()) : 0) + beacons,
                logistics.inserterWatts(carried(process) * crafts * required, inserters),
                logistics.inserterWatts(carried(process) * crafts * built, inserters),
                type == EnergyType.BURNER ? required * active / performance.machine().energy().effectivity() : 0,
                type == EnergyType.HEAT ? required * active : 0);
    }

    double beaconWatts(MachinePerformance performance, int built) {
        return performance.setup().beacons().stream()
                .mapToDouble(b -> b.built(built) * dataset.beacon(b.beaconId()).powerWatts()
                        * dataset.quality(b.qualityId()).beaconPowerMultiplier()).sum();
    }

    private static int beacons(MachinePerformance performance, int built) {
        return performance.setup().beacons().stream().mapToInt((BeaconSelection b) -> b.built(built)).sum();
    }

    private InserterNeed inserters(Process process, double crafts, int built) {
        if (built == 0) {
            return new InserterNeed(0, 0, 0);
        }
        int in = logistics.insertersFor(solids(process.consumption()) * crafts / built);
        int out = logistics.insertersFor(takenOut(process) * crafts / built);
        return new InserterNeed(in, out, (in + out) * built);
    }

    /** Items that inserters move for one craft. */
    private double carried(Process process) {
        return solids(process.consumption()) + takenOut(process);
    }

    /** Drills and offshore pumps put their product straight on a belt or into a pipe. */
    private double takenOut(Process process) {
        return process.recipe().kind().isExtraction() ? 0 : solids(process.production());
    }

    private double solids(Map<String, Double> amounts) {
        return amounts.entrySet().stream().filter(e -> dataset.item(e.getKey()).isSolid())
                .mapToDouble(Map.Entry::getValue).sum();
    }

    private static List<Amount> amounts(Map<String, Double> perCraft, double crafts) {
        return perCraft.entrySet().stream().map(e -> new Amount(e.getKey(), e.getValue() * crafts)).toList();
    }
}
