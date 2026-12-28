package com.factorioplanner.planet;

import com.factorioplanner.item.IconPosition;
import com.factorioplanner.machine.Machine;
import com.factorioplanner.recipe.Recipe;

import java.util.List;
import java.util.Map;

/**
 * A place where a factory can stand, together with what is worth doing there.
 *
 * @param surface      where recipes and machines have to work; a space platform for places without ground
 * @param solarPercent strength of sunlight, 100 on Nauvis
 * @param daySeconds   length of a day; zero means that the sun never sets
 * @param resources    items collected there without a recipe, such as asteroid chunks
 * @param recipes      recipe by item id where it differs from the dataset's defaults
 * @param imports      items that could be made there only out of deliveries, so they are delivered themselves
 * @param fuels        fuel by fuel category where it differs from the dataset's defaults
 * @param powerSources ids of power sources that work there, the most sensible one first
 * @param enemies      {@code null} where nothing attacks
 */
public record Planet(
        String id,
        String name,
        String description,
        String surface,
        IconPosition icon,
        double solarPercent,
        double daySeconds,
        List<String> resources,
        Map<String, String> recipes,
        List<String> imports,
        Map<String, String> fuels,
        List<String> powerSources,
        Enemies enemies) {

    /** Stands in for the first planet in datasets that describe none. */
    public static final Planet UNKNOWN = new Planet("", "", "", "", null, 100, 420, null, null, null, null, null, null);

    public Planet {
        resources = resources == null ? List.of() : List.copyOf(resources);
        recipes = recipes == null ? Map.of() : Map.copyOf(recipes);
        imports = imports == null ? List.of() : List.copyOf(imports);
        fuels = fuels == null ? Map.of() : Map.copyOf(fuels);
        powerSources = powerSources == null ? List.of() : List.copyOf(powerSources);
    }

    public boolean allows(Recipe recipe) {
        return recipe.surfaces().isEmpty() || recipe.surfaces().contains(surface);
    }

    public boolean allows(Machine machine) {
        return machine.surfaces().isEmpty() || machine.surfaces().contains(surface);
    }
}
