package com.factorioplanner.production;

import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.gamedata.UnknownReferenceException;
import com.factorioplanner.machine.Beacon;
import com.factorioplanner.machine.Machine;
import com.factorioplanner.recipe.Recipe;
import com.factorioplanner.recipe.RecipeKind;

import java.util.List;

/** Decides which machine and equipment a recipe gets: step settings first, then machine type, then dataset. */
public final class SetupResolver {

    private final GameDataset dataset;
    private final ProductionPlan plan;
    private final ModuleRules rules;
    private final RecipeSelector recipes;

    public SetupResolver(GameDataset dataset, ProductionPlan plan) {
        this.dataset = dataset;
        this.plan = plan;
        this.rules = new ModuleRules(dataset);
        this.recipes = new RecipeSelector(dataset, plan);
    }

    /** The result has a machine and non-null lists of modules and beacons. */
    public MachineSetup resolve(Recipe recipe) {
        return resolve(recipe, plan.recipeSetups().getOrDefault(recipe.id(), MachineSetup.EMPTY));
    }

    public MachineSetup resolve(Recipe recipe, MachineSetup own) {
        Machine machine = own.machineId() != null ? dataset.machine(own.machineId()) : chooseMachine(recipe, orEmpty(own.modules()));
        MachineSetup shared = plan.machineSetups().getOrDefault(machine.id(), MachineSetup.EMPTY);
        List<BeaconSelection> beacons = own.beacons() != null ? own.beacons() : machine.acceptsBeacons() && !recipe.allowedEffects().isEmpty()
                ? orEmpty(shared.beacons()) : List.of();
        return new MachineSetup(
                machine.id(),
                own.qualityId() != null ? own.qualityId() : shared.qualityId(),
                own.modules() != null ? own.modules() : applicable(shared.modules(), machine, recipe),
                recipe.kind() == RecipeKind.RESEARCH && machine.acceptsBeacons() && plan.laboratoryScheme().hasBeacons() ? arranged(beacons, machine) : beacons);
    }

    /** Whether the player has decided about the modules of this step, also when the decision is to have none. */
    public boolean hasChosenModules(Recipe recipe) {
        MachineSetup own = plan.recipeSetups().getOrDefault(recipe.id(), MachineSetup.EMPTY);
        return own.modules() != null
                || plan.machineSetups().getOrDefault(resolve(recipe).machineId(), MachineSetup.EMPTY).modules() != null;
    }

    /** Whether the machine that makes the recipe and the recipe itself allow the module. */
    public boolean accepts(Recipe recipe, String moduleId) {
        return rules.fitsMachine(new ModuleSelection(moduleId, null, 1), dataset.machine(resolve(recipe).machineId()), recipe);
    }

    /** The arrangement of the laboratories decides how many beacons reach them, the player only what is inside. */
    private List<BeaconSelection> arranged(List<BeaconSelection> chosen, Machine laboratory) {
        List<Beacon> kinds = dataset.content().beacons();
        if (kinds.isEmpty()) {
            return List.of();
        }
        BeaconSelection wanted = chosen.isEmpty() ? new BeaconSelection(kinds.getFirst().id(), null, 1, null, null) : chosen.getFirst();
        BeaconPattern pattern = BeaconPattern.of(plan.laboratoryScheme(), laboratory, dataset.beacon(wanted.beaconId()), dataset);
        return List.of(new BeaconSelection(wanted.beaconId(), wanted.qualityId(), pattern.count(), pattern.sharedBy(), wanted.modules()));
    }

    /** Defaults of a machine type skip recipes that forbid the module, e.g. productivity in end products. */
    private List<ModuleSelection> applicable(List<ModuleSelection> modules, Machine machine, Recipe recipe) {
        return orEmpty(modules).stream().filter(m -> rules.fitsMachine(m, machine, recipe)).toList();
    }

    private Machine chooseMachine(Recipe recipe, List<ModuleSelection> modules) {
        // The first category is the one that suits the recipe best, so a choice for a later one must not replace its default.
        for (String category : recipe.categories()) {
            String chosen = plan.machineChoices().get(category);
            if (chosen != null && fits(chosen, recipe)) {
                return dataset.machine(chosen);
            }
            String usual = dataset.content().defaults().machines().get(category);
            if (usual != null && fits(usual, recipe) && (isMadeHere(usual) || !hasLocalMachine(recipe, modules))) {
                return dataset.machine(usual);
            }
        }
        // A recipe chosen for the wrong planet still gets a machine, and the result says that it does not work there.
        return dataset.machinesFor(recipe).stream().filter(recipes::worksHere).findFirst()
                .or(() -> dataset.machinesFor(recipe).stream().findFirst())
                .orElseThrow(() -> new UnknownReferenceException("maszyna dla receptury", recipe.id()));
    }

    /**
     * Whether a machine that the player can build without visiting another planet runs the recipe by default. Modules of an
     * element drawn for a machine with more slots have to fit as well, or else older drawings would stop working.
     */
    private boolean hasLocalMachine(Recipe recipe, List<ModuleSelection> modules) {
        int count = modules.stream().mapToInt(ModuleSelection::count).sum();
        return recipe.categories().stream().map(c -> dataset.content().defaults().machines().get(c))
                .anyMatch(m -> m != null && fits(m, recipe) && isMadeHere(m) && dataset.machine(m).moduleSlots() >= count);
    }

    private boolean isMadeHere(String machineId) {
        String recipe = dataset.usualRecipe(machineId);
        return recipe == null || recipes.worksHere(dataset.recipe(recipe));
    }

    private boolean fits(String machineId, Recipe recipe) {
        Machine machine = dataset.machine(machineId);
        return machine.canRun(recipe) && recipes.worksHere(machine);
    }

    private static <T> List<T> orEmpty(List<T> list) {
        return list == null ? List.of() : list;
    }
}
