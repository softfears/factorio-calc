package com.factorioplanner.construction;

import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.item.Item;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.machine.Machine;
import com.factorioplanner.planet.Planet;
import com.factorioplanner.power.PowerSource;
import com.factorioplanner.recipe.Recipe;

import java.util.List;

/** Numbers of the game that the layouts of power plants need. */
record PlantData(GameDataset dataset, Planet planet, PowerSource source, Item fuel, Belt belt) {

    /** Part of a belt that can really be used, because inserters leave gaps. */
    private static final double BELT_SHARE = 0.95;

    /** Left column of the machine with this number, when machines three tiles wide stand in pairs with a free column after each. */
    static int offset(int index) {
        return index / 2 * 7 + index % 2 * 3;
    }

    /** Before 2.0 a pipe carries no more than one offshore pump gives. */
    boolean isLegacy() {
        return dataset.content().gameVersion().startsWith("1.");
    }

    Machine machine(String id) {
        return dataset.machine(id);
    }

    double beltCapacity() {
        return belt.itemsPerSecond() * BELT_SHARE;
    }

    double pumpPerSecond() {
        return dataset.recipe("pump:water").products().getFirst().amount();
    }

    double waterFor(String recipeId) {
        Recipe recipe = dataset.recipe(recipeId);
        return recipe.ingredients().stream().filter(i -> i.item().equals("water")).findFirst().orElseThrow().amount() / recipe.seconds();
    }

    /** Average power of a generator on this planet. */
    double generatorWatts(String machineId) {
        return dataset.recipe("generate:" + machineId).products().stream().filter(p -> p.item().equals(PowerSource.ELECTRICITY)).findFirst()
                .orElseThrow().amount() * PowerSource.WATTS_PER_UNIT;
    }

    InvalidRequestException weakFuel() {
        return new InvalidRequestException(fuel.name() + " daje za mało energii: podajniki i taśma nie nadążą. Wybierz lepsze paliwo albo szybszą taśmę.", List.of());
    }
}
