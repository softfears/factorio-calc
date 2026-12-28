package com.factorioplanner.gamedata;

import com.factorioplanner.defence.Defence;
import com.factorioplanner.item.Flooring;
import com.factorioplanner.item.Item;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.logistics.Inserter;
import com.factorioplanner.machine.Beacon;
import com.factorioplanner.machine.Machine;
import com.factorioplanner.machine.Module;
import com.factorioplanner.machine.Quality;
import com.factorioplanner.planet.Planet;
import com.factorioplanner.power.PowerSource;
import com.factorioplanner.recipe.Recipe;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/** One version of the game's data with lookups by id. Immutable and free of any framework. */
public final class GameDataset {

    private final DatasetContent content;
    private final Map<String, Item> items;
    private final Map<String, Recipe> recipes;
    private final Map<String, Machine> machines;
    private final Map<String, Module> modules;
    private final Map<String, Beacon> beacons;
    private final Map<String, Belt> belts;
    private final Map<String, Inserter> inserters;
    private final Map<String, Quality> qualities;
    private final Map<String, PowerSource> powerSources;
    private final Map<String, Planet> planets;
    private final LaboratoryWork laboratoryWork;

    public GameDataset(DatasetContent content) {
        this.content = content;
        this.items = index("items", content.items(), Item::id);
        this.recipes = index("recipes", content.recipes(), Recipe::id);
        this.machines = index("machines", content.machines(), Machine::id);
        this.modules = index("modules", content.modules(), Module::id);
        this.beacons = index("beacons", content.beacons(), Beacon::id);
        this.belts = index("belts", content.belts(), Belt::id);
        this.inserters = index("inserters", content.inserters(), Inserter::id);
        this.qualities = index("qualities", content.qualities(), Quality::id);
        this.powerSources = index("powerSources", content.powerSources(), PowerSource::id);
        this.planets = index("planets", content.planets(), Planet::id);
        this.laboratoryWork = new LaboratoryWork(content);
        new DatasetIntegrityCheck(this).run();
    }

    private static <T> Map<String, T> index(String section, List<T> values, Function<T, String> id) {
        Map<String, T> result = new LinkedHashMap<>();
        for (T value : values) {
            if (result.put(id.apply(value), value) != null) {
                throw new InvalidDatasetException("Powtórzony identyfikator w sekcji " + section + ": " + id.apply(value));
            }
        }
        return result;
    }

    public String id() {
        return content.id();
    }

    public DatasetContent content() {
        return content;
    }

    public Collection<Recipe> recipes() {
        return recipes.values();
    }

    public Collection<Machine> machines() {
        return machines.values();
    }

    public Optional<Item> findItem(String id) {
        return Optional.ofNullable(items.get(id)).or(() -> laboratoryWork.item(id));
    }

    public Optional<Recipe> findRecipe(String id) {
        return Optional.ofNullable(recipes.get(id)).or(() -> laboratoryWork.recipe(id));
    }

    public Optional<Machine> findMachine(String id) {
        return Optional.ofNullable(machines.get(id));
    }

    public Optional<Module> findModule(String id) {
        return Optional.ofNullable(modules.get(id));
    }

    public Optional<Beacon> findBeacon(String id) {
        return Optional.ofNullable(beacons.get(id));
    }

    public Optional<Belt> findBelt(String id) {
        return Optional.ofNullable(belts.get(id));
    }

    public Optional<Inserter> findInserter(String id) {
        return Optional.ofNullable(inserters.get(id));
    }

    public Optional<PowerSource> findPowerSource(String id) {
        return Optional.ofNullable(powerSources.get(id));
    }

    /** Empty for a missing id: such a plan is not tied to any planet. */
    public Optional<Defence> findDefence(String id) {
        return content.defences().stream().filter(d -> d.id().equals(id)).findFirst();
    }

    public Optional<Flooring> findFlooring(String id) {
        return content.floorings().stream().filter(f -> f.id().equals(id)).findFirst();
    }

    public Optional<Planet> findPlanet(String id) {
        return id == null ? Optional.empty() : Optional.ofNullable(planets.get(id));
    }

    /** Where the game starts, for plans that are not tied to any planet. */
    public Planet planetOrHome(String id) {
        return findPlanet(id).orElseGet(() -> planets.values().stream().findFirst().orElse(Planet.UNKNOWN));
    }

    /** A missing id means normal quality. */
    public Optional<Quality> findQuality(String id) {
        return id == null ? Optional.of(content.qualities().getFirst()) : Optional.ofNullable(qualities.get(id));
    }

    public Item item(String id) {
        return require(findItem(id), "przedmiot", id);
    }

    public Recipe recipe(String id) {
        return require(findRecipe(id), "receptura", id);
    }

    public Machine machine(String id) {
        return require(findMachine(id), "maszyna", id);
    }

    public Module module(String id) {
        return require(findModule(id), "moduł", id);
    }

    public Beacon beacon(String id) {
        return require(findBeacon(id), "beacon", id);
    }

    public Belt belt(String id) {
        return require(findBelt(id), "taśmociąg", id);
    }

    public Inserter inserter(String id) {
        return require(findInserter(id), "podajnik", id);
    }

    public Quality quality(String id) {
        return require(findQuality(id), "jakość", id);
    }

    public List<Recipe> recipesProducing(String itemId) {
        return laboratoryWork.recipe(itemId).map(List::of)
                .orElseGet(() -> content.recipes().stream().filter(r -> r.produces(itemId)).toList());
    }

    /** The recipe that makes an item when the player chooses nothing, or {@code null} when it comes from outside. */
    public String usualRecipe(String itemId) {
        return laboratoryWork.recipe(itemId).map(Recipe::id).orElseGet(() -> content.defaults().recipes().get(itemId));
    }

    public List<Recipe> recipesConsuming(String itemId) {
        return content.recipes().stream().filter(r -> r.consumes(itemId)).toList();
    }

    public List<Machine> machinesFor(Recipe recipe) {
        return content.machines().stream().filter(m -> m.canRun(recipe)).toList();
    }

    private static <T> T require(Optional<T> value, String kind, String id) {
        return value.orElseThrow(() -> new UnknownReferenceException(kind, id));
    }
}
