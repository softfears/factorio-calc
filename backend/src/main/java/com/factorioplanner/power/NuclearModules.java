package com.factorioplanner.power;

import com.factorioplanner.gamedata.GameDataset;

/**
 * The integrated blueprint uses independent modules of one, two or four reactors. Keep the
 * fuel reserve in the calculation consistent with the number of reactors that can actually burn.
 */
public record NuclearModules(double heatWatts, double exchangerWatts, int maxExchangers,
                             double ownWattsPerReactor, double secondsPerCell, boolean grouped) {
    public static NuclearModules of(GameDataset dataset, boolean grouped) {
        var burn = dataset.recipe("burn:uranium-fuel-cell");
        double heat = burn.products().stream().filter(p -> p.item().equals("heat")).findFirst().orElseThrow()
                .amount() / burn.seconds() * PowerSource.WATTS_PER_UNIT;
        double exchanger = dataset.machine("heat-exchanger").energy().activeWatts();
        boolean legacy = dataset.content().gameVersion().startsWith("1.");
        int cap = Integer.MAX_VALUE;
        if (legacy) {
            var boiling = dataset.recipe("boil:heat-exchanger");
            double water = boiling.ingredients().stream().filter(p -> p.item().equals("water")).findFirst().orElseThrow()
                    .amount() / boiling.seconds();
            cap = 4 * (int) (dataset.recipe("pump:water").products().getFirst().amount() / water);
        }
        var input = dataset.inserter("inserter");
        var output = dataset.inserter("long-handed-inserter");
        double own = input.activeWatts() + input.drainWatts() + output.activeWatts() + output.drainWatts()
                + (legacy ? 0 : 1_000);
        return new NuclearModules(heat, exchanger, cap, own, burn.seconds(), grouped);
    }

    public int mostReactors() {
        return grouped ? 4 : 1;
    }

    public double usableWatts(int reactors) {
        return Math.min(heatWatts * reactors * (1 + ReactorGrid.bonus(reactors)), exchangerWatts * maxExchangers)
                - ownWattsPerReactor * reactors;
    }

    public int reactorsFor(double watts) {
        for (int count = 1; count < mostReactors(); count *= 2) {
            if (usableWatts(count) >= watts - 1e-3) return count;
        }
        return mostReactors();
    }

    public int count(double watts) {
        return Math.max(1, (int) Math.ceil(watts / usableWatts(mostReactors()) - 1e-6));
    }

    public double fullFuelPerSecond(double watts) {
        if (watts <= 0) return 0;
        int modules = count(watts);
        return modules * reactorsFor(watts / modules) / secondsPerCell;
    }
}
