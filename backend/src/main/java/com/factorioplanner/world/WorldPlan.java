package com.factorioplanner.world;

import com.factorioplanner.blueprint.BlueprintContent.MachineGroup;
import com.factorioplanner.blueprint.BlueprintImporter;
import com.factorioplanner.blueprint.BlueprintImporter.PlacedBlueprint;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.logistics.Inserter;
import com.factorioplanner.machine.Machine;
import com.factorioplanner.planet.Planet;
import com.factorioplanner.production.BeaconSelection;
import com.factorioplanner.production.LogisticsSettings;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.production.ModuleSelection;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.recipe.Recipe;
import com.factorioplanner.world.WorldCensus.SeenMachine;
import com.factorioplanner.world.WorldCensus.SeenModule;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns a factory from the game into a plan with a drawing, so that it can be recalculated and extended. */
public final class WorldPlan {

    private static final Pattern LEVEL = Pattern.compile("(.+?)-\\d+");
    private static final Map<String, String> RESEARCH_NAMES = Map.of("lab-research-speed", "research-speed");

    private record Kind(String machineId, String recipeId) {
    }

    /** @param layout {@code null} when only the settings were asked for */
    public record PlannedWorld(ProductionPlan plan, FactoryLayout layout, List<String> warnings) {
    }

    private final BlueprintImporter importer;

    public WorldPlan(BlueprintImporter importer) {
        this.importer = importer;
    }

    /** Settings that match what the player has: research, the fastest unlocked belt and inserter, and the planet. */
    public PlannedWorld settings(GameDataset dataset, WorldCensus census, int surface) {
        return new PlannedWorld(plan(dataset, census, surface), null, List.of());
    }

    public PlannedWorld draw(GameDataset dataset, WorldCensus census, int surface) {
        ProductionPlan plan = plan(dataset, census, surface);
        Map<Kind, List<SeenMachine>> machines = new LinkedHashMap<>();
        for (SeenMachine machine : census.machines()) {
            if (machine.surface() == surface && machine.recipe() != null) {
                machines.computeIfAbsent(new Kind(machine.name(), machine.recipe()), k -> new ArrayList<>()).add(machine);
            }
        }
        List<MachineGroup> groups = new ArrayList<>();
        int unknown = 0;
        for (Map.Entry<Kind, List<SeenMachine>> entry : machines.entrySet()) {
            Optional<Machine> machine = dataset.findMachine(entry.getKey().machineId());
            Optional<Recipe> recipe = dataset.findRecipe(entry.getKey().recipeId());
            if (machine.isEmpty() || recipe.isEmpty() || !machine.get().canRun(recipe.get())) {
                unknown += entry.getValue().size();
                continue;
            }
            groups.add(new MachineGroup("world-" + (groups.size() + 1), machine.get().id(), recipe.get().id(), null, entry.getValue().size(),
                    usualSetup(dataset, entry.getValue())));
        }
        PlacedBlueprint placed = importer.place(dataset, plan, groups, plan.logistics().beltId(), Map.of());
        List<String> warnings = new ArrayList<>(placed.warnings());
        if (unknown > 0) {
            warnings.add("Pominięto maszyny, których receptur nie ma w danych gry: " + unknown + ".");
        }
        return new PlannedWorld(plan, placed.layout(), warnings);
    }

    private static ProductionPlan plan(GameDataset dataset, WorldCensus census, int surface) {
        return new ProductionPlan(dataset.id(), List.of(), null, null, null, assemblers(dataset, census), null, null, null, true, research(dataset, census), null,
                logistics(dataset, census), planet(dataset, census.surfaces().get(surface)), null, null, null, null, null, null, null, null, null, null);
    }

    /** Planet of the dataset; {@code null} in games with a single planet and for places that the dataset does not know. */
    static String planet(GameDataset dataset, WorldCensus.Surface place) {
        String ground = place.platform() ? "space-platform" : place.planet() == null ? place.name() : place.planet();
        return dataset.content().planets().size() < 2 ? null
                : dataset.content().planets().stream().filter(p -> ground.equals(p.surface())).map(Planet::id).findFirst().orElse(null);
    }

