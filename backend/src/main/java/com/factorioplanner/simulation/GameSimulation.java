package com.factorioplanner.simulation;

import com.factorioplanner.calculation.Process;
import com.factorioplanner.calculation.ProcessFactory;
import com.factorioplanner.defence.Defence;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.machine.FluidPort;
import com.factorioplanner.machine.Beacon;
import com.factorioplanner.machine.Machine;
import com.factorioplanner.power.ElectricPole;
import com.factorioplanner.production.BeaconSelection;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.production.ModuleSelection;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.recipe.Recipe;
import com.factorioplanner.recipe.RecipeKind;
import com.factorioplanner.simulation.ConnectionFault.Kind;
import com.factorioplanner.simulation.TrainStations.Station;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Runs the JSON of a blueprint by the rules of the game: belts with two lanes, side-loading, splitters, underground
 * belts, inserters, pipes and poles. It knows nothing about the code that made the blueprint.
 *
 * <p>Simplified: inserters pick up without chasing items, fluids spread at once, underground belts take no time, and what one
 * station of an item loads is at once at all others that unload it.
 */
public final class GameSimulation {

    private static final String TANK = "storage-tank";
    private static final double MOST_WAITING = 4;
    private static final int[] DX = {0, 1, 0, -1};
    private static final int[] DY = {-1, 0, 1, 0};
    private static final int LEFT = 0;
    private static final int RIGHT = 1;
    /** Tiles from end to end, since version 2.0. */
    private static final int LARGEST_PIPELINE = 320;
    private static final int SLOTS = 4;
    private static final double TICKS_PER_STEP = 2;
    private static final double STEPS_PER_SECOND = 60 / TICKS_PER_STEP;

    private record Point(int x, int y) {
        Point next(int direction) {
            return new Point(x + DX[direction], y + DY[direction]);
        }
    }

    private static class Thing {
        String name;
        int left;
        int top;
        int width;
        int height;
        int direction;
        JsonNode json;
    }

    /** One tile of a belt, one end of an underground belt, or one half of a splitter. */
    private static final class BeltTile {
        Point at;
        int direction;
        double tilesPerTick;
        double progress;
        final String[][] slots = new String[2][SLOTS];
        BeltTile next;
        /** How items enter the next tile. */
        boolean isSideLoading;
        int sideLane;
        boolean isExit;
        boolean isEntrance;
        Split split;
        String endlessItem;
        /** The endless item comes on the left side only. */
        boolean isHalfSupplied;
        boolean isDrain;
        /** Items that left the blueprint here since the warm-up. */
        int arrived;
        int entered;
    }

    private static final class Split {
        final BeltTile[] halves = new BeltTile[2];
        /** Half that gets items first, -1 for none. */
        int preferred = -1;
        /** Half whose items go first, -1 for none. */
        int preferredInput = -1;
        /** The only item that leaves through the preferred half, which takes nothing else. */
        String filter;
        final int[] turn = new int[2];
        final int[] inputTurn = new int[2];
    }

    /** What a machine keeps lasts at least this long, and one craft more. */
    private static final double LEAST_SUPPLY_SECONDS = 1.166;
    /** Of one stack. The bars of chests count stacks. */
    private static final int CHEST_ROOM = 100;

    private static final class Works {
        Thing thing;
        Machine machine;
        Process process;
        /** Of one craft, kept because the process adds them up anew for every question. */
        Map<String, Double> consumption;
        Map<String, Double> production;
        double craftsPerSecond;
        final Map<String, Double> stock = new HashMap<>();
        /** Carried by inserters on their way to the machine. */
        final Map<String, Double> coming = new HashMap<>();
        final Map<String, Double> products = new HashMap<>();
        final Map<String, Pipes> pipesIn = new HashMap<>();
        final Map<String, Pipes> pipesOut = new HashMap<>();
        /** Where the pipes of its ingredients begin. */
        final Map<String, Point> inlets = new HashMap<>();
        double remaining = -1;
        int crafts;
        /** Since the start, unlike {@link #crafts}. */
        boolean hasWorked;
        MachineSetup setup;
    }

    private static final class Pipes {
        String fluid;
        double amount;
        boolean isEndless;
        boolean isDrain;
        final Set<Point> tiles = new HashSet<>();
    }

    private final Map<Thing, Chest> chests = new HashMap<>();

    /** From which robots or the player would take. */
    private static final class Chest {
        int items;
        int room;
        /** What trains bring to and from it; {@code null} for an ordinary chest. */
        Station station;
        /** Stations to which trains bring a whole load at once, first to the most urgent one. Nothing else for a chest where trains load. */
        final List<Outlet> outlets = new ArrayList<>();
    }

    /** Chests of one station that unloads. */
    private static final class Outlet {
        final Chest chest = new Chest();
        Station station;

        double urgency() {
            return Math.floor(station.urgency() * (station.room() - chest.items));
        }
    }

    /** All chests at stations that load an item. Trains wait at them, and the way does not take any time. */
    private final Map<String, Chest> pools = new LinkedHashMap<>();
    private final TrainStations trains;

    private static final class Arm {
        Chest fromChest;
        Chest toChest;
        BeltTile fromBelt;
        BeltTile toBelt;
        Works from;
        Works to;
        int dropLane;
        /** Empty when it moves everything. */
        final Set<String> filter = new HashSet<>();
        double halfTurnSteps;
        double wait;
        String held;
        boolean isLoaded;
        int hand;
        int count;
    }

    private final GameDataset dataset;
    private final ProductionPlan plan;
    private final int directionsPerTurn;
    private final Map<Point, Thing> things = new HashMap<>();
    private final Map<Point, BeltTile> lanes = new LinkedHashMap<>();
    private final List<BeltTile> order = new ArrayList<>();
    private final List<Works> works = new ArrayList<>();
    private final Map<Thing, Works> worksOf = new HashMap<>();
    private final List<Arm> arms = new ArrayList<>();
    private final Map<Point, Pipes> pipes = new HashMap<>();
    private final Set<Pipes> networks = new HashSet<>();
    private final Map<String, Double> delivered = new HashMap<>();
    private final Map<String, Double> usedPerSecond = new HashMap<>();
    /** Items that the users outside would take at this moment. */
    private final Map<String, Double> wanted = new HashMap<>();
    private final Set<Point> tracks = new HashSet<>();
    private int firstColumn = Integer.MAX_VALUE;
    private int firstRow = Integer.MAX_VALUE;
    private boolean isCounting;
    /** Turrets with a chest of their own. */
    private final Set<Thing> supplied = new HashSet<>();
    private final Set<Works> servedByRobots = new HashSet<>();
    private final Map<Thing, BeltTile> fedFrom = new HashMap<>();
    /** Belt tiles on which ammunition is put. */
    private final Set<BeltTile> loaded = new HashSet<>();
    private final Set<Pipes> fuelled = new HashSet<>();
    /** One tile of each pipe that is too long to work. */
    private final List<Point> longPipes = new ArrayList<>();

    public GameSimulation(GameDataset dataset, ProductionPlan plan, JsonNode blueprint) {
        this.dataset = dataset;
        this.plan = plan;
        this.directionsPerTurn = dataset.content().gameVersion().startsWith("1") ? 2 : 4;
        List<Thing> all = new ArrayList<>();
        this.trains = new TrainStations(blueprint, directionsPerTurn);
        for (JsonNode entity : blueprint.path("entities")) {
            Thing thing = place(entity);
            if (thing != null) {
                all.add(thing);
            }
        }
        all.forEach(this::readStationChest);
        all.forEach(this::readBelts);
        connectBelts();
        all.forEach(this::readMachine);
        all.forEach(this::readInserter);
        connectPipes(all);
        checkBeacons(all);
        checkPower(all, blueprint);
        checkDefence(all);
    }

