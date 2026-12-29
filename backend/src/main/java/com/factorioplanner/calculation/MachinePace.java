package com.factorioplanner.calculation;

import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.ProductionPlan;

/** How fast a machine can work when inserters bring its ingredients and take its products. */
@FunctionalInterface
public interface MachinePace {

    /** Nothing slows machines down. */
    MachinePace FULL = (dataset, plan, process) -> 1;

    /** @return part of the machine's full speed, above 0 and at most 1 */
    double share(GameDataset dataset, ProductionPlan plan, Process process);
}
