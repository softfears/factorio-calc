package com.factorioplanner.production;

import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.gamedata.UnknownReferenceException;
import com.factorioplanner.machine.Machine;
import com.factorioplanner.recipe.Recipe;

import java.util.List;

/** Decides which machine and equipment a recipe gets: step settings first, then machine type, then dataset. */
public final class SetupResolver {

    private final GameDataset dataset;
    private final ProductionPlan plan;
    private final ModuleRules rules;

    public SetupResolver(GameDataset dataset, ProductionPlan plan) {
        this.dataset = dataset;
        this.plan = plan;
        this.rules = new ModuleRules(dataset);
    }

    /** The result has a machine and non-null lists of modules and beacons. */
    public MachineSetup resolve(Recipe recipe) {
        return resolve(recipe, plan.recipeSetups().getOrDefault(recipe.id(), MachineSetup.EMPTY));
    }

    public MachineSetup resolve(Recipe recipe, MachineSetup own) {
        Machine machine = own.machineId() != null ? dataset.machine(own.machineId()) : chooseMachine(recipe);
        MachineSetup shared = plan.machineSetups().getOrDefault(machine.id(), MachineSetup.EMPTY);
        return new MachineSetup(
                machine.id(),
                own.qualityId() != null ? own.qualityId() : shared.qualityId(),
                own.modules() != null ? own.modules() : applicable(shared.modules(), machine, recipe),
                own.beacons() != null ? own.beacons() : machine.acceptsBeacons() && !recipe.allowedEffects().isEmpty()
                        ? orEmpty(shared.beacons()) : List.of());
    }

    /** Defaults of a machine type skip recipes that forbid the module, e.g. productivity in end products. */
    private List<ModuleSelection> applicable(List<ModuleSelection> modules, Machine machine, Recipe recipe) {
        return orEmpty(modules).stream().filter(m -> rules.fitsMachine(m, machine, recipe)).toList();
    }

    private Machine chooseMachine(Recipe recipe) {
        for (String category : recipe.categories()) {
            String chosen = plan.machineChoices().get(category);
            if (chosen != null && dataset.machine(chosen).canRun(recipe)) {
                return dataset.machine(chosen);
            }
        }
        for (String category : recipe.categories()) {
            String preferred = dataset.content().defaults().machines().get(category);
            if (preferred != null && dataset.machine(preferred).canRun(recipe)) {
                return dataset.machine(preferred);
            }
        }
        return dataset.machinesFor(recipe).stream().findFirst()
                .orElseThrow(() -> new UnknownReferenceException("maszyna dla receptury", recipe.id()));
    }

    private static <T> List<T> orEmpty(List<T> list) {
        return list == null ? List.of() : list;
    }
}
