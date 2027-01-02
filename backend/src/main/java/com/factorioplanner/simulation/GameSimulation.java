package com.factorioplanner.simulation;

import com.factorioplanner.calculation.ProcessFactory;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Inserter;
import com.factorioplanner.machine.Beacon;
import com.factorioplanner.production.BeaconSelection;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.recipe.RecipeKind;
import com.factorioplanner.simulation.ConnectionFault.Kind;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.factorioplanner.simulation.BrokenBlueprintException.require;

/**
 * Runs the JSON of a blueprint by the rules of the game: belts with two lanes, side-loading, splitters, underground
 * belts, inserters, pipes and poles. It knows nothing about the code that made the blueprint.
 *
 * <p>Simplified: inserters pick up without chasing items, fluids spread at once, underground belts take no time, and what one
 * station of an item loads is at once at all others that unload it.
 *
 * <p>This class reads the blueprint and moves everything step by step. What belts, pipes, machines, inserters and chests
 * do in a step is up to them.
 */
public final class GameSimulation {

    static final double TICKS_PER_STEP = 2;
    static final double STEPS_PER_SECOND = 60 / TICKS_PER_STEP;
    /** An inserter at a station stands so close to the corner of a track. */
    private static final int BESIDE_A_TRACK = 3;

    /** @param side 0 for the left one, seen in the direction of the belt */
    public record LadenSide(int x, int y, int side, String item) {
    }

    private final GameDataset dataset;
    private final ProductionPlan plan;
    private final BlueprintGrid grid;
    private final TrainStations trains;
    private final Storage storage;
    private final BeltNetwork belts;
    private final Plumbing plumbing;
    private final Ammunition ammunition;
    private final List<Works> works = new ArrayList<>();
    private final Map<Building, Works> worksOf = new HashMap<>();
    private final List<Arm> arms = new ArrayList<>();
    private final Surroundings outside = new Surroundings();

    /** @throws BrokenBlueprintException when the game would not build or run it this way */
    public GameSimulation(GameDataset dataset, ProductionPlan plan, JsonNode blueprint) {
        this.dataset = dataset;
        this.plan = plan;
        boolean isBefore2 = dataset.content().gameVersion().startsWith("1");
        int directionsPerTurn = isBefore2 ? 2 : 4;
        trains = new TrainStations(blueprint, directionsPerTurn);
        grid = new BlueprintGrid(dataset, blueprint, directionsPerTurn);
        storage = new Storage(dataset, grid, trains);
        belts = new BeltNetwork(grid, dataset.content().belts());
        ammunition = new Ammunition(dataset);
        ProcessFactory processes = new ProcessFactory(dataset, plan);
        grid.buildings().forEach(b -> readMachine(b, processes));
        grid.buildings().forEach(b -> dataset.findInserter(b.name()).ifPresent(i -> readInserter(b, i)));
        plumbing = new Plumbing(dataset, grid, trains, !isBefore2);
        works.stream().filter(w -> w.process() != null).forEach(plumbing::attach);
        checkBeacons();
        new PowerCheck(dataset, grid).run(blueprint);
        ammunition.check(grid.buildings(), plumbing);
    }

    // --- reading ---------------------------------------------------------------------------------

    private void readMachine(Building building, ProcessFactory processes) {
        dataset.findMachine(building.name()).ifPresent(machine -> {
            MachineSetup setup = new MachineSetup(machine.id(), building.quality(), EntityJson.modules(building.json()),
                    plan.laboratoryScheme().hasBeacons() ? null : List.of());
            Works made = new Works(building, machine, setup, dataset, processes);
            if (building.json().hasNonNull("recipe")) {
                made.setRecipe(dataset.recipe(building.json().path("recipe").asText()));
            }
            // The player chooses the technology: the one that the plan researches.
            plan.targets().stream().map(t -> dataset.findRecipe(t.itemId())).flatMap(Optional::stream)
                    .filter(r -> r.kind() == RecipeKind.RESEARCH && machine.canRun(r)).findFirst().ifPresent(made::setRecipe);
            if (machine.id().equals("recycler")) made.ejection = belts.at(made.discharge());
            works.add(made);
            worksOf.put(building, made);
        });
    }

