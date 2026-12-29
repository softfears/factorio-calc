package com.factorioplanner.construction;

import com.factorioplanner.calculation.MachinePace;
import com.factorioplanner.calculation.Process;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.logistics.LogisticsCalculator;
import com.factorioplanner.production.ProductionPlan;

import java.util.stream.Stream;

/** The pace of a machine as an exported factory builds it, with the inserters and belts that the player has. */
public final class DesignedPace implements MachinePace {

    /**
     * Designs count on what inserters move at worst. In Factorio 2.1.28 machines of building parts got up to 1.4 times as much,
     * and with supplies planned for less they took the ingredients of the machines behind them.
     */
    static final double FASTEST_INSERTERS = 1.4;

    @Override
    public double share(GameDataset dataset, ProductionPlan plan, Process process) {
        LogisticsCalculator logistics = new LogisticsCalculator(dataset, plan.logistics());
        RowTask task = RowTask.create(process.id(), process, 1, 1, dataset);
        if (!RowDesigner.isPossible(task)) {
            return 1;
        }
        Belt belt = logistics.defaultBelt();
        Stream.concat(task.inputs().keySet().stream(), task.outputs().keySet().stream()).forEach(item -> task.belts().put(item, belt));
        return Math.min(1, new RowDesigner(dataset, logistics).largestShare(task) * FASTEST_INSERTERS);
    }
}