    // --- reading ---------------------------------------------------------------------------------

    private Thing place(JsonNode json) {
        Thing thing = new Thing();
        thing.json = json;
        thing.name = json.path("name").asText();
        thing.direction = json.path("direction").asInt() / directionsPerTurn;
        List<Integer> size = dataset.findMachine(thing.name).map(Machine::size)
                .or(() -> thing.name.equals("roboport") ? Optional.of(List.of(4, 4)) : Optional.empty())
                .or(() -> dataset.findDefence(thing.name).map(Defence::size))
                .or(() -> findPole(thing.name).map(p -> List.of(p.size(), p.size())))
                .or(() -> findBeacon(thing.name).map(Beacon::size)).orElse(List.of(1, 1));
        if (thing.name.endsWith("splitter")) {
            size = List.of(2, 1);
        }
        if (thing.name.equals("pump") || thing.name.endsWith("-combinator")) {
            size = List.of(1, 2);
        }
        if (thing.name.equals("train-stop") || TrainStations.isTrackOrTrain(thing.name)) {
            size = List.of(2, 2);
        }
        if (thing.name.equals(TANK)) {
            size = List.of(3, 3);
        }
        boolean isTurned = thing.direction % 2 == 1;
        thing.width = size.get(isTurned ? 1 : 0);
        thing.height = size.get(isTurned ? 0 : 1);
        double left = json.path("position").path("x").asDouble() - thing.width / 2.0;
        double top = json.path("position").path("y").asDouble() - thing.height / 2.0;
        firstColumn = Math.min(firstColumn, (int) Math.floor(left));
        firstRow = Math.min(firstRow, (int) Math.floor(top));
        if (TrainStations.isTrackOrTrain(thing.name)) {
            tracks.add(new Point((int) Math.floor(left), (int) Math.floor(top)));
            return null;
        }
        require(left == Math.rint(left) && top == Math.rint(top), thing.name + " is off the grid");
        thing.left = (int) left;
        thing.top = (int) top;
        for (int x = 0; x < thing.width; x++) {
            for (int y = 0; y < thing.height; y++) {
                require(things.put(new Point(thing.left + x, thing.top + y), thing) == null, "overlap at " + thing.left + "," + thing.top);
            }
        }
        return thing;
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new BrokenBlueprintException(message);
        }
    }

    private void readBelts(Thing thing) {
        for (Belt belt : dataset.content().belts()) {
            boolean isBelt = thing.name.equals(belt.id());
            boolean isUnderground = thing.name.equals(belt.undergroundId());
            if (isBelt || isUnderground) {
                BeltTile lane = lane(new Point(thing.left, thing.top), thing.direction, belt);
                lane.isEntrance = isUnderground && thing.json.path("type").asText().equals("input");
                lane.isExit = isUnderground && !lane.isEntrance;
            } else if (thing.name.equals(belt.splitterId())) {
                Split split = new Split();
                for (int i = 0; i < 2; i++) {
                    Point at = thing.direction % 2 == 0 ? new Point(thing.left + i, thing.top) : new Point(thing.left, thing.top + i);
                    split.halves[i] = lane(at, thing.direction, belt);
                    split.halves[i].split = split;
                }
                split.preferred = half(thing, "output_priority");
                split.preferredInput = half(thing, "input_priority");
                JsonNode filter = thing.json.path("filter");
                split.filter = filter.isObject() ? filter.path("name").asText() : filter.asText(null);
                require(split.filter == null || split.preferred >= 0, "splitter filter without a side at " + thing.left + "," + thing.top);
            }
        }
    }

    /** @return index of the splitter half that the setting names, -1 without one */
    private static int half(Thing splitter, String setting) {
        String side = splitter.json.path(setting).asText("");
        if (side.isEmpty() || side.equals("none")) {
            return -1;
        }
        // Left of a belt that moves south is east.
        boolean firstIsLeft = splitter.direction == 0 || splitter.direction == 1;
        return side.equals("left") == firstIsLeft ? 0 : 1;
    }

    private BeltTile lane(Point at, int direction, Belt belt) {
        BeltTile lane = new BeltTile();
        lane.at = at;
        lane.direction = direction;
        lane.tilesPerTick = belt.itemsPerSecond() / 480;
        lanes.put(at, lane);
        return lane;
    }

    private void connectBelts() {
        for (BeltTile lane : lanes.values()) {
            if (lane.isEntrance) {
                lane.next = undergroundExit(lane);
                continue;
            }
            BeltTile next = lanes.get(lane.at.next(lane.direction));
            if (next == null || next.direction == (lane.direction + 2) % 4) {
                continue;
            }
            if (next.direction == lane.direction) {
                require(!next.isExit, "belt runs into the end of an underground belt at " + next.at);
                lane.next = next;
                continue;
            }
            // Belts pass by splitters and underground belts sideways without entering in a useful way.
            require(!next.isExit && !next.isEntrance && next.split == null, "belt enters from the side at " + next.at);
            lane.next = next;
            boolean isCurve = !feeds(next, next.direction) && !(feeds(next, (next.direction + 1) % 4) && feeds(next, (next.direction + 3) % 4));
            lane.isSideLoading = !isCurve;
            // Moving to the right of the target's direction means coming from its left.
            lane.sideLane = lane.direction == (next.direction + 1) % 4 ? LEFT : RIGHT;
        }
        Set<BeltTile> seen = new HashSet<>();
        for (BeltTile lane : lanes.values()) {
            Deque<BeltTile> path = new ArrayDeque<>();
            for (BeltTile l = lane; l != null && seen.add(l); l = l.next) {
                path.push(l);
            }
            order.addAll(path);
        }
    }

    /** Whether a belt moving in this direction runs into the tile. */
    private boolean feeds(BeltTile target, int direction) {
        BeltTile source = lanes.get(target.at.next((direction + 2) % 4));
        return source != null && source.direction == direction && !source.isEntrance;
    }

    private BeltTile undergroundExit(BeltTile entrance) {
        Thing own = things.get(entrance.at);
        int reach = dataset.content().belts().stream().filter(b -> own.name.equals(b.undergroundId())).findFirst().orElseThrow().undergroundDistance();
        Point at = entrance.at;
        for (int i = 1; i <= reach; i++) {
            at = at.next(entrance.direction);
            BeltTile other = lanes.get(at);
            if (other != null && things.get(at).name.equals(own.name) && other.direction == entrance.direction) {
                require(other.isExit, "underground belt at " + entrance.at + " meets another entrance");
                return other;
            }
        }
        throw new BrokenBlueprintException("underground belt without an exit at " + entrance.at);
    }

    private void readMachine(Thing thing) {
        dataset.findMachine(thing.name).ifPresent(machine -> {
            Works w = new Works();
            w.thing = thing;
            w.machine = machine;
            w.setup = new MachineSetup(machine.id(), quality(thing.json), modules(thing), plan.laboratoryScheme().hasBeacons() ? null : List.of());
            if (thing.json.hasNonNull("recipe")) {
                setRecipe(w, dataset.recipe(thing.json.path("recipe").asText()));
            }
            // The player chooses the technology: the one that the plan researches.
            plan.targets().stream().map(t -> dataset.findRecipe(t.itemId())).flatMap(Optional::stream)
                    .filter(r -> r.kind() == RecipeKind.RESEARCH && machine.canRun(r)).findFirst().ifPresent(r -> setRecipe(w, r));
            works.add(w);
            worksOf.put(thing, w);
        });
    }

    private static List<ModuleSelection> modules(Thing thing) {
        List<ModuleSelection> modules = new ArrayList<>();
        JsonNode items = thing.json.path("items");
        if (items.isArray()) {
            items.forEach(i -> modules.add(new ModuleSelection(i.path("id").path("name").asText(), quality(i.path("id")), i.path("items").path("in_inventory").size())));
        } else {
            items.properties().forEach(e -> modules.add(new ModuleSelection(e.getKey(), null, e.getValue().asInt())));
        }
        return modules;
    }

    private void setRecipe(Works w, Recipe recipe) {
        require(w.machine.canRun(recipe), w.machine.id() + " cannot run " + recipe.id());
        w.process = new ProcessFactory(dataset, plan).create(recipe, w.setup, 0);
        w.consumption = w.process.consumption();
        w.production = w.process.production();
        w.craftsPerSecond = w.process.performance().craftsPerSecond();
    }

    private void readInserter(Thing thing) {
        dataset.findInserter(thing.name).ifPresent(inserter -> {
            Arm arm = new Arm();
            Point at = new Point(thing.left, thing.top);
            Point pickup = at;
            Point drop = at;
            int dropDirection = (thing.direction + 2) % 4;
            for (int i = 0; i < inserter.reach(); i++) {
                pickup = pickup.next(thing.direction);
                drop = drop.next(dropDirection);
            }
            Chest source = chests.get(things.get(pickup));
            Chest target = chests.get(things.get(drop));
            boolean isAtTrain = source != null && source.station != null && things.get(drop) == null || target != null && target.station != null && things.get(pickup) == null;
            if (isAtTrain) {
                require(tracks.stream().anyMatch(t -> isWithin(t, thing.left, thing.top, 3)), "inserter at " + at + " is not beside a track");
                return;
            }
            if (source == null && target == null && readSupply(things.get(pickup), things.get(drop), lanes.get(pickup), lanes.get(drop))) {
                return;
            }
            arm.fromBelt = lanes.get(pickup);
            arm.from = worksOf.get(things.get(pickup));
            arm.toBelt = lanes.get(drop);
            arm.to = worksOf.get(things.get(drop));
            arm.fromChest = source;
            arm.toChest = target != null ? target : chest(things.get(drop));
            require(Stream.of(arm.fromBelt, arm.from, arm.fromChest).filter(Objects::nonNull).count() == 1 && Stream.of(arm.toBelt, arm.to, arm.toChest).filter(Objects::nonNull).count() == 1,
                    "inserter at " + at + " has nothing to work with");
            if (arm.toBelt != null) {
                require((arm.toBelt.direction + dropDirection) % 2 == 1, "inserter drops along the belt at " + drop);
                arm.dropLane = dropDirection == (arm.toBelt.direction + 1) % 4 ? RIGHT : LEFT;
            }
            thing.json.path("filters").forEach(f -> arm.filter.add(f.path("name").asText()));
            require(!inserter.id().contains("filter") || !arm.filter.isEmpty(), "filter inserter without a filter does nothing");
            var level = dataset.content().inserterCapacityLevels().get(plan.logistics().inserterCapacityLevel());
            arm.hand = (inserter.bulk() ? level.bulkHand() : level.hand()) + inserter.stackSizeBonus();
            arm.halfTurnSteps = inserter.cycleTicks() / 2.0 / TICKS_PER_STEP;
            arms.add(arm);
        });
    }

    private static boolean isWithin(Point corner, int x, int y, int distance) {
        return Math.abs(corner.x - x) <= distance && Math.abs(corner.y - y) <= distance;
    }

    private void readStationChest(Thing thing) {
        Station station = thing.name.equals("steel-chest") ? trains.at(thing.left, thing.top) : null;
        if (station == null) {
            return;
        }
        String item = station.item();
        Chest pool = pools.computeIfAbsent(item == null ? station.name() : item, i -> new Chest());
        pool.station = station;
        if (station.kind() == TrainStations.Kind.UNLOAD) {
            Outlet outlet = pool.outlets.stream().filter(o -> o.station.equals(station)).findFirst().orElseGet(() -> {
                Outlet added = new Outlet();
                added.station = station;
                added.chest.station = station;
                pool.outlets.add(added);
                return added;
            });
            chests.put(thing, outlet.chest);
            return;
        }
        int stackSize = item == null ? CHEST_ROOM : Objects.requireNonNullElse(dataset.item(item).stackSize(), CHEST_ROOM);
        pool.room += thing.json.path("bar").asInt() * stackSize;
        chests.put(thing, pool);
    }

    // --- defence ---------------------------------------------------------------------------------

    private static boolean isOffering(Thing thing) {
        return thing != null && thing.name.contains("passive-provider");
    }

    /** The one for robots, or an ordinary one for the player with room for the stacks that the blueprint allows. */
    private Chest chest(Thing thing) {
        if (thing == null || !isOffering(thing) && !thing.name.equals("iron-chest")) {
            return null;
        }
        return chests.computeIfAbsent(thing, t -> {
            Chest chest = new Chest();
            chest.room = isOffering(t) ? CHEST_ROOM : t.json.path("bar").asInt() * CHEST_ROOM;
            return chest;
        });
    }

    /** As if the player took everything out of the chests again and again. */
    public void emptyChests() {
        chests.values().stream().filter(c -> c.station == null).forEach(c -> c.room = Integer.MAX_VALUE);
    }

    /** Items in the ordinary chest at this tile. */
    public int stored(int x, int y) {
        return chests.get(things.get(new Point(x, y))).items;
    }

    /**
     * No robots fly here, so chests with orders stay empty.
     *
     * @return whether the inserter carries ammunition or the orders of a workshop, which take no part in the production
     */
    private boolean readSupply(Thing from, Thing to, BeltTile fromBelt, BeltTile toBelt) {
        boolean isOrdering = from != null && from.name.contains("requester");
        if (isOrdering && worksOf.containsKey(to)) {
            servedByRobots.add(worksOf.get(to));
            return true;
        }
        boolean isChest = from != null && (isOrdering || from.name.equals("steel-chest"));
        if (to != null && dataset.findDefence(to.name).isPresent()) {
            require(isChest || fromBelt != null, "turret at " + to.left + "," + to.top + " gets ammunition from nothing");
            if (isChest) {
                supplied.add(to);
            } else {
                fedFrom.put(to, fromBelt);
            }
            return true;
        }
        if (isChest) {
            require(toBelt != null, "chest at " + from.left + "," + from.top + " feeds nothing");
            loaded.add(toBelt);
        }
        return isChest;
    }

    /** Every turret has to get its ammunition or fuel. */
    private void checkDefence(List<Thing> all) {
        Set<BeltTile> reached = new HashSet<>();
        for (BeltTile start : loaded) {
            for (BeltTile at = start; at != null && reached.add(at); at = at.next) {
                require(!at.isExit && !at.isEntrance, "ammunition goes underground at " + at.at);
            }
        }
        for (Thing thing : all) {
            Defence defence = dataset.findDefence(thing.name).orElse(null);
            if (defence == null) {
                continue;
            }
            if (defence.ammoId() != null) {
                require(supplied.contains(thing) || reached.contains(fedFrom.get(thing)), "no ammunition for " + thing.name + " at " + thing.left + "," + thing.top);
            }
            if (defence.fluidId() != null) {
                // Openings are on both sides of the row that is farthest from the enemy.
                int facing = thing.direction;
                Point left = facing % 2 == 0 ? new Point(thing.left - 1, facing == 0 ? thing.top + thing.height - 1 : thing.top)
                        : new Point(facing == 1 ? thing.left : thing.left + thing.width - 1, thing.top - 1);
                Point right = facing % 2 == 0 ? new Point(thing.left + thing.width, left.y) : new Point(left.x, thing.top + thing.height);
                fuelled.add(Stream.of(left, right).filter(p -> opens(p, facing % 2 == 0 ? p == left ? 1 : 3 : p == left ? 2 : 0)).map(pipes::get)
                        .findFirst().orElseThrow(() -> new BrokenBlueprintException("no fuel for the turret at " + thing.left + "," + thing.top)));
            }
        }
        require(fuelled.size() <= 1, "turrets get fuel from different pipes");
        fuelled.forEach(p -> {
            require(p.fluid == null, "the fuel of turrets mixes with " + p.fluid);
            p.fluid = dataset.content().defences().stream().map(Defence::fluidId).filter(Objects::nonNull).findFirst().orElseThrow();
        });
    }

    // --- pipes and poles -------------------------------------------------------------------------

    private void connectPipes(List<Thing> all) {
        for (Thing thing : all) {
            if (thing.name.equals("pipe") || thing.name.equals("pipe-to-ground")) {
                Point at = new Point(thing.left, thing.top);
                if (!pipes.containsKey(at)) {
                    Pipes network = new Pipes();
                    fill(at, network, true);
                    networks.add(network);
                    network.tiles.forEach(t -> pipes.put(t, network));
                }
            }
        }
        if (!dataset.content().gameVersion().startsWith("1")) {
            findLongPipes();
        }
        for (Works w : works) {
            if (w.process != null) {
                Recipe recipe = w.process.recipe();
                attach(w, recipe.ingredients().stream().filter(i -> dataset.item(i.item()).isFluid()).map(i -> i.item()).toList(),
                        recipe.ingredients().stream().filter(i -> dataset.item(i.item()).isFluid()).map(i -> i.fluidPort()).toList(),
                        w.machine.fluidInputs(), w.pipesIn);
                attach(w, recipe.products().stream().filter(i -> dataset.item(i.item()).isFluid()).map(i -> i.item()).toList(),
                        recipe.products().stream().filter(i -> dataset.item(i.item()).isFluid()).map(i -> i.fluidPort()).toList(),
                        w.machine.fluidOutputs(), w.pipesOut);
            }
        }
    }

    /** Pipes without a pump between them work only up to a limited size. In longer ones everything stands still. */
    private void findLongPipes() {
        Set<Point> seen = new HashSet<>();
        for (Point at : pipes.keySet()) {
            if (seen.contains(at) || things.get(at).name.equals("pump")) {
                continue;
            }
            Pipes segment = new Pipes();
            fill(at, segment, false);
            seen.addAll(segment.tiles);
            int width = segment.tiles.stream().mapToInt(Point::x).max().orElseThrow() - segment.tiles.stream().mapToInt(Point::x).min().orElseThrow();
            int height = segment.tiles.stream().mapToInt(Point::y).max().orElseThrow() - segment.tiles.stream().mapToInt(Point::y).min().orElseThrow();
            if (Math.max(width, height) >= LARGEST_PIPELINE) {
                longPipes.add(at);
            }
        }
    }

    private void fill(Point at, Pipes network, boolean crossesPumps) {
        if (network.tiles.contains(at) || !crossesPumps && things.get(at).name.equals("pump")) {
            return;
        }
        network.tiles.add(at);
        if (things.get(at).name.equals(TANK)) {
            fillTank(things.get(at), network, crossesPumps);
        }
        for (int direction = 0; direction < 4; direction++) {
            if (opens(at, direction) && opens(at.next(direction), (direction + 2) % 4)) {
                fill(at.next(direction), network, crossesPumps);
            }
        }
        Thing thing = things.get(at);
        if (thing.name.equals("pipe-to-ground")) {
            int direction = (thing.direction + 2) % 4;
            Point other = at;
            for (int i = 1; i <= dataset.content().pipeline().undergroundDistance(); i++) {
                other = other.next(direction);
                Thing found = things.get(other);
                if (found != null && found.name.equals("pipe-to-ground") && found.direction % 2 == thing.direction % 2) {
                    require(found.direction == direction, "underground pipe at " + at + " meets a pipe that faces the same way");
                    fill(other, network, crossesPumps);
                    return;
                }
            }
            throw new BrokenBlueprintException("underground pipe without another end at " + at);
        }
    }

    /** All of the tank, and what trains fill from it or empty into it. */
    private void fillTank(Thing tank, Pipes network, boolean crossesTrains) {
        for (int x = 0; x < tank.width; x++) {
            for (int y = 0; y < tank.height; y++) {
                fill(new Point(tank.left + x, tank.top + y), network, crossesTrains);
            }
        }
        Station station = trains.at(tank.left + 1, tank.top + 1);
        require(station != null, "tank at " + tank.left + "," + tank.top + " belongs to no station");
        require(network.fluid == null || network.fluid.equals(station.item()), "pipe mixes " + network.fluid + " with " + station.item());
        network.fluid = station.item();
        for (Thing other : new HashSet<>(things.values())) {
            if (crossesTrains && other.name.equals(TANK) && !network.tiles.contains(new Point(other.left, other.top))) {
                Station its = trains.at(other.left + 1, other.top + 1);
                if (its != null && station.item().equals(its.item())) {
                    fill(new Point(other.left, other.top), network, true);
                }
            }
        }
    }

    private boolean opens(Point at, int direction) {
        Thing thing = things.get(at);
        if (thing != null && thing.name.equals(TANK)) {
            // Two opposite corners have two openings each.
            boolean isWest = at.x == thing.left;
            boolean isNorth = at.y == thing.top;
            boolean isCorner = (isWest || at.x == thing.left + 2) && (isNorth || at.y == thing.top + 2);
            boolean isFirst = thing.direction % 2 == 0;
            return isCorner && (isWest == isNorth) == isFirst && (direction == (isWest ? 3 : 1) || direction == (isNorth ? 0 : 2));
        }
        if (thing != null && thing.name.equals("pump")) {
            return direction % 2 == thing.direction % 2;
        }
        return thing != null && (thing.name.equals("pipe") || thing.name.equals("pipe-to-ground") && thing.direction == direction);
    }

    private void attach(Works w, List<String> fluids, List<Integer> reserved, List<FluidPort> ports, Map<String, Pipes> connected) {
        Set<Integer> used = new HashSet<>(reserved);
        int free = 1;
        for (int i = 0; i < fluids.size(); i++) {
            Integer number = reserved.get(i);
            if (number == null && used.stream().allMatch(Objects::isNull)) {
                // Seen in the game: with three connections the first of two fluids gets two of them.
                number = Math.ceilDiv(i * ports.size(), fluids.size()) + 1;
            }
            while (number == null) {
                number = used.contains(free) ? null : free;
                free++;
            }
            FluidPort port = ports.get(number - 1).turned(w.thing.direction, w.thing.width);
            int side = port.side().ordinal();
            Point inside = switch (port.side()) {
                case NORTH -> new Point(w.thing.left + port.offset(), w.thing.top);
                case SOUTH -> new Point(w.thing.left + port.offset(), w.thing.top + w.thing.height - 1);
                case WEST -> new Point(w.thing.left, w.thing.top + port.offset());
                case EAST -> new Point(w.thing.left + w.thing.width - 1, w.thing.top + port.offset());
            };
            Point outside = inside.next(side);
            require(opens(outside, (side + 2) % 4), w.process.recipe().id() + ": no pipe for " + fluids.get(i) + " at " + outside);
            Pipes network = pipes.get(outside);
            require(network.fluid == null || network.fluid.equals(fluids.get(i)), "pipe mixes " + network.fluid + " with " + fluids.get(i) + " at " + outside);
            network.fluid = fluids.get(i);
            connected.put(fluids.get(i), network);
            if (connected == w.pipesIn) {
                w.inlets.put(fluids.get(i), outside);
            }
        }
    }

    private Optional<Beacon> findBeacon(String name) {
        return dataset.content().beacons().stream().filter(b -> b.id().equals(name)).findFirst();
    }

    /** The plan counts on beacons around the laboratories, so exactly these have to stand there. */
    private void checkBeacons(List<Thing> all) {
        if (!plan.laboratoryScheme().hasBeacons()) {
            return;
        }
        for (Works w : works) {
            if (!isLaboratory(w)) {
                continue;
            }
            List<Thing> near = all.stream().filter(t -> findBeacon(t.name).filter(b -> t.left - b.supplyDistance() < w.thing.left + w.thing.width
                    && t.left + t.width + b.supplyDistance() > w.thing.left && t.top - b.supplyDistance() < w.thing.top + w.thing.height
                    && t.top + t.height + b.supplyDistance() > w.thing.top).isPresent()).toList();
            for (BeaconSelection planned : w.process.performance().setup().beacons()) {
                require(near.size() == planned.count(), near.size() + " beacons instead of " + planned.count() + " at " + w.thing.left + "," + w.thing.top);
                near.forEach(t -> require(modules(t).equals(planned.modules()), "beacon with " + modules(t) + " instead of " + planned.modules()));
            }
        }
    }

    private Optional<ElectricPole> findPole(String name) {
        return dataset.content().electricPoles().stream().filter(p -> p.id().equals(name)).findFirst();
    }

    private void checkPower(List<Thing> all, JsonNode blueprint) {
        Map<Integer, Thing> poles = new LinkedHashMap<>();
        Map<Integer, Integer> network = new HashMap<>();
        Map<Thing, ElectricPole> kinds = new HashMap<>();
        Map<Thing, Integer> levels = new HashMap<>();
        for (int i = 0; i < all.size(); i++) {
            Thing thing = all.get(i);
            ElectricPole pole = findPole(thing.name).orElse(null);
            if (pole != null) {
                kinds.put(thing, pole);
                levels.put(thing, dataset.quality(thing.json.path("quality").asText(null)).level());
                poles.put(i + 1, thing);
                network.put(i + 1, i + 1);
            }
        }
        List<int[]> wires = new ArrayList<>();
        // Red and green wires do not carry power.
        Map<Integer, Integer> byNumber = new HashMap<>();
        poles.forEach((index, thing) -> byNumber.put(thing.json.path("entity_number").asInt(index), index));
        blueprint.path("wires").forEach(w -> {
            if (byNumber.containsKey(w.get(0).asInt()) && byNumber.containsKey(w.get(2).asInt())) {
                wires.add(new int[]{byNumber.get(w.get(0).asInt()), byNumber.get(w.get(2).asInt())});
            }
        });
        poles.forEach((number, thing) -> thing.json.path("neighbours").forEach(n -> wires.add(new int[]{number, n.asInt()})));
        for (int[] wire : wires) {
            Thing a = poles.get(wire[0]);
            Thing b = poles.get(wire[1]);
            require(Math.hypot(a.left + a.width / 2.0 - b.left - b.width / 2.0, a.top + a.height / 2.0 - b.top - b.height / 2.0)
                    <= Math.min(kinds.get(a).wireReach() + 2 * levels.get(a), kinds.get(b).wireReach() + 2 * levels.get(b)) + 1e-9, "wire is too long");
            int from = network.get(wire[0]);
            int to = network.get(wire[1]);
            network.replaceAll((k, v) -> v == from ? to : v);
        }
        require(new HashSet<>(network.values()).size() == 1, "poles are not one network");
        for (Thing thing : all) {
            boolean needsPower = thing.name.equals("pump") || thing.name.endsWith("-combinator") || dataset.findInserter(thing.name).isPresent() || findBeacon(thing.name).isPresent()
                    || dataset.findDefence(thing.name).filter(Defence::electric).isPresent()
                    || dataset.findMachine(thing.name).filter(m -> m.energy().activeWatts() > 0 && m.energy().fuelCategories().isEmpty()).isPresent();
            require(!needsPower || poles.values().stream().anyMatch(p -> powers(p, kinds.get(p).supplyDistance() + levels.get(p), thing)),
                    "no power for " + thing.name + " at " + thing.left + "," + thing.top);
        }
    }

    private static boolean powers(Thing pole, double reach, Thing thing) {
        double x = pole.left + pole.width / 2.0;
        double y = pole.top + pole.height / 2.0;
        return x - reach < thing.left + thing.width && x + reach > thing.left && y - reach < thing.top + thing.height && y + reach > thing.top;
    }

    /** Whether some inserter moves items straight from a machine with one recipe to a machine with the other. */
    public boolean handsOver(String fromRecipe, String toRecipe) {
        return arms.stream().anyMatch(a -> a.from != null && a.to != null && a.from.process != null && a.to.process != null
                && a.from.process.recipe().id().equals(fromRecipe) && a.to.process.recipe().id().equals(toRecipe));
    }

    /** Whether some items travel by train. */
    public boolean hasTrains() {
        return !trains.stations.isEmpty();
    }

    /** Whether machines of both recipes take the fluid from the same pipe, without a pump between them that serves some of them first. */
    public boolean sharePipe(String fluid, String firstRecipe, String secondRecipe) {
        List<Point> second = inlets(fluid, secondRecipe).toList();
        return inlets(fluid, firstRecipe).anyMatch(at -> {
            Pipes segment = new Pipes();
            fill(at, segment, false);
            return second.stream().anyMatch(segment.tiles::contains);
        });
    }

    private Stream<Point> inlets(String fluid, String recipe) {
        return works.stream().filter(w -> w.process != null && w.process.recipe().id().equals(recipe) && w.inlets.containsKey(fluid)).map(w -> w.inlets.get(fluid));
    }

    /** Leftmost column that a building takes. */
    public int left() {
        return firstColumn;
    }

    public int top() {
        return firstRow;
    }

    // --- edges of the blueprint ------------------------------------------------------------------

    /** Brings the item to the belt or pipe at this tile without a limit. */
    public void supply(String item, int x, int y) {
        Point at = new Point(x, y);
        if (dataset.item(item).isFluid()) {
            Pipes network = pipes.get(at);
            require(network.fluid.equals(item), "pipe for " + item + " carries " + network.fluid);
            network.isEndless = true;
        } else {
            lanes.get(at).endlessItem = item;
        }
    }

    /** Only for {@link #brokenConnections()} and {@link #ladenBelts()}: brings the item on the left side of the belt alone. */
    public void supplyLeftSide(String item, int x, int y) {
        supply(item, x, y);
        lanes.get(new Point(x, y)).isHalfSupplied = true;
    }

    /** Takes away everything that arrives at this tile. */
    public void collect(String item, int x, int y) {
        Point at = new Point(x, y);
        if (dataset.item(item).isFluid()) {
            pipes.get(at).isDrain = true;
        } else {
            lanes.get(at).isDrain = true;
        }
    }

    /** From now on users outside take no more of the item than this, and the rest waits on the belts. */
    public void limitUse(String item, double perSecond) {
        usedPerSecond.put(item, perSecond);
    }

    /** Puts items into every machine that uses them, as a player does to start a closed loop. */
    public void start(String item, int amount) {
        works.stream().filter(w -> w.process != null && w.process.consumption().containsKey(item))
                .forEach(w -> w.stock.merge(item, (double) amount, Double::sum));
    }

    // --- running ---------------------------------------------------------------------------------

    /** A belt that ends must feed an inserter or leave the blueprint; anything else is a gap in the layout. */
    private void checkDeadEnds() {
        Map<BeltTile, List<BeltTile>> sources = new HashMap<>();
        lanes.values().stream().filter(l -> l.next != null).forEach(l -> sources.computeIfAbsent(l.next, n -> new ArrayList<>()).add(l));
        // A belt with ammunition is full most of the time, so its last turret may stand before its end.
        Set<BeltTile> emptied = new HashSet<>(fedFrom.values());
        arms.stream().filter(a -> a.fromBelt != null).forEach(a -> emptied.add(a.fromBelt));
        for (BeltTile end : lanes.values()) {
            // One half of a splitter often leads nowhere on purpose.
            if (end.next != null || end.isDrain || end.split != null) {
                continue;
            }
            BeltTile at = end;
            while (!emptied.contains(at)) {
                List<BeltTile> before = sources.getOrDefault(at, List.of());
                require(before.size() == 1 && before.getFirst().split == null, "belt leads nowhere at " + end.at);
                at = before.getFirst();
            }
        }
    }

    /** @return units per second that left the blueprint after the warm-up */
    public Map<String, Double> run(int warmUpSeconds, int seconds) {
        checkDeadEnds();
        for (int i = 0; i < warmUpSeconds * STEPS_PER_SECOND; i++) {
            step();
        }
        isCounting = true;
        for (int i = 0; i < seconds * STEPS_PER_SECOND; i++) {
            step();
        }
        Map<String, Double> rates = new HashMap<>();
        delivered.forEach((item, amount) -> rates.put(item, amount / seconds));
        return rates;
    }

    /** Number of items that left the blueprint at this tile since the warm-up. */
    public int arrivedAt(int x, int y) {
        return lanes.get(new Point(x, y)).arrived;
    }

    /** Number of items that a supplied belt has taken since the warm-up. */
    public int enteredAt(int x, int y) {
        return lanes.get(new Point(x, y)).entered;
    }

    /** Items that lie on this belt tile now. */
    public Set<String> itemsAt(int x, int y) {
        BeltTile lane = lanes.get(new Point(x, y));
        return lane == null ? Set.of() : Stream.of(lane.slots).flatMap(Stream::of).filter(Objects::nonNull).collect(Collectors.toSet());
    }

    /** Crafts per second by recipe since the warm-up, to see where a factory got stuck. */
    public Map<String, Double> crafts(int seconds) {
        Map<String, Double> crafts = new TreeMap<>();
        works.stream().filter(w -> w.process != null)
                .forEach(w -> crafts.merge(w.process.recipe().id(), (double) w.crafts / seconds, Double::sum));
        return crafts;
    }

    /**
     * Machines that have not worked at all since the start. In a sound factory every machine gets its ingredients while
     * the belts fill up, even the spare ones, so each of these has a connection missing.
     *
     * @return recipe, position and missing ingredients of every such machine
     */
    public List<String> idleMachines() {
        return works.stream().filter(w -> !w.hasWorked && !servedByRobots.contains(w)).map(w -> (w.process == null ? w.machine.id() : w.process.recipe().id())
                + " at " + w.thing.left + "," + w.thing.top + " lacks " + (w.process == null ? "anything to work on" : w.process.consumption().entrySet().stream()
                .filter(need -> !w.pipesIn.containsKey(need.getKey()) ? w.stock.getOrDefault(need.getKey(), 0.0) < need.getValue() - 1e-9
                        : !w.pipesIn.get(need.getKey()).isEndless && w.pipesIn.get(need.getKey()).amount < need.getValue() - 1e-9)
                .map(Map.Entry::getKey).sorted().toList())).toList();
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
        return new Connections().faults();
    }

    /** @param side 0 for the left one, seen in the direction of the belt */
    public record LadenSide(int x, int y, int side, String item) {
    }

    /**
     * What lies on the belts of a factory that runs. Belts behind a gap in the layout stay out, as nothing gets there,
     * and so do splitters and sides on which several items travel.
     */
    public List<LadenSide> ladenBelts() {
        List<LadenSide> result = new ArrayList<>();
        new Connections().carried.forEach((tile, sides) -> {
            for (int side : new int[]{LEFT, RIGHT}) {
                if (tile.split == null && sides.get(side).size() == 1) {
                    result.add(new LadenSide(tile.at.x, tile.at.y, side, sides.get(side).iterator().next()));
                }
            }
        });
        return result;
    }

    public int machines() {
        return works.size();
    }

    /** What can lie on each side of each belt tile and get into each machine. */
    private final class Connections {

        private final Map<BeltTile, List<Set<String>>> carried = new HashMap<>();
        private final Map<Works, Set<String>> received = new HashMap<>();
        private final Map<BeltTile, List<Arm>> takers = new HashMap<>();
        private final Map<Works, List<Arm>> emptiers = new HashMap<>();
        private final Map<Works, Set<Recipe>> recipes = new HashMap<>();
        private final Set<Pipes> filled = new HashSet<>();
        private final Map<Chest, Set<String>> stored = new HashMap<>();
        private final Map<Chest, List<Arm>> unloaders = new HashMap<>();
        private final Set<Works> ready = new HashSet<>();

        Connections() {
            arms.forEach(a -> {
                if (a.fromChest != null) {
                    unloaders.computeIfAbsent(a.fromChest, c -> new ArrayList<>()).add(a);
                } else if (a.fromBelt != null) {
                    takers.computeIfAbsent(a.fromBelt, t -> new ArrayList<>()).add(a);
                } else {
                    emptiers.computeIfAbsent(a.from, w -> new ArrayList<>()).add(a);
                }
            });
            works.stream().filter(w -> w.process != null).forEach(w -> recipes.put(w, Set.of(w.process.recipe())));
            networks.stream().filter(n -> n.isEndless).forEach(filled::add);
            lanes.values().stream().filter(l -> l.endlessItem != null).forEach(l -> {
                put(l, LEFT, l.endlessItem);
                if (!l.isHalfSupplied) {
                    put(l, RIGHT, l.endlessItem);
                }
            });
            for (int before = -1; before != ready.size(); ) {
                before = ready.size();
                works.stream().filter(w -> !ready.contains(w) && canStart(w)).toList().forEach(this::makes);
            }
        }

        /** The player puts the first items into a machine that makes its own ingredients. */
        private boolean canStart(Works w) {
            Set<String> made = recipes.getOrDefault(w, Set.of()).stream().flatMap(r -> r.products().stream()).map(p -> p.item()).collect(Collectors.toSet());
            return !made.isEmpty() && made.containsAll(missing(w));
        }

        private void put(BeltTile start, int startSide, String item) {
            Deque<BeltTile> tiles = new ArrayDeque<>(List.of(start));
            Deque<Integer> sides = new ArrayDeque<>(List.of(startSide));
            while (!tiles.isEmpty()) {
                BeltTile tile = tiles.pop();
                int side = sides.pop();
                if (!carried.computeIfAbsent(tile, t -> List.of(new HashSet<>(), new HashSet<>())).get(side).add(item)) {
                    continue;
                }
                takers.getOrDefault(tile, List.of()).stream().filter(a -> takes(a, item)).forEach(a -> hand(a, item));
                for (BeltTile from : exits(tile, item)) {
                    if (from.next != null) {
                        tiles.push(from.next);
                        sides.push(from.isSideLoading ? from.sideLane : side);
                    }
                }
            }
        }

        /** The tile itself, or the halves of its splitter through which the item can leave. */
        private List<BeltTile> exits(BeltTile tile, String item) {
            if (tile.split == null) {
                return List.of(tile);
            }
            Split split = tile.split;
            return split.filter == null ? List.of(split.halves) : List.of(split.halves[split.filter.equals(item) ? split.preferred : 1 - split.preferred]);
        }

        private boolean takes(Arm arm, String item) {
            return (arm.filter.isEmpty() || arm.filter.contains(item)) && (arm.to == null
                    || (arm.to.process != null ? arm.to.process.recipe().consumes(item) : dataset.recipes().stream().anyMatch(r -> arm.to.machine.canRun(r) && r.consumes(item))));
        }

        private void hand(Arm arm, String item) {
            if (arm.toBelt != null) {
                put(arm.toBelt, arm.dropLane, item);
            } else if (arm.toChest != null && arm.toChest.station != null) {
                if (stored.computeIfAbsent(arm.toChest, c -> new HashSet<>()).add(item)) {
                    unloaders.getOrDefault(arm.toChest, List.of()).forEach(a -> hand(a, item));
                    arm.toChest.outlets.stream().flatMap(o -> unloaders.getOrDefault(o.chest, List.of()).stream()).forEach(a -> hand(a, item));
                }
            } else if (arm.to != null && received.computeIfAbsent(arm.to, w -> new HashSet<>()).add(item)) {
                if (arm.to.process == null) {
                    dataset.recipes().stream().filter(r -> arm.to.machine.canRun(r) && r.consumes(item)).findFirst()
                            .ifPresent(r -> recipes.computeIfAbsent(arm.to, w -> new HashSet<>()).add(r));
                }
                if (isLaboratory(arm.to)) {
                    emptiers.getOrDefault(arm.to, List.of()).stream().filter(a -> isLaboratory(a.to) && takes(a, item)).forEach(a -> hand(a, item));
                }
            }
        }

        private void makes(Works w) {
            ready.add(w);
            w.pipesOut.values().forEach(filled::add);
            for (Recipe recipe : recipes.get(w)) {
                recipe.products().stream().map(p -> p.item()).filter(i -> !w.pipesOut.containsKey(i))
                        .forEach(item -> emptiers.getOrDefault(w, List.of()).stream().filter(a -> !(isLaboratory(w) && isLaboratory(a.to)) && takes(a, item))
                                .forEach(a -> hand(a, item)));
            }
        }

        private List<String> missing(Works w) {
            return recipes.getOrDefault(w, Set.of()).stream().flatMap(r -> r.ingredients().stream()).map(i -> i.item())
                    .filter(i -> w.pipesIn.containsKey(i) ? !filled.contains(w.pipesIn.get(i)) : !received.getOrDefault(w, Set.of()).contains(i)).distinct().sorted().toList();
        }

        List<ConnectionFault> faults() {
            List<ConnectionFault> faults = new ArrayList<>();
            longPipes.forEach(at -> faults.add(new ConnectionFault(Kind.PIPE_TOO_LONG, null, null,
                    pipes.get(at).fluid == null ? List.of() : List.of(pipes.get(at).fluid), at.x, at.y)));
            for (Works w : works.stream().filter(w -> !servedByRobots.contains(w)).toList()) {
                Set<Recipe> own = recipes.getOrDefault(w, Set.of());
                List<String> missing = missing(w);
                ConnectionFault.Kind kind = own.size() > 1 ? Kind.GETS_A_MIXTURE : own.isEmpty() ? Kind.GETS_NOTHING : missing.isEmpty() ? null : Kind.LACKS_INGREDIENTS;
                if (kind != null) {
                    faults.add(new ConnectionFault(kind, own.size() == 1 ? own.iterator().next().id() : null, w.machine.id(), missing, w.thing.left, w.thing.top));
                }
            }
            pools.forEach((name, pool) -> {
                Set<String> found = stored.getOrDefault(pool, Set.of());
                if (found.size() != 1 || pool.station.item() != null && !found.contains(pool.station.item())) {
                    faults.add(new ConnectionFault(Kind.WRONG_CARGO, null, null, Stream.concat(Stream.ofNullable(pool.station.item()), found.stream().sorted()).toList(),
                            pool.station.left(), pool.station.top()));
                }
            });
            carried.forEach((tile, sides) -> {
                for (int side : new int[]{LEFT, RIGHT}) {
                    if (sides.get(side).size() > 1) {
                        for (String item : sides.get(side)) {
                            if (!isTakenFurtherOn(tile, side, item)) {
                                faults.add(new ConnectionFault(Kind.BLOCKS_THE_BELT, null, null,
                                        Stream.concat(Stream.of(item), sides.get(side).stream().filter(i -> !i.equals(item)).sorted()).toList(), tile.at.x, tile.at.y));
                            }
                        }
                    }
                }
            });
            return faults;
        }

        private boolean isTakenFurtherOn(BeltTile start, int startSide, String item) {
            Set<List<Object>> seen = new HashSet<>();
            Deque<BeltTile> tiles = new ArrayDeque<>(List.of(start));
            Deque<Integer> sides = new ArrayDeque<>(List.of(startSide));
            while (!tiles.isEmpty()) {
                BeltTile tile = tiles.pop();
                int side = sides.pop();
                if (!seen.add(List.of(tile, side))) {
                    continue;
                }
                if (tile.isDrain || takers.getOrDefault(tile, List.of()).stream().anyMatch(a -> takes(a, item))) {
                    return true;
                }
                for (BeltTile from : exits(tile, item)) {
                    if (from.next != null) {
                        tiles.push(from.next);
                        sides.push(from.isSideLoading ? from.sideLane : side);
                    }
                }
            }
            return false;
        }
    }

    private boolean isWanted(String item) {
        return !usedPerSecond.containsKey(item) || wanted.getOrDefault(item, 0.0) >= 1;
    }

    private void step() {
        usedPerSecond.forEach((item, rate) -> wanted.merge(item, rate / STEPS_PER_SECOND, (had, more) -> Math.min(had + more, Math.max(MOST_WAITING, 2 * more))));
        for (BeltTile lane : order) {
            lane.progress += lane.tilesPerTick * TICKS_PER_STEP * SLOTS;
            if (lane.progress >= 1 - 1e-9) {
                lane.progress -= 1;
                advance(lane);
            }
        }
        works.forEach(this::work);
        arms.forEach(this::move);
        pools.values().forEach(GameSimulation::sendTrains);
        for (Pipes network : networks) {
            if (network.isDrain) {
                double taken = usedPerSecond.containsKey(network.fluid) ? Math.min(network.amount, wanted.getOrDefault(network.fluid, 0.0)) : network.amount;
                wanted.computeIfPresent(network.fluid, (f, amount) -> amount - taken);
                count(network.fluid, taken);
                network.amount -= taken;
            }
        }
    }

    private static void sendTrains(Chest pool) {
        for (Outlet to; !pool.outlets.isEmpty() && pool.items >= pool.outlets.getFirst().station.lot(); ) {
            to = pool.outlets.stream().filter(o -> o.chest.items + o.station.lot() <= o.station.room()).max(Comparator.comparingDouble(Outlet::urgency)).orElse(null);
            if (to == null) {
                return;
            }
            pool.items -= to.station.lot();
            to.chest.items += to.station.lot();
        }
    }

    private void count(String item, double amount) {
        if (isCounting) {
            delivered.merge(item, amount, Double::sum);
        }
    }

    private void advance(BeltTile lane) {
        for (int side = 0; side < 2; side++) {
            String[] slots = lane.slots[side];
            if (slots[SLOTS - 1] != null) {
                if (lane.isDrain) {
                    if (!isWanted(slots[SLOTS - 1])) {
                        continue;
                    }
                    wanted.merge(slots[SLOTS - 1], -1.0, Double::sum);
                    count(slots[SLOTS - 1], 1);
                    lane.arrived += isCounting ? 1 : 0;
                    slots[SLOTS - 1] = null;
                } else if (lane.split != null ? leaveSplitter(lane, side) : pass(lane, side, slots[SLOTS - 1])) {
                    slots[SLOTS - 1] = null;
                }
            }
            for (int i = SLOTS - 1; i > 0; i--) {
                if (slots[i] == null) {
                    slots[i] = slots[i - 1];
                    slots[i - 1] = null;
                }
            }
            if (lane.endlessItem != null && slots[0] == null) {
                slots[0] = lane.endlessItem;
                lane.entered += isCounting ? 1 : 0;
            }
        }
    }

    private static boolean pass(BeltTile lane, int side, String item) {
        BeltTile next = lane.next;
        if (next == null) {
            return false;
        }
        int target = lane.isSideLoading ? lane.sideLane : side;
        int slot = lane.isSideLoading ? 1 : 0;
        if (next.slots[target][slot] != null) {
            return false;
        }
        next.slots[target][slot] = item;
        return true;
    }

    /** When both halves hold an item but only one of them fits, they take turns unless one has priority. */
    private static boolean leaveSplitter(BeltTile half, int side) {
        Split split = half.split;
        int own = split.halves[0] == half ? 0 : 1;
        int first = split.preferredInput >= 0 ? split.preferredInput : split.inputTurn[side];
        String[] other = split.halves[1 - own].slots[side];
        if (first != own && other[SLOTS - 1] != null && passSplitter(split, side, other[SLOTS - 1])) {
            other[SLOTS - 1] = null;
            split.inputTurn[side] = own;
        }
        if (passSplitter(split, side, half.slots[side][SLOTS - 1])) {
            split.inputTurn[side] = 1 - own;
            return true;
        }
        return false;
    }

    private static boolean passSplitter(Split split, int side, String item) {
        if (split.filter != null) {
            return pass(split.halves[split.filter.equals(item) ? split.preferred : 1 - split.preferred], side, item);
        }
        int first = split.preferred >= 0 ? split.preferred : split.turn[side];
        for (int output : new int[]{first, 1 - first}) {
            if (pass(split.halves[output], side, item)) {
                split.turn[side] = 1 - output;
                return true;
            }
        }
        return false;
    }

    private void work(Works w) {
        if (w.process == null) {
            return;
        }
        double crafts = w.craftsPerSecond;
        if (w.remaining > 0) {
            w.remaining -= 1 / STEPS_PER_SECOND;
        }
        if (w.remaining <= 0 && w.remaining > -1) {
            for (Map.Entry<String, Double> product : w.production.entrySet()) {
                Pipes network = w.pipesOut.get(product.getKey());
                if (network != null) {
                    network.amount += product.getValue();
                } else if (w.process.recipe().kind() == RecipeKind.RESEARCH) {
                    count(product.getKey(), product.getValue());
                } else {
                    w.products.merge(product.getKey(), product.getValue(), Double::sum);
                }
            }
            double late = w.remaining;
            w.remaining = -1;
            if (canStart(w)) {
                start(w);
                w.remaining = 1 / crafts + late;
            }
        } else if (w.remaining <= -1 && canStart(w)) {
            start(w);
            w.remaining = 1 / crafts;
        }
    }

    /** Fast machines keep more ingredients and products, so that slow inserters do not hold them up. Measured in the game. */
    private static int craftsInAdvance(Works w) {
        return (int) Math.ceil(LEAST_SUPPLY_SECONDS * w.craftsPerSecond) + 1;
    }

    private boolean canStart(Works w) {
        for (Map.Entry<String, Double> need : w.consumption.entrySet()) {
            Pipes network = w.pipesIn.get(need.getKey());
            double available = network == null ? w.stock.getOrDefault(need.getKey(), 0.0) : network.isEndless ? 1e9 : network.amount;
            if (available < need.getValue() - 1e-9) {
                return false;
            }
        }
        for (Map.Entry<String, Double> product : w.production.entrySet()) {
            Pipes network = w.pipesOut.get(product.getKey());
            double room = Math.max(4, craftsInAdvance(w) * product.getValue());
            if (network == null ? !product.getKey().equals("rocket-part") && w.products.getOrDefault(product.getKey(), 0.0) >= room
                    : network.amount >= 1000 + 100.0 * network.tiles.size()) {
                return false;
            }
        }
        return true;
    }

    private void start(Works w) {
        w.crafts += isCounting ? 1 : 0;
        w.hasWorked = true;
        w.consumption.forEach((item, amount) -> {
            Pipes network = w.pipesIn.get(item);
            if (network == null) {
                w.stock.merge(item, -amount, Double::sum);
            } else if (!network.isEndless) {
                network.amount -= amount;
            }
        });
    }

    private void move(Arm arm) {
        if (arm.wait > 0) {
            arm.wait--;
            return;
        }
        if (!arm.isLoaded) {
            // Over a belt the hand waits until it is full, even if the machine then gets more than it asks for. From a machine it takes what is ready.
            while (arm.count < arm.hand) {
                String item = arm.fromChest != null ? takeFromChest(arm) : arm.from != null ? takeProduct(arm) : takeFromBelt(arm);
                if (item == null) {
                    break;
                }
                arm.held = item;
                arm.count++;
            }
            if (arm.count == arm.hand || arm.count > 0 && arm.fromBelt == null) {
                arm.isLoaded = true;
                arm.wait += arm.halfTurnSteps - 1;
            }
            return;
        }
        while (arm.count > 0 && drop(arm)) {
            arm.count--;
        }
        if (arm.count == 0) {
            arm.held = null;
            arm.isLoaded = false;
            arm.wait += arm.halfTurnSteps - 1;
        }
    }

    private static String takeFromChest(Arm arm) {
        if (arm.fromChest.items == 0) {
            return null;
        }
        arm.fromChest.items--;
        return arm.fromChest.station.item();
    }

    /** From a laboratory an inserter takes the packs that wait there. */
    private String takeProduct(Arm arm) {
        for (Map.Entry<String, Double> product : (isLaboratory(arm.from) && isLaboratory(arm.to) ? arm.from.stock : arm.from.products).entrySet()) {
            if (product.getValue() >= 1 - 1e-9 && (arm.filter.isEmpty() || arm.filter.contains(product.getKey()))
                    && (arm.held == null ? arm.to == null || accepts(arm.to, product.getKey()) : arm.held.equals(product.getKey()))) {
                product.setValue(product.getValue() - 1);
                if (arm.to != null) {
                    arm.to.coming.merge(product.getKey(), 1.0, Double::sum);
                }
                return product.getKey();
            }
        }
        return null;
    }

    private static boolean isLaboratory(Works w) {
        return w != null && w.process != null && w.process.recipe().kind() == RecipeKind.RESEARCH;
    }

    private String takeFromBelt(Arm arm) {
        for (String[] lane : arm.fromBelt.slots) {
            for (int i = SLOTS - 1; i >= 0; i--) {
                if (lane[i] != null && (arm.held == null ? arm.to == null || accepts(arm.to, lane[i]) : arm.held.equals(lane[i]))) {
                    String item = lane[i];
                    lane[i] = null;
                    if (arm.to != null) {
                        arm.to.coming.merge(item, 1.0, Double::sum);
                    }
                    return item;
                }
            }
        }
        return null;
    }

    private boolean accepts(Works w, String item) {
        if (w.process == null) {
            dataset.recipes().stream().filter(r -> w.machine.canRun(r) && r.consumes(item)).findFirst().ifPresent(r -> setRecipe(w, r));
            if (w.process == null) {
                return false;
            }
        }
        Double need = w.consumption.get(item);
        return need != null && w.stock.getOrDefault(item, 0.0) + w.coming.getOrDefault(item, 0.0) < Math.max(2, craftsInAdvance(w) * need);
    }

    private static boolean drop(Arm arm) {
        if (arm.to != null) {
            arm.to.coming.merge(arm.held, -1.0, Double::sum);
            arm.to.stock.merge(arm.held, 1.0, Double::sum);
            return true;
        }
        if (arm.toChest != null) {
            return arm.toChest.items < arm.toChest.room && ++arm.toChest.items > 0;
        }
        String[] lane = arm.toBelt.slots[arm.dropLane];
        for (int i = 1; i < SLOTS; i++) {
            if (lane[i] == null) {
                lane[i] = arm.held;
                return true;
            }
        }
        return false;
    }

    private static String quality(JsonNode thing) {
        return thing.hasNonNull("quality") ? thing.path("quality").asText() : null;
    }
}
