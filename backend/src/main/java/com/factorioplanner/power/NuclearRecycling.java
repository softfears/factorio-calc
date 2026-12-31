package com.factorioplanner.power;

import com.factorioplanner.calculation.Process;
import com.factorioplanner.common.WholeUnits;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.ProductionTarget;
import com.factorioplanner.production.RecipeSelector;

/** Fuel reprocessing is a required sink for a nuclear plant, not just an optional cheap source of uranium. */
public final class NuclearRecycling {

    public static final String BURN = "burn:uranium-fuel-cell";
    public static final String REPROCESS = "nuclear-fuel-reprocessing";
    public static final String SPENT = "depleted-uranium-fuel-cell";
    public static final String RECOVERED = "uranium-238";
    public static final String FUEL = "uranium-fuel-cell";

    private NuclearRecycling() {
    }

    public static String spentItem(GameDataset dataset) {
        return dataset.content().gameVersion().startsWith("1.") ? "used-up-uranium-fuel-cell" : SPENT;
    }

    /** Respect a player who explicitly requests the spent cells as a product or brings them in from outside. */
    public static boolean enabled(GameDataset dataset, ProductionPlan plan) {
        return plan.power() != null && plan.power().sourceId().equals("nuclear")
                && plan.targets().stream().noneMatch(t -> t.itemId().equals(spentItem(dataset)))
                && !plan.importedItems().contains(spentItem(dataset))
                && dataset.findRecipe(REPROCESS).filter(new RecipeSelector(dataset, plan)::worksHere).isPresent();
    }

    /** Size the physical centrifuges to take the cells even when every built reactor burns continuously. */
    public static int minimumMachines(GameDataset dataset, ProductionPlan plan, Process process) {
        if (!process.id().equals(REPROCESS) || !enabled(dataset, plan) || process.performance() == null) return 0;
        double watts = plan.targets().stream().filter(t -> t.itemId().equals(PowerSource.ELECTRICITY))
                .mapToDouble(ProductionTarget::perSecond).sum() * PowerSource.WATTS_PER_UNIT;
        double spentPerMachine = process.inputs().getOrDefault(spentItem(dataset), 0.0) * process.performance().craftsPerSecond();
        if (watts <= 0 || spentPerMachine <= 0) return 0;
        return WholeUnits.toBuild(NuclearModules.of(dataset, plan.power().groupedReactors()).fullFuelPerSecond(watts) / spentPerMachine);
    }
}