    /** The best assembling machine that the player can make, for everything that it can craft. */
    private static Map<String, String> assemblers(GameDataset dataset, WorldCensus census) {
        Map<String, String> choices = new HashMap<>();
        WorldBase.assembler(census).flatMap(dataset::findMachine)
                .ifPresent(machine -> machine.categories().forEach(category -> choices.put(category, machine.id())));
        return choices;
    }

    private static Map<String, Integer> research(GameDataset dataset, WorldCensus census) {
        Map<String, Integer> levels = new HashMap<>();
        dataset.content().productivityResearch().forEach(r -> level(census, r.id()).ifPresent(l -> levels.put(r.id(), l)));
        String laboratories = dataset.content().labResearch().id();
        // Without a level the plan would count with laboratories as fast as they can get.
        levels.put(laboratories, level(census, laboratories).orElse(0));
        return levels;
    }

    /** The game splits one research into technologies such as mining-productivity-1, -2 and -3. */
    private static OptionalInt level(WorldCensus census, String id) {
        String name = RESEARCH_NAMES.getOrDefault(id, id);
        return census.research().levels().entrySet().stream().filter(e -> {
            Matcher matcher = LEVEL.matcher(e.getKey());
            return e.getKey().equals(name) || matcher.matches() && matcher.group(1).equals(name);
        }).mapToInt(Map.Entry::getValue).filter(l -> l > 0).max();
    }

    private static LogisticsSettings logistics(GameDataset dataset, WorldCensus census) {
        List<String> unlocked = census.research().recipes();
        String belt = dataset.content().belts().stream().filter(b -> unlocked.contains(b.id())).max(Comparator.comparingDouble(Belt::itemsPerSecond))
                .map(Belt::id).orElse(null);
        String inserter = List.of("fast-inserter", "inserter").stream().filter(unlocked::contains)
                .flatMap(id -> dataset.findInserter(id).stream()).map(Inserter::id).findFirst().orElse(null);
        String best = List.of("bulk-inserter", "stack-inserter", "fast-inserter", "inserter").stream().filter(unlocked::contains)
                .flatMap(id -> dataset.findInserter(id).stream()).map(Inserter::id).findFirst().orElse(null);
        int highest = dataset.content().inserterCapacityLevels().stream().mapToInt(l -> l.level()).max().orElse(0);
        return new LogisticsSettings(belt, null, inserter, Math.min(highest, level(census, "inserter-capacity-bonus").orElse(0)), null, null, null, null, best);
    }

    /** Equipment of most machines of the group. */
    private static MachineSetup usualSetup(GameDataset dataset, List<SeenMachine> machines) {
        Map<MachineSetup, Integer> setups = new LinkedHashMap<>();
        machines.forEach(m -> setups.merge(setup(dataset, m), 1, Integer::sum));
        return setups.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();
    }

    static MachineSetup setup(GameDataset dataset, SeenMachine machine) {
        List<BeaconSelection> beacons = machine.beacons().stream().filter(b -> dataset.findBeacon(b.name()).isPresent())
                .map(b -> new BeaconSelection(b.name(), quality(dataset, b.quality()), Math.min(100, b.count()), null, modules(dataset, b.modules()))).toList();
        return new MachineSetup(machine.name(), quality(dataset, machine.quality()), modules(dataset, machine.modules()), beacons);
    }

    private static List<ModuleSelection> modules(GameDataset dataset, List<SeenModule> modules) {
        return modules.stream().filter(m -> dataset.findModule(m.name()).isPresent())
                .map(m -> new ModuleSelection(m.name(), quality(dataset, m.quality()), m.count())).toList();
    }

    private static String quality(GameDataset dataset, String id) {
        return dataset.findQuality(id).isPresent() ? id : null;
    }
}
