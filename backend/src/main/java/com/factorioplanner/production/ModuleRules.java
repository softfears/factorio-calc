package com.factorioplanner.production;

import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.machine.Beacon;
import com.factorioplanner.machine.Effect;
import com.factorioplanner.machine.Machine;
import com.factorioplanner.machine.Module;
import com.factorioplanner.recipe.Recipe;

import java.util.Set;

/** Where the game lets a module be inserted. */
final class ModuleRules {

    private final GameDataset dataset;

    ModuleRules(GameDataset dataset) {
        this.dataset = dataset;
    }

    boolean fitsMachine(ModuleSelection selection, Machine machine, Recipe recipe) {
        Module module = dataset.module(selection.moduleId());
        return beneficialEffectsWithin(module, machine.allowedEffects())
                && (recipe == null || beneficialEffectsWithin(module, recipe.allowedEffects()));
    }

    boolean fitsBeacon(ModuleSelection selection, Beacon beacon) {
        return beneficialEffectsWithin(dataset.module(selection.moduleId()), beacon.allowedEffects());
    }

    private static boolean beneficialEffectsWithin(Module module, Set<Effect> allowed) {
        return module.effects().entrySet().stream()
                .filter(e -> e.getKey() == Effect.CONSUMPTION ? e.getValue() < 0 : e.getValue() > 0)
                .allMatch(e -> allowed.contains(e.getKey()));
    }
}
