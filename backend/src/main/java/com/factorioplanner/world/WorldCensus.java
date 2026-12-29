package com.factorioplanner.world;

import java.util.List;
import java.util.Map;

/**
 * What the export mod saw in a world: every building, and how the machines worked while it watched them. Mirrors the
 * file written by {@code world-export/control.lua}.
 *
 * @param seconds       game time during which the factory was watched
 * @param playedSeconds age of the world at the moment of saving
 * @param samples       how many times the state of every machine was read
 * @param names         entities used in the drawing
 * @param drawing       surface, position in {@code names}, left, top, width, height and quarter turns of every building
 * @param blueprints    the factory of every surface as the game copies it; empty for worlds read by older versions
 * @param terrains      land around it; none on space platforms
 */
public record WorldCensus(
        int format, String gameVersion, Map<String, String> mods, double seconds, double playedSeconds, int samples,
        List<Surface> surfaces, List<SeenMachine> machines, Map<String, SeenRecipe> recipes, List<Network> networks,
        List<Fault> faults, Trains trains, Research research, List<NamedEntity> names, List<double[]> drawing,
        List<SeenBlueprint> blueprints, List<Terrain> terrains) {

    public WorldCensus {
        mods = orEmpty(mods);
        surfaces = orEmpty(surfaces);
        machines = orEmpty(machines);
        recipes = orEmpty(recipes);
        networks = orEmpty(networks);
        faults = orEmpty(faults);
        trains = trains == null ? new Trains(0, List.of()) : trains;
        research = research == null ? new Research(null, 0, null, null) : research;
        names = orEmpty(names);
        drawing = orEmpty(drawing);
        blueprints = orEmpty(blueprints);
        terrains = orEmpty(terrains);
    }

    private static <T> List<T> orEmpty(List<T> list) {
        return list == null ? List.of() : list;
    }

    private static <K, V> Map<K, V> orEmpty(Map<K, V> map) {
        return map == null ? Map.of() : map;
    }

    /**
     * @param planet   {@code null} for space platforms and surfaces made by scripts
     * @param made     units made while watching, by item
     * @param hourMade units per minute over the last hour before the save
     */
    public record Surface(String name, String planet, boolean platform, int ghosts, Map<String, Double> made, Map<String, Double> used,
                          Map<String, Double> hourMade, Map<String, Double> hourUsed) {

        public Surface {
            made = orEmpty(made);
            used = orEmpty(used);
            hourMade = orEmpty(hourMade);
            hourUsed = orEmpty(hourUsed);
        }
    }

    /**
     * @param x            left edge
     * @param y            top edge
     * @param recipe       what it makes; {@code mine:} and {@code research:} mark mining and laboratories
     * @param speed        with modules, beacons and research
     * @param status       samples by state of the game
     * @param missing      samples in which an ingredient was missing, by item
     * @param satisfaction share of the needed electricity while it ran on low power
     * @param oreLeft      ore below a drill that no other drill counts
     * @param yield        percent, for oil and similar
     * @param network      electric network; {@code null} when it uses none
     */
    public record SeenMachine(
            int surface, String name, String type, String quality, double x, double y, int width, int height, int turns, String recipe,
            double speed, double productivity, List<SeenModule> modules, int slots, List<SeenBeacon> beacons, Map<String, Integer> status,
            Map<String, Integer> missing, Double satisfaction, double finished, double oreLeft, double oreMined, boolean infinite, double yield, Long network) {

        public SeenMachine {
            modules = orEmpty(modules);
            beacons = orEmpty(beacons);
            status = orEmpty(status);
            missing = orEmpty(missing);
        }

        double centreX() {
            return x + width / 2.0;
        }

        double centreY() {
            return y + height / 2.0;
        }
    }

    public record SeenModule(String name, String quality, int count) {
    }

    public record SeenBeacon(String name, String quality, int count, List<SeenModule> modules) {

        public SeenBeacon {
            modules = orEmpty(modules);
        }
    }

    /** @param productivity bonus from research for this recipe */
    public record SeenRecipe(double seconds, List<Amount> ingredients, List<Amount> products, double productivity) {

        public SeenRecipe {
            ingredients = orEmpty(ingredients);
            products = orEmpty(products);
        }
    }

    public record Amount(String name, double amount) {
    }

    /**
     * One electric network.
     *
     * @param used     joules by consumer while watching
     * @param made     joules by source
     * @param capacity what could be generated, by building
     * @param charge   joules in accumulators, on average
     * @param consumers what the connected buildings use, by building; empty in files of older versions of the mod
     * @param busiest  watts used together at the busiest moment of the last hour before the save
     */
    public record Network(int surface, long id, double x, double y, int poles, Map<String, Double> used, Map<String, Double> made,
                          Map<String, Capacity> capacity, double charge, Map<String, Consumer> consumers, double busiest) {

        public Network {
            used = orEmpty(used);
            made = orEmpty(made);
            capacity = orEmpty(capacity);
            consumers = orEmpty(consumers);
        }
    }

    /**
     * @param watts of all of them together when they work without a break
     * @param hour  the highest use in the last hour before the save, for those that use power in bursts
     */
    public record Consumer(String type, int count, double watts, Double hour) {
    }

    public record Capacity(String type, int count, double watts, double joules) {
    }

    public record Fault(int surface, String name, String type, String status, int count, List<Place> places) {

        public Fault {
            places = orEmpty(places);
        }
    }

    public record Place(double x, double y) {
    }

    public record Trains(int count, List<Place> noPath) {

        public Trains {
            noPath = orEmpty(noPath);
        }
    }

    /** @param recipes recipes the player has unlocked */
    public record Research(String current, double progress, Map<String, Integer> levels, List<String> recipes) {

        public Research {
            levels = orEmpty(levels);
            recipes = orEmpty(recipes);
        }
    }

    public record NamedEntity(String name, String type) {
    }

    /**
     * @param x        what to add to positions in the text to get places on the map
     * @param vehicles names of cars and the like, which the text contains but which are no part of the factory
     */
    public record SeenBlueprint(int surface, double x, double y, String text, List<String> vehicles) {

        public SeenBlueprint {
            vehicles = orEmpty(vehicles);
        }
    }

    /**
     * What stands in the way of new buildings, in squares.
     *
     * @param x    left edge of the first square
     * @param cell side of a square in tiles
     * @param rows from north to south, one letter for a square: {@code .} free, {@code u} free but not explored,
     *             {@code n} not generated yet, {@code b} building, {@code w} water, {@code o} ore, {@code c} cliff, {@code e} enemies
     */
    public record Terrain(int surface, int x, int y, int cell, List<String> rows) {

        public Terrain {
            rows = orEmpty(rows);
        }
    }
}