    private void readInserter(Building building, Inserter inserter) {
        Tile at = building.corner();
        Tile pickup = at;
        Tile drop = at;
        int dropDirection = Tile.opposite(building.direction());
        for (int i = 0; i < inserter.reach(); i++) {
            pickup = pickup.next(building.direction());
            drop = drop.next(dropDirection);
        }
        Building source = grid.at(pickup);
        Building target = grid.at(drop);
        Chest fromStation = storage.atStation(source);
        Chest toStation = storage.atStation(target);
        if (fromStation != null && target == null || toStation != null && source == null) {
            require(grid.hasTrackNear(at, BESIDE_A_TRACK), "inserter at " + at + " is not beside a track");
            return;
        }
        if (fromStation == null && toStation == null && ammunition.brings(source, target, belts.at(pickup), belts.at(drop), worksOf.get(target))) {
            return;
        }
        Chest supply = fromStation;
        if (source != null && source.name().equals("passive-provider-chest") && belts.at(drop) != null
                && !building.json().has("control_behavior") && !building.json().has("filters")) {
            supply = storage.at(source);
            supply.enableReturn();
        }
        Arm.End from = new Arm.End(belts.at(pickup), worksOf.get(source), supply);
        Arm.End to = new Arm.End(belts.at(drop), worksOf.get(target), storage.at(target));
        // Ordinary chests can be internal, item-specific buffers (e.g. Kovarex catalysts).
        // Arbitrary inventories and circuit-controlled feedback still need a real game check.
        boolean unsupportedSource = !from.isValid() && isChest(source);
        boolean unsupportedTarget = !to.isValid() && isChest(target);
        require((from.isValid() || unsupportedSource) && (to.isValid() || unsupportedTarget),
                "inserter at " + at + " has nothing to work with");
        if (unsupportedSource || unsupportedTarget) {
            throw new UnverifiedBlueprintException("Wewnętrzny bufor skrzyni przy podajniku " + at
                    + " wymaga symulacji w prawdziwej grze.");
        }
        int dropLane = BeltTile.LEFT;
        if (to.belt() != null) {
            require((to.belt().direction + dropDirection) % 2 == 1, "inserter drops along the belt at " + drop);
            dropLane = dropDirection == (to.belt().direction + 1) % 4 ? BeltTile.RIGHT : BeltTile.LEFT;
        }
        Set<String> filter = new HashSet<>();
        building.json().path("filters").forEach(f -> filter.add(f.path("name").asText()));
        require(!inserter.id().contains("filter") || !filter.isEmpty(), "filter inserter without a filter does nothing");
        var level = dataset.content().inserterCapacityLevels().get(plan.logistics().inserterCapacityLevel());
        int hand = (inserter.bulk() ? level.bulkHand() : level.hand()) + inserter.stackSizeBonus();
        arms.add(new Arm(from, to, dropLane, filter, hand, inserter.cycleTicks() / 2.0 / TICKS_PER_STEP));
    }

    private static boolean isChest(Building building) {
        return building != null && (building.name().endsWith("-chest") || building.name().startsWith("logistic-chest-"));
    }

    /** The plan counts on beacons around the laboratories, so exactly these have to stand there. */
    private void checkBeacons() {
        if (!plan.laboratoryScheme().hasBeacons()) {
            return;
        }
        for (Works laboratory : works.stream().filter(Works::isLaboratory).toList()) {
            Building own = laboratory.building;
            List<Building> near = grid.buildings().stream().filter(b -> dataset.findBeacon(b.name()).filter(kind -> reaches(b, kind, own)).isPresent()).toList();
            for (BeaconSelection planned : laboratory.process().performance().setup().beacons()) {
                require(near.size() == planned.count(), near.size() + " beacons instead of " + planned.count() + " at " + own.left() + "," + own.top());
                near.forEach(b -> require(EntityJson.modules(b.json()).equals(planned.modules()),
                        "beacon with " + EntityJson.modules(b.json()) + " instead of " + planned.modules()));
            }
        }
    }

