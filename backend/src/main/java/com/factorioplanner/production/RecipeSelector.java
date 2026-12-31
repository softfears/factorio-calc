package com.factorioplanner.production;

import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.machine.Machine;
import com.factorioplanner.planet.Planet;
import com.factorioplanner.power.PowerSource;
import com.factorioplanner.recipe.Recipe;

import java.util.Map;
import java.util.Set;

/** Decides how a plan obtains an item: the power plant first, then the user's choice, the planet and the dataset. */
public final class RecipeSelector {

    private final GameDataset dataset;
    private final ProductionPlan plan;
    /** {@code null} when the plan is not tied to a planet. */
    private final Planet planet;
    private final Map<String, String> powerRecipes;

    public RecipeSelector(GameDataset dataset, ProductionPlan plan) {
        this.dataset = dataset;
        this.plan = plan;
        this.planet = dataset.findPlanet(plan.planetId()).orElse(null);
        this.powerRecipes = plan.power() == null ? Map.of()
                : dataset.findPowerSource(plan.power().sourceId()).map(PowerSource::recipes).orElse(Map.of());
    }

    /**
     * @param isGoal the plan asks for the item itself, so it is made here even out of deliveries only
     * @return recipe id, or {@code null} when the item comes from outside
     */
    public String recipeFor(String item, boolean isGoal) {
        if (powerRecipes.containsKey(item)) {
            return powerRecipes.get(item);
        }
        if (plan.importedItems().contains(item)) {
            return null;
        }
        if (item.equals("uranium-235") && usesKovarex()) {
            return "kovarex-enrichment-process";
        }
        String chosen = plan.recipeChoices().get(item);
        if (chosen != null) {
            return chosen;
        }
        String usual = dataset.usualRecipe(item);
        if (planet == null) {
            return usual;
        }
        if (planet.imports().contains(item) && !isGoal) {
            return null;
        }
        String local = planet.recipes().getOrDefault(item, usual);
        return local != null && worksHere(dataset.recipe(local)) ? local : null;
    }

    /** New nuclear plans enrich uranium automatically. Legacy plans can retain their explicit choice. */
    public boolean usesKovarex() {
        PowerSettings power = plan.power();
        return power != null && !Boolean.FALSE.equals(power.kovarexEnrichment())
                && power.sourceId().equals("nuclear")
                && !dataset.content().gameVersion().startsWith("1.")
                && dataset.findRecipe("kovarex-enrichment-process").filter(this::worksHere).isPresent()
                && plan.importedItems().stream().noneMatch(Set.of("uranium-235", "uranium-238", "uranium-fuel-cell")::contains);
    }

    public boolean worksHere(Recipe recipe) {
        return planet == null || planet.allows(recipe)
                && (recipe.machineless() || dataset.machinesFor(recipe).stream().anyMatch(this::worksHere));
    }

    public boolean worksHere(Machine machine) {
        return planet == null || planet.allows(machine);
    }

    /** Found on the planet without any recipe. */
    public boolean isCollected(String item) {
        return planet == null || planet.resources().contains(item);
    }
}
