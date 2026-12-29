package com.factorioplanner.world;

import com.factorioplanner.world.WorldCensus.Amount;
import com.factorioplanner.world.WorldCensus.Capacity;
import com.factorioplanner.world.WorldCensus.Fault;
import com.factorioplanner.world.WorldCensus.NamedEntity;
import com.factorioplanner.world.WorldCensus.Network;
import com.factorioplanner.world.WorldCensus.Research;
import com.factorioplanner.world.WorldCensus.SeenBlueprint;
import com.factorioplanner.world.WorldCensus.SeenMachine;
import com.factorioplanner.world.WorldCensus.SeenModule;
import com.factorioplanner.world.WorldCensus.SeenRecipe;
import com.factorioplanner.world.WorldCensus.Surface;
import com.factorioplanner.world.WorldCensus.Terrain;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Small factories on Nauvis watched for ten minutes, 100 samples each. */
final class Worlds {

    static final int SAMPLES = 100;

    private final List<SeenMachine> machines = new ArrayList<>();
    private final Map<String, SeenRecipe> recipes = new LinkedHashMap<>();
    private final List<Fault> faults = new ArrayList<>();
    private final Map<String, Integer> levels = new HashMap<>();
    private List<String> unlocked = List.of();
    private final List<SeenBlueprint> blueprints = new ArrayList<>();
    private final List<Terrain> terrains = new ArrayList<>();
    private final List<NamedEntity> names = new ArrayList<>(List.of(new NamedEntity("transport-belt", "transport-belt")));
    private final List<double[]> drawing = new ArrayList<>(List.of(new double[]{0, 0, 1, 2, 1, 1, 0}));
    private Network network;

    /** Adds recipes with one unit of every ingredient and product. */
    Worlds recipe(String id, double seconds, List<String> ingredients, List<String> products) {
        recipes.put(id, new SeenRecipe(seconds, ingredients.stream().map(i -> new Amount(i, 1)).toList(),
                products.stream().map(p -> new Amount(p, 1)).toList(), 0));
        return this;
    }

    Worlds machines(int count, String name, String recipe, Map<String, Integer> status, Map<String, Integer> missing) {
        return machines(count, name, "assembling-machine", recipe, 1, status, missing, null, 0);
    }

    Worlds labs(int count, String recipe, Map<String, Integer> status, Map<String, Integer> missing) {
        return machines(count, "lab", "lab", recipe, 1, status, missing, null, 0);
    }

    /** Drills on one field. */
    Worlds drills(int count, String ore, double oreLeft, double mined) {
        return machines(count, "electric-mining-drill", "mining-drill", "mine:" + ore, 0.5, Map.of("working", SAMPLES), Map.of(), null, oreLeft, mined);
    }

    Worlds slowed(int count, String name, String recipe, double satisfaction) {
        return machines(count, name, "assembling-machine", recipe, 1, Map.of("low_power", SAMPLES), Map.of(), satisfaction, 0);
    }

    private Worlds machines(int count, String name, String type, String recipe, double speed, Map<String, Integer> status, Map<String, Integer> missing,
                            Double satisfaction, double oreLeft) {
        return machines(count, name, type, recipe, speed, status, missing, satisfaction, oreLeft, 0);
    }

    private Worlds machines(int count, String name, String type, String recipe, double speed, Map<String, Integer> status, Map<String, Integer> missing,
                            Double satisfaction, double oreLeft, double mined) {
        for (int i = 0; i < count; i++) {
            List<SeenModule> modules = List.of();
            machines.add(new SeenMachine(0, name, type, null, machines.size() * 3, 0, 3, 3, 0, recipe, speed, 0, modules, 2, List.of(), status, missing,
                    satisfaction, 0, oreLeft, mined, false, 100, 1L));
        }
        return this;
    }

    Worlds power(double usedWatts, String plant, double plantWatts, int count) {
        network = new Network(0, 1L, 0, 0, 1, Map.of("assembling-machine-1", usedWatts * 600), Map.of(plant, usedWatts * 600),
                Map.of(plant, new Capacity("generator", count, plantWatts * count, 0)), 0, Map.of(), 0);
        return this;
    }

    Worlds network(Network seen) {
        network = seen;
        return this;
    }

    Worlds fault(String name, String type, String status) {
        faults.add(new Fault(0, name, type, status, 1, List.of()));
        return this;
    }

    Worlds unlocked(String... ids) {
        unlocked = List.of(ids);
        return this;
    }

    Worlds level(String technology, int level) {
        levels.put(technology, level);
        return this;
    }

    /** Something in the drawing of the world, beside the belt that is always there. */
    Worlds building(String name, String type, double left, double top, double width, double height) {
        drawing.add(new double[]{0, names.size(), left, top, width, height, 0});
        names.add(new NamedEntity(name, type));
        return this;
    }

    Worlds blueprint(double x, double y, String text) {
        blueprints.add(new SeenBlueprint(0, x, y, text, List.of("car")));
        return this;
    }

    /** Squares of 8 tiles; the first one begins at the given place. */
    Worlds terrain(int x, int y, String... rows) {
        terrains.add(new Terrain(0, x, y, 8, List.of(rows)));
        return this;
    }

    WorldCensus build() {
        return new WorldCensus(CensusFile.FORMAT, "2.1.28", Map.of("base", "2.1.28"), 600, 36000, SAMPLES,
                List.of(new Surface("nauvis", "nauvis", false, 0, Map.of(), Map.of(), Map.of(), Map.of())), machines, recipes,
                network == null ? List.of() : List.of(network), faults, null, new Research(null, 0, levels, unlocked),
                names, drawing, blueprints, terrains);
    }
}