    private static boolean reaches(Building beacon, Beacon kind, Building other) {
        double reach = kind.supplyDistance();
        return other.isWithin(beacon.left() - reach, beacon.top() - reach, beacon.left() + beacon.width() + reach, beacon.top() + beacon.height() + reach);
    }

    // --- edges of the blueprint ------------------------------------------------------------------

    /** Leftmost column that a building takes. */
    public int left() {
        return grid.left();
    }

    public int top() {
        return grid.top();
    }

    /** Brings the item to the belt or pipe at this tile without a limit. */
    public void supply(String item, int x, int y) {
        Tile at = new Tile(x, y);
        if (dataset.item(item).isFluid()) {
            PipeNetwork network = plumbing.at(at);
            require(network.fluid.equals(item), "pipe for " + item + " carries " + network.fluid);
            network.isEndless = true;
        } else {
            belts.at(at).endlessItem = item;
        }
    }

    /** Only for {@link #brokenConnections()} and {@link #ladenBelts()}: brings the item on the left side of the belt alone. */
    public void supplyLeftSide(String item, int x, int y) {
        supply(item, x, y);
        belts.at(new Tile(x, y)).isHalfSupplied = true;
    }

    /** Takes away everything that arrives at this tile. */
    public void collect(String item, int x, int y) {
        Tile at = new Tile(x, y);
        if (dataset.item(item).isFluid()) {
            plumbing.at(at).isDrain = true;
        } else {
            belts.at(at).isDrain = true;
        }
    }

    /** From now on users outside take no more of the item than this, and the rest waits on the belts. */
    public void limitUse(String item, double perSecond) {
        outside.limitUse(item, perSecond);
    }

    /** Puts items into every machine that uses them, as a player does to start a closed loop. */
    public void start(String item, int amount) {
        works.forEach(w -> w.stockUp(item, amount));
    }

    /** As if the player took everything out of the chests again and again. */
    public void emptyChests() {
        storage.makeEndless();
    }

    // --- running ---------------------------------------------------------------------------------

    /** @return units per second that left the blueprint during this measurement, excluding its warm-up */
    public Map<String, Double> run(int warmUpSeconds, int seconds) {
        if (warmUpSeconds < 0 || seconds <= 0) {
            throw new IllegalArgumentException("Warm-up must be non-negative and measurement time must be positive");
        }
        checkDeadEnds();
        outside.stopCounting();
        for (int i = 0; i < warmUpSeconds * STEPS_PER_SECOND; i++) {
            step();
        }
        outside.startCounting();
        for (int i = 0; i < seconds * STEPS_PER_SECOND; i++) {
            step();
        }
        return outside.deliveredPerSecond(seconds);
    }

    private void step() {
        outside.step();
        belts.step(outside);
        works.forEach(w -> w.step(outside));
        arms.forEach(Arm::step);
        storage.step();
        plumbing.step(outside);
    }

    /** A belt with ammunition is full most of the time, so its last turret may stand before its end. */
    private void checkDeadEnds() {
        Set<BeltTile> emptied = ammunition.emptied();
        arms.stream().map(a -> a.from.belt()).filter(Objects::nonNull).forEach(emptied::add);
        belts.checkDeadEnds(emptied);
    }

