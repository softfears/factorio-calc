package com.factorioplanner.calculation;

import com.factorioplanner.gamedata.GameDataset;

/** Weights used to choose between equivalent solutions: spare resources first, machine time second. */
final class ResourceCost {

    private static final double SOLID = 1;
    private static final double FLUID = 0.05;
    private static final double PUMPED = 0.0001;
    private static final double MACHINE_SECOND = 0.00001;

    private final GameDataset dataset;

    ResourceCost(GameDataset dataset) {
        this.dataset = dataset;
    }

    double ofImport(String item) {
        return dataset.item(item).isFluid() ? FLUID : SOLID;
    }

    double ofCraft(Process process) {
        double seconds = process.performance() == null ? 1 : 1 / process.performance().craftsPerSecond();
        double cost = MACHINE_SECOND * seconds;
        switch (process.recipe().kind()) {
            case MINING -> cost += process.outputs().entrySet().stream()
                    .mapToDouble(e -> e.getValue() * ofImport(e.getKey())).sum();
            case PUMPING -> cost += PUMPED * process.outputs().values().stream().mapToDouble(Double::doubleValue).sum();
            default -> {
            }
        }
        return cost;
    }
}
