package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintContent.DrawnEntity;
import com.factorioplanner.blueprint.BlueprintContent.EntityCount;
import com.factorioplanner.blueprint.BlueprintContent.MachineGroup;
import com.factorioplanner.common.Violation;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.machine.Machine;
import com.factorioplanner.production.BeaconSelection;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.production.ModuleSelection;
import com.factorioplanner.production.PlanValidator;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.recipe.Recipe;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Matches one blueprint with a dataset. */
final class BlueprintReader {

    private static final int MAXIMUM_DRAWN = 120_000;

    private record GroupKey(String machineId, String recipeId, String suggestedRecipeId, String qualityId, List<ModuleSelection> modules,
                            List<BeaconSelection> beacons) {
    }

    private final GameDataset dataset;
    private final EquipmentReader equipment;
    private final Set<String> warnings = new LinkedHashSet<>();
    private final Map<GroupKey, Integer> groups = new LinkedHashMap<>();
    private final Map<GroupKey, String> groupIds = new LinkedHashMap<>();
    private final Map<String, Integer> others = new LinkedHashMap<>();
    private final List<DrawnEntity> drawing = new ArrayList<>();

    BlueprintReader(GameDataset dataset) {
        this.dataset = dataset;
        this.equipment = new EquipmentReader(dataset);
    }

    BlueprintContent read(int index, Blueprint blueprint, boolean withDrawing) {
        List<Blueprint.Entity> entities = blueprint.entities();
        BeaconCoverage beacons = new BeaconCoverage(dataset, equipment, entities);
        double left = Double.MAX_VALUE;
        double top = Double.MAX_VALUE;
        double right = -Double.MAX_VALUE;
        double bottom = -Double.MAX_VALUE;
        Map<Integer, Recipe> suggestions = new FurnaceRecipes(dataset, entities).find();
        for (int i = 0; i < entities.size(); i++) {
            Blueprint.Entity entity = entities.get(i);
            Recipe suggested = suggestions.get(i);
            String groupId = dataset.findMachine(entity.name()).map(machine -> group(entity, machine, suggested, beacons)).orElse(null);
            if (groupId == null) {
                others.merge(entity.name(), 1, Integer::sum);
            }
            List<Integer> size = EntityFootprints.of(entity, dataset);
            DrawnEntity drawn = new DrawnEntity(entity.name(), entity.x() - size.get(0) / 2.0, entity.y() - size.get(1) / 2.0,
                    size.get(0), size.get(1), entity.quarterTurns(), groupId, entity.track());
            drawing.add(drawn);
            left = Math.min(left, drawn.x());
            top = Math.min(top, drawn.y());
            right = Math.max(right, drawn.x() + drawn.width());
            bottom = Math.max(bottom, drawn.y() + drawn.height());
        }
        List<MachineGroup> machines = groups.entrySet().stream().map(e -> machineGroup(e.getKey(), e.getValue())).toList();
        warnings.addAll(equipment.warnings());
        boolean draw = withDrawing && drawing.size() <= MAXIMUM_DRAWN;
        double x = left;
        double y = top;
        return new BlueprintContent(index, blueprint.label(), blueprint.book(),
                entities.isEmpty() ? 0 : (int) Math.ceil(right - left), entities.isEmpty() ? 0 : (int) Math.ceil(bottom - top),
                machines, fastestBelt(),
                others.entrySet().stream().map(e -> new EntityCount(e.getKey(), e.getValue()))
                        .sorted(Comparator.comparingInt(EntityCount::count).reversed()).toList(),
                draw ? drawing.stream().map(d -> new DrawnEntity(d.name(), d.x() - x, d.y() - y, d.width(), d.height(),
                        d.turns(), d.groupId(), d.track())).toList() : List.of(),
                List.copyOf(warnings));
    }

    private String group(Blueprint.Entity entity, Machine machine, Recipe suggested, BeaconCoverage beacons) {
        String recipeId = recipe(entity, machine);
        GroupKey key = new GroupKey(machine.id(), recipeId, recipeId != null || suggested == null ? null : suggested.id(), equipment.quality(entity.qualityId()),
                equipment.modules(entity), beacons.reaching(entity));
        groups.merge(key, 1, Integer::sum);
        return groupIds.computeIfAbsent(key, k -> "group-" + (groupIds.size() + 1));
    }

    /** A machine with only one possible recipe needs no choice, even when the blueprint does not name it. */
    private String recipe(Blueprint.Entity entity, Machine machine) {
        if (entity.recipeId() != null) {
            Optional<Recipe> recipe = dataset.findRecipe(entity.recipeId()).filter(machine::canRun);
            if (recipe.isEmpty()) {
                warnings.add("Tej wersji gry brakuje receptury „" + entity.recipeId() + "” dla maszyny " + machine.name() + ".");
            }
            return recipe.map(Recipe::id).orElse(null);
        }
        List<Recipe> possible = dataset.recipes().stream().filter(machine::canRun).limit(2).toList();
        return possible.size() == 1 ? possible.getFirst().id() : null;
    }

    private MachineGroup machineGroup(GroupKey key, int count) {
        MachineSetup setup = new MachineSetup(key.machineId(), key.qualityId(), key.modules(), key.beacons());
        if (key.recipeId() != null) {
            setup = allowedSetup(dataset, dataset.recipe(key.recipeId()), setup, warnings);
        }
        return new MachineGroup(groupIds.get(key), key.machineId(), key.recipeId(), key.suggestedRecipeId(), count, setup);
    }

    /** Drops modules and beacons that this game version would not accept, and says so. */
    static MachineSetup allowedSetup(GameDataset dataset, Recipe recipe, MachineSetup setup, Set<String> warnings) {
        ProductionPlan plain = new ProductionPlan(dataset.id(), null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
        List<Violation> problems = new ArrayList<>();
        new PlanValidator(dataset).validateSetup("", recipe, setup, plain, problems);
        if (problems.isEmpty()) {
            return setup;
        }
        warnings.add("Pominięto moduły i beacony przy „" + recipe.name() + "”: " + problems.getFirst().message() + ".");
        return new MachineSetup(setup.machineId(), setup.qualityId(), List.of(), List.of());
    }

    private String fastestBelt() {
        return others.keySet().stream()
                .map(name -> name.replace("underground-belt", "transport-belt").replace("splitter", "transport-belt"))
                .distinct().flatMap(id -> dataset.findBelt(id).stream())
                .max(Comparator.comparingDouble(Belt::itemsPerSecond)).map(Belt::id).orElse(null);
    }
}
