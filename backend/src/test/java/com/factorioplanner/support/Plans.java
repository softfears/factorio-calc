package com.factorioplanner.support;

import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.DefenceSettings;
import com.factorioplanner.production.LaboratoryPlace;
import com.factorioplanner.production.LaboratoryScheme;
import com.factorioplanner.production.LogisticsSettings;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.production.PowerSettings;
import com.factorioplanner.production.ModuleGoal;
import com.factorioplanner.production.ModuleStrategy;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.ProductionTarget;
import com.factorioplanner.production.RateUnit;
import com.factorioplanner.production.RobotNetwork;
import com.factorioplanner.production.Smelting;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Readable construction of plans in tests. */
public final class Plans {

    private final String datasetId;
    private final List<ProductionTarget> targets = new ArrayList<>();
    private final Map<String, String> recipes = new HashMap<>();
    private final Set<String> imports = new HashSet<>();
    private final Map<String, String> machines = new HashMap<>();
    private final Map<String, MachineSetup> machineSetups = new HashMap<>();
    private final Map<String, MachineSetup> recipeSetups = new HashMap<>();
    private final Map<String, Integer> research = new HashMap<>();
    private List<String> conversion;
    private Double yield;
    private Boolean includeFuel;
    private LogisticsSettings logistics;
    private String planetId;
    private PowerSettings power;
    private Smelting smelting;
    private String flooringId;
    private DefenceSettings defence;
    private LaboratoryPlace laboratoryPlace;
    private LaboratoryScheme laboratoryScheme;
    private RobotNetwork robots;
    private ModuleStrategy modules;
    private LaboratoryPlace.Side partsLineSide;

    private Plans(String datasetId) {
        this.datasetId = datasetId;
    }

    public static Plans plan(GameDataset dataset) {
        return new Plans(dataset.id());
    }

    public Plans perMinute(String item, double amount) {
        targets.add(new ProductionTarget(item, amount, RateUnit.PER_MINUTE));
        return this;
    }

    /** The product ends in a chest that takes this many. */
    public Plans stocked(String item, double perMinute, int stock) {
        targets.add(new ProductionTarget(item, perMinute, RateUnit.PER_MINUTE, stock));
        return this;
    }

    /** The product ends in a chest, and its machines never wait for ingredients. */
    public Plans nonstop(String item, int stock) {
        return nonstop(item, 1, stock);
    }

    public Plans nonstop(String item, double perMinute, int stock) {
        targets.add(new ProductionTarget(item, perMinute, RateUnit.PER_MINUTE, stock, true));
        return this;
    }

    public Plans perSecond(String item, double amount) {
        targets.add(new ProductionTarget(item, amount, RateUnit.PER_SECOND));
        return this;
    }

    public Plans recipe(String item, String recipe) {
        recipes.put(item, recipe);
        return this;
    }

    public Plans imported(String... items) {
        imports.addAll(List.of(items));
        return this;
    }

    public Plans machine(String category, String machine) {
        machines.put(category, machine);
        return this;
    }

    public Plans machineSetup(String machine, MachineSetup setup) {
        machineSetups.put(machine, setup);
        return this;
    }

    public Plans recipeSetup(String recipe, MachineSetup setup) {
        recipeSetups.put(recipe, setup);
        return this;
    }

    public Plans research(String id, int level) {
        research.put(id, level);
        return this;
    }

    public Plans conversion(String... ids) {
        conversion = List.of(ids);
        return this;
    }

    public Plans yield(double percent) {
        yield = percent;
        return this;
    }

    public Plans withoutFuel() {
        includeFuel = false;
        return this;
    }

    public Plans logistics(LogisticsSettings settings) {
        logistics = settings;
        return this;
    }

    public Plans on(String planet) {
        planetId = planet;
        return this;
    }

    public Plans poweredBy(PowerSettings settings) {
        power = settings;
        return this;
    }

    public Plans separateSmelting() {
        smelting = Smelting.SEPARATE;
        return this;
    }

    public Plans smelting(Smelting choice) {
        smelting = choice;
        return this;
    }

    public Plans withFlooring(String itemId) {
        flooringId = itemId;
        return this;
    }

    public Plans laboratories(LaboratoryPlace place) {
        laboratoryPlace = place;
        return this;
    }

    public Plans robots(RobotNetwork network) {
        robots = network;
        return this;
    }

    public Plans laboratories(LaboratoryScheme scheme) {
        laboratoryScheme = scheme;
        return this;
    }

    public Plans defendedBy(DefenceSettings settings) {
        defence = settings;
        return this;
    }

    public Plans modules(ModuleGoal goal, int tier) {
        modules = new ModuleStrategy(goal, tier);
        return this;
    }

    public Plans lineAt(LaboratoryPlace.Side side) {
        partsLineSide = side;
        return this;
    }

    public ProductionPlan build() {
        return new ProductionPlan(datasetId, targets, recipes, imports, conversion, machines, machineSetups, recipeSetups,
                null, includeFuel, research, yield, logistics, planetId, power, smelting, flooringId, laboratoryPlace, laboratoryScheme, defence, robots, modules, partsLineSide, null);
    }
}