    /**
     * Follows every item from the supplies and the machines along belts, inserters and pipes, without counting how much
     * there is of it. This takes no time compared to playing, so it suits very many and very large factories.
     *
     * @return what can never work: machines that an ingredient does not reach, and items that block others on a belt because
     * nothing further on takes them
     */
    public List<ConnectionFault> brokenConnections() {
        checkDeadEnds();
        List<ConnectionFault> faults = new ArrayList<>();
        plumbing.tooLong().forEach(at -> {
            String fluid = plumbing.at(at).fluid;
            faults.add(new ConnectionFault(Kind.PIPE_TOO_LONG, null, null, fluid == null ? List.of() : List.of(fluid), at.x(), at.y()));
        });
        faults.addAll(tracer().faults(ammunition, storage));
        return faults;
    }

    /** What lies on the belts of a factory that runs. */
    public List<LadenSide> ladenBelts() {
        return tracer().ladenBelts();
    }

    private ConnectionTracer tracer() {
        return new ConnectionTracer(dataset, belts, plumbing, storage, works, arms);
    }

    // --- questions -------------------------------------------------------------------------------

    public int machines() {
        return works.size();
    }

    /** Whether some items travel by train. */
    public boolean hasTrains() {
        return !trains.stations.isEmpty();
    }

    /** Whether some inserter moves items straight from a machine with one recipe to a machine with the other. */
    public boolean handsOver(String fromRecipe, String toRecipe) {
        return arms.stream().anyMatch(a -> a.from.works() != null && a.from.works().makes(fromRecipe) && a.to.works() != null && a.to.works().makes(toRecipe));
    }

    /** Whether machines of both recipes take the fluid from the same pipe, without a pump between them that serves some of them first. */
    public boolean sharePipe(String fluid, String firstRecipe, String secondRecipe) {
        List<Tile> second = inlets(fluid, secondRecipe).toList();
        return inlets(fluid, firstRecipe).anyMatch(at -> plumbing.areJoined(at, second));
    }

    private Stream<Tile> inlets(String fluid, String recipe) {
        return works.stream().filter(w -> w.makes(recipe) && w.inlets.containsKey(fluid)).map(w -> w.inlets.get(fluid));
    }

    /** Items in the ordinary chest at this tile. */
    public int stored(int x, int y) {
        return storage.at(grid.at(new Tile(x, y))).items();
    }

    /** Cumulative number of items that left this tile in all measured intervals, excluding warm-ups. */
    public int arrivedAt(int x, int y) {
        return belts.at(new Tile(x, y)).arrived();
    }

    /** Cumulative number of items supplied at this tile in all measured intervals, excluding warm-ups. */
    public int enteredAt(int x, int y) {
        return belts.at(new Tile(x, y)).entered();
    }

    /** Items that lie on this belt tile now. */
    public Set<String> itemsAt(int x, int y) {
        BeltTile tile = belts.at(new Tile(x, y));
        return tile == null ? Set.of() : Stream.of(tile.slots).flatMap(Stream::of).filter(Objects::nonNull).collect(Collectors.toSet());
    }

    /** Crafts per second by recipe over all measured intervals; seconds is their total duration. */
    public Map<String, Double> crafts(int seconds) {
        Map<String, Double> crafts = new TreeMap<>();
        works.stream().filter(w -> w.process() != null).forEach(w -> crafts.merge(w.process().recipe().id(), (double) w.crafts() / seconds, Double::sum));
        return crafts;
    }

    /**
     * Machines that have not worked at all since the start. In a sound factory every machine gets its ingredients while
     * the belts fill up, even the spare ones, so each of these has a connection missing.
     *
     * @return recipe, position and missing ingredients of every such machine
     */
    public List<String> idleMachines() {
        return works.stream().filter(w -> !w.hasWorked() && !ammunition.isServedByRobots(w))
                .map(w -> (w.process() == null ? w.machine.id() : w.process().recipe().id()) + " at " + w.building.left() + "," + w.building.top()
                        + " lacks " + (w.process() == null ? "anything to work on" : w.missing())).toList();
    }
}
