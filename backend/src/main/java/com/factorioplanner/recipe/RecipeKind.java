package com.factorioplanner.recipe;

/** Every way of turning inputs into outputs is modelled as a recipe, so the engine needs no special cases. */
public enum RecipeKind {
    CRAFTING, RECYCLING, MINING, PUMPING, BOILING, BURNING, GROWING, SPOILING, ROCKET_LAUNCH,
    GENERATING, SOLAR, LIGHTNING, HEATING, RESEARCH;

    public boolean isExtraction() {
        return this == MINING || this == PUMPING;
    }
}
