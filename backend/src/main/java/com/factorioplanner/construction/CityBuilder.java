package com.factorioplanner.construction;

import com.factorioplanner.construction.CityBlock.Ground;
import com.factorioplanner.construction.CityBlock.Haul;
import com.factorioplanner.construction.CityStop.Kind;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.logistics.LogisticsCalculator;
import com.factorioplanner.production.Compactness;
import com.factorioplanner.production.Reinforcement;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.IntStream;

/**
 * Lays a factory out as a city: square blocks of the same size with streets of tracks between them. Every block makes one
 * product, and trains carry everything from block to block. What comes from outside enters in the north, and finished products
 * leave in the south.
 */
final class CityBuilder {

    /** Sides of a block that the player can choose: three, four and five chunks. */
    static final List<Integer> SIZES = List.of(96, 128, 160);

    /**
     * Machines beyond the planned work. Chests and trains keep much more in stock than belts do, and everything that is on its
     * way has to be made first. Until the chests are full, all users of an item take as much as their machines can, and the
     * slowest one gets too little. So every maker keeps up with all its users at full speed, within these limits.
     */
    private static final double LEAST_SPARE = 0.15;
    private static final double MOST_SPARE = 0.5;
    /** More than the users take, so that their chests fill up. */
    private static final double SPARE_ABOVE_USERS = 0.05;
    /** Laboratories hold packs for many minutes in themselves and on their belts. */
    private static final double SPARE_PACKS = 0.3;
    /** So much more can arrive from outside while the city fills its chests. */
    private static final double SPARE_SUPPLY = 0.25;
    /** Tiles of a block that machines can really take, next to belts, inserters and poles. */
    private static final double MOST_COVERED = 0.75;
    /** Part of them that several kinds of machines may take together. */
    private static final double SHARED = 0.4;
    private static final double MORE_BLOCKS = 1.2;
    private static final double CAUTION = 0.9;
    private static final double MOST_EXCESS = 4;
    private static final int MOST_COPIES = 60;
    private static final double LEAST_FLOW = 1e-9;
    /** Fuel that a train burns per second on average, in pieces of coal. */
    private static final double FUEL_PER_TRAIN = 0.06;
    private static final int TRAINS_PER_FUEL_STATION = 20;
    /** From the middle of a crossing to the first pole of a street. */
    private static final int FIRST_POLE = 12;
    private static final int POLE_DISTANCE = 28;
    /** Tiles from the middle of a crossing in which a whole train has room before the crossing, and as many after it. */
    private static final int FIRST_SIGNAL = 42;
    private static final int SIGNAL_DISTANCE = 26;

    private final GameDataset dataset;
    private final RowDesigner designer;
    private final LogisticsCalculator logistics;
    private final Pole pole;
    private final int pipeReach;
    private final int size;

    /** @param size side of a block, from the middle of a street to the middle of the next one */
    CityBuilder(GameDataset dataset, RowDesigner designer, LogisticsCalculator logistics, Pole pole, int size) {
        this.dataset = dataset;
        this.designer = designer;
        this.logistics = logistics;
        this.pole = pole;
        this.pipeReach = dataset.content().pipeline().undergroundDistance();
        this.size = size;
    }

    private CityFlow flow() {
        return new CityFlow(dataset, designer.inserters(), logistics);
    }

    /** @return {@code null} when something does not fit in blocks of this size */
    CompactBuilder.Result build(BuildTask task, Reinforcement reinforcement) {
        List<CityBlock> blocks = new ArrayList<>();
        if (!task.tasks().isEmpty()) {
            Set<String> cracking = Set.copyOf(dataset.content().defaults().conversionRecipes());
            List<CityWork.Part> parts = new CityWork(withSpare(task).stream().map(t -> t.reinforced(reinforcement.ofMachines(t.process().recipe()))).toList(), task.nets(), t -> cracking.contains(t.process().recipe().id()),
                    this::hasRoom).parts();
            List<List<CityBlock>> found = parts.parallelStream().map(this::blocks).toList();
            if (found.contains(List.<CityBlock>of())) {
                return null;
            }
            found.forEach(blocks::addAll);
        }
        if (!task.laboratories().isEmpty()) {
            List<CityBlock> laboratories = laboratories(task.laboratories());
            if (laboratories.isEmpty()) {
                return null;
            }
            blocks.addAll(laboratories);
        }
        addOutside(blocks, task);
        return build(blocks, task);
    }

    /** Not for the products, see {@link PlanReader}. */
    private static List<RowTask> withSpare(BuildTask task) {
        Set<String> packs = task.laboratories().lines().stream().flatMap(l -> Stream.of(l.west(), l.east())).filter(Objects::nonNull).collect(Collectors.toSet());
        Set<String> products = task.nets().stream().filter(n -> n.isDelivered && !packs.contains(n.item)).flatMap(n -> n.producers.stream()).collect(Collectors.toSet());
        Map<String, RowTask> tasks = new LinkedHashMap<>(task.tasks());
        // From the products back to the ores: a pass settles at least one more step, and in a loop the limits do.
        for (boolean isSettled = false; !isSettled; ) {
            isSettled = true;
            for (RowTask planned : task.tasks().values()) {
                if (products.contains(planned.nodeId())) {
                    continue;
                }
                double spare = task.nets().stream().filter(n -> n.producers.contains(planned.nodeId()))
                        .mapToDouble(n -> packs.contains(n.item) ? SPARE_PACKS : demand(n, task.tasks(), tasks) - 1 + SPARE_ABOVE_USERS).max().orElse(0);
                RowTask spared = planned.withSpare(Math.clamp(spare, LEAST_SPARE, MOST_SPARE));
                if (spared.machines() > tasks.get(planned.nodeId()).machines()) {
                    tasks.put(planned.nodeId(), spared);
                    isSettled = false;
                }
            }
        }
        return List.copyOf(tasks.values());
    }

    /** How much more than planned the machines that use the item take at full speed. */
    private static double demand(ItemNet net, Map<String, RowTask> planned, Map<String, RowTask> spared) {
        double use = 0;
        double most = 0;
        for (String consumer : net.consumers) {
            RowTask user = planned.get(consumer);
            if (user != null) {
                double rate = user.process().consumption().getOrDefault(net.item, 0.0) * user.process().performance().craftsPerSecond();
                double work = user.machines() * user.utilization();
                use += rate * work;
                most += rate * Math.min(spared.get(consumer).machines(), work * (1 + MOST_SPARE));
            }
        }
        return use > 0 ? most / use : 1;
    }

    // --- blocks ----------------------------------------------------------------------------------

    /** Equal blocks that share the work, as few as possible. Empty when even many are not enough. */
    private List<CityBlock> blocks(CityWork.Part part) {
        int machines = part.tasks().stream().mapToInt(RowTask::machines).max().orElseThrow();
        for (int copies = Math.max(1, (int) (part.area() / open(part))); copies <= MOST_COPIES; ) {
            CityBlock block = design(part, copies);
            if (block != null && isGood(block)) {
                List<CityBlock> blocks = new ArrayList<>();
                IntStream.range(0, copies).forEach(i -> blocks.add(block));
                return blocks;
            }
            if (copies > machines) {
                break;
            }
            // Building a factory takes long, so one that is far too large says how many blocks to try next.
            double excess = block == null ? MORE_BLOCKS : CAUTION * Area.around(block.factory.site().entities()).tiles().count() / (open(part) / MOST_COVERED);
            copies = Math.max(copies + 1, (int) (copies * Math.min(excess, MOST_EXCESS)));
        }
        return List.of();
    }

    /** Tiles between the stations that machines can take. */
    private double open(CityWork.Part part) {
        return MOST_COVERED * (size - 2 * CityBlock.STREET) * Math.max(1, size - CityYard.height(part.brought()) - CityYard.height(part.taken()));
    }

    private boolean hasRoom(CityWork.Part part) {
        return part.brought() + part.taken() <= stationsPerBlock() && part.area() <= SHARED * open(part) && Optional.ofNullable(design(part, 1)).filter(this::isGood).isPresent();
    }

    /** With more of them there would be little room for machines. */
    private int stationsPerBlock() {
        return size / 32 + 2;
    }

    /** @return {@code null} when the machines cannot be connected */
    private CityBlock design(CityWork.Part part, int copies) {
        // More than one station for an item does not help: the block would only be more crowded.
        for (ItemNet net : part.nets()) {
            double most = Math.max(net.isSupplied ? net.supply : 0, net.isDelivered ? net.delivery : 0) / copies;
            if (net.belt == null && most > flow().capacity(net.item, null)) {
                return null;
            }
        }
        // The belts carry what the spare machines make too.
        double pace = part.pace(1 + LEAST_SPARE);
        CityWork.Part faster = part.faster(pace);
        CompactBuilder.Result factory = new CompactBuilder(designer, faster.tasks(), faster.nets(), pole, pipeReach, CompactBuilder.NARROWEST, Compactness.NORMAL, null).part(copies);
        return factory == null ? null : CityBlock.factory(factory, pace);
    }

    private boolean isGood(CityBlock block) {
        return block.hauls().allMatch(h -> h.perSecond() <= flow().capacity(h.item(), h.belt())) && block.fits(trial(block));
    }

    /** An empty block to try things out. */
    private Ground trial(CityBlock block) {
        CityFlow flow = flow();
        block.hauls().forEach(h -> flow.load(h.item(), h.perSecond()));
        BuildingSite site = new BuildingSite();
        return new Ground(site, new RailNet(site), 0, 0, size, pole, pipeReach, flow);
    }

    private List<CityBlock> laboratories(Laboratories all) {
        int most = all.tasks().stream().mapToInt(RowTask::machines).max().orElseThrow();
        for (int copies = 1; copies <= most; copies++) {
            Laboratories part = all.part(copies);
            for (int room = 0; room <= LaboratoryLayout.mostRoom(part); room++) {
                if (hasPower(laboratory(part, room))) {
                    List<CityBlock> blocks = new ArrayList<>();
                    for (int i = 0; i < copies; i++) {
                        CityBlock block = laboratory(part, room);
                        block.fits(trial(block));
                        blocks.add(block);
                    }
                    return blocks;
                }
            }
        }
        return List.of();
    }

    /** Each has a site of its own, on which it is built once. */
    private CityBlock laboratory(Laboratories part, int room) {
        int width = size - CityYard.FIRST_COLUMN - CityYard.COLUMN_PITCH * 2 * part.lines().size() - CityBlock.STREET;
        return CityBlock.laboratories(part, LaboratoryLayout.create(dataset, part, designer.inserters(), pole, width, room));
    }

    /** Whether it fits and its poles find places. */
    private boolean hasPower(CityBlock block) {
        if (!block.fits(trial(block))) {
            return false;
        }
        Ground ground = trial(block);
        block.build(ground);
        return new FieldPoles(ground.site(), pole).cover(block.consumers(ground));
    }

    // --- the world outside -----------------------------------------------------------------------

    /** Blocks where items enter and leave the city, and where the trains get their fuel. */
    private void addOutside(List<CityBlock> blocks, BuildTask task) {
        Map<String, Double> balance = new LinkedHashMap<>();
        Map<String, Belt> belts = new LinkedHashMap<>();
        for (Haul haul : blocks.stream().flatMap(CityBlock::hauls).toList()) {
            balance.merge(haul.item(), haul.kind() == Kind.LOAD ? haul.perSecond() : -haul.perSecond(), Double::sum);
            if (haul.belt() != null) {
                belts.merge(haul.item(), haul.belt(), (a, b) -> b.itemsPerSecond() > a.itemsPerSecond() ? b : a);
            }
        }
        Set<String> ores = task.nets().stream().filter(n -> n.isOre).map(n -> n.item).collect(Collectors.toSet());
        Set<String> supplied = task.nets().stream().filter(n -> n.isSupplied).map(n -> n.item).collect(Collectors.toSet());
        Set<String> made = blocks.stream().flatMap(b -> b.taken.stream()).map(Haul::item).collect(Collectors.toSet());
        Set<String> used = blocks.stream().flatMap(b -> b.brought.stream()).map(Haul::item).collect(Collectors.toSet());
        List<Haul> arriving = new ArrayList<>();
        List<Haul> leaving = new ArrayList<>();
        balance.forEach((item, perSecond) -> {
            boolean isArriving = used.contains(item) && (!made.contains(item) || supplied.contains(item) && perSecond < -LEAST_FLOW);
            boolean isLeaving = made.contains(item) && !isArriving && (!used.contains(item) || isDelivered(task, item));
            if (!isArriving && !isLeaving) {
                return;
            }
            Belt belt = belts.get(item);
            double most = flow().capacity(item, belt);
            if (belt != null && isArriving && ores.contains(item)) {
                most = Math.min(most, belt.itemsPerSecond() * ItemNet.ORE_SHARE);
            }
            double rate = Math.max(LEAST_FLOW, Math.abs(perSecond));
            double reserve = task.nets().stream().filter(n -> n.item.equals(item)).mapToDouble(n -> n.reserve).max().orElse(1);
            int stations = Math.max(1, (int) Math.ceil(rate * (isArriving ? 1 + SPARE_SUPPLY : 1) * reserve / most - 1e-6));
            for (int i = 0; i < stations; i++) {
                (isArriving ? arriving : leaving).add(new Haul(isArriving ? Kind.LOAD : Kind.UNLOAD, item, rate / stations, belt, null));
            }
        });
        long trains = CityFlow.TRAINS * (arriving.size() + blocks.stream().mapToLong(b -> b.taken.size()).sum());
        int fuelStations = (int) Math.ceilDiv(trains, TRAINS_PER_FUEL_STATION);
        // Every block gets some of the stations for fuel, so that the trains do not all meet in one place.
        int blocksOfStations = Math.ceilDiv(arriving.size() + fuelStations, CityYard.mostStations(size));
        List<List<Haul>> arrivals = shared(arriving, blocksOfStations);
        for (int i = 0; i < fuelStations; i++) {
            arrivals.stream().min(Comparator.comparingInt(List::size)).orElseThrow()
                    .add(new Haul(Kind.FUEL, flow().fuel(), trains * FUEL_PER_TRAIN / fuelStations, logistics.defaultBelt(), null));
        }
        arrivals.forEach(hauls -> blocks.add(CityBlock.arrival(hauls)));
        shared(leaving, Math.ceilDiv(leaving.size(), CityYard.mostStations(size))).forEach(hauls -> blocks.add(CityBlock.departure(hauls)));
    }

    private static boolean isDelivered(BuildTask task, String item) {
        return task.nets().stream().anyMatch(n -> n.item.equals(item) && n.isDelivered) && task.laboratories().lines().stream().noneMatch(l -> l.carries(item));
    }

    /** The same number of stations for every block, in their order. */
    private static List<List<Haul>> shared(List<Haul> hauls, int blocks) {
        List<List<Haul>> shares = new ArrayList<>();
        for (int i = 0; i < blocks; i++) {
            shares.add(new ArrayList<>(hauls.subList(hauls.size() * i / blocks, hauls.size() * (i + 1) / blocks)));
        }
        return shares;
    }

    // --- the city --------------------------------------------------------------------------------

    private CompactBuilder.Result build(List<CityBlock> blocks, BuildTask task) {
        CityMap map = CityMap.arrange(blocks);
        CityFlow flow = flow();
        blocks.stream().flatMap(CityBlock::hauls).filter(h -> h.kind() != Kind.FUEL).forEach(flow::plan);
        BuildingSite site = new BuildingSite();
        RailNet rails = new RailNet(site);
        List<Port> ports = new ArrayList<>();
        List<PlacedEntity> dark = new ArrayList<>();
        for (int row = 0; row < map.rows(); row++) {
            for (int column = 0; column < map.columns(); column++) {
                CityBlock block = map.at(column, row);
                if (block == null) {
                    continue;
                }
                Ground ground = new Ground(site, rails, column * size, row * size, size, pole, pipeReach, flow);
                block.build(ground);
                dark.addAll(block.consumers(ground));
                addPorts(ports, block, ground);
            }
        }
        layStreets(site, rails, map);
        if (!new FieldPoles(site, pole).cover(dark) || !new CityPower(pole).connect(site)) {
            return null;
        }
        Set<String> scarce = blocks.stream().map(b -> b.factory).filter(Objects::nonNull).flatMap(f -> f.scarce().stream()).map(n -> n.item).collect(Collectors.toCollection(HashSet::new));
        return new CompactBuilder.Result(site, ports, blocks.stream().flatMap(b -> b.stations().stream()).toList(),
                task.nets().stream().filter(n -> scarce.contains(n.item)).collect(Collectors.toSet()));
    }

    private void addPorts(List<Port> ports, CityBlock block, Ground ground) {
        boolean isArrival = block.use == CityBlock.Use.ARRIVAL;
        if (!isArrival && block.use != CityBlock.Use.DEPARTURE) {
            return;
        }
        List<Haul> hauls = block.hauls().toList();
        for (int i = 0; i < hauls.size(); i++) {
            Tile end = ground.frame(!isArrival).place(CityBlock.outside(i, hauls.size(), size));
            ports.add(new Port(hauls.get(i).item(), isArrival, hauls.get(i).perSecond(), end.x(), end.y()));
        }
    }

    // --- streets ---------------------------------------------------------------------------------

    private void layStreets(BuildingSite site, RailNet rails, CityMap map) {
        for (int row = 0; row <= map.rows(); row++) {
            for (int column = 0; column <= map.columns(); column++) {
                int x = column * size;
                int y = row * size;
                rails.crossing(x, y, new boolean[]{row > 0, column < map.columns(), row < map.rows(), column > 0});
                if (column < map.columns()) {
                    street(site, rails, x, y, Direction.EAST);
                    signals(site, rails, new Tile(x + size, y), Direction.EAST, 0, 0);
                    signals(site, rails, new Tile(x, y), Direction.WEST, 0, 0);
                }
                if (row < map.rows()) {
                    street(site, rails, x, y, Direction.SOUTH);
                    CityBlock west = column == 0 ? null : map.at(column - 1, row);
                    CityBlock east = column == map.columns() ? null : map.at(column, row);
                    signals(site, rails, new Tile(x, y + size), Direction.SOUTH, west == null ? 0 : west.atSouth().size(), west == null ? 0 : west.atNorth().size());
                    signals(site, rails, new Tile(x, y), Direction.NORTH, east == null ? 0 : east.atNorth().size(), east == null ? 0 : east.atSouth().size());
                }
            }
        }
    }

    /**
     * Signals between two crossings, so that several trains can drive on a street. A train that waits at one of them never
     * reaches back into a crossing. Where tracks to stations leave the street or join it, there is only room for a signal
     * before each of them.
     *
     * @param crossing the one that the trains drive to
     * @param leaving  how many tracks to stations leave the street
     * @param joining  how many come from other stations
     */
    private void signals(BuildingSite site, RailNet rails, Tile crossing, Direction heading, int leaving, int joining) {
        List<Integer> places = new ArrayList<>();
        for (int i = 0; i < leaving; i++) {
            places.add(CityYard.track(i) + RailShape.TURN);
        }
        for (int i = 0; i < joining; i++) {
            places.add(size - CityYard.track(i) - RailShape.TURN);
        }
        int nearest = Math.max(FIRST_SIGNAL, leaving == 0 ? 0 : CityYard.track(leaving - 1) + RailShape.TURN + SIGNAL_DISTANCE);
        int farthest = Math.min(size - FIRST_SIGNAL, joining == 0 ? size : size - CityYard.track(joining - 1) - RailShape.TURN - SIGNAL_DISTANCE);
        for (int distance = nearest; distance <= farthest; distance += SIGNAL_DISTANCE) {
            places.add(distance);
        }
        Direction right = heading.turned(1);
        for (int distance : places) {
            Tile place = CityLine.step(new Tile(crossing.x() + RailNet.LANE * right.dx, crossing.y() + RailNet.LANE * right.dy), heading, -distance);
            if (distance >= FIRST_SIGNAL && distance <= size - FIRST_SIGNAL && rails.hasRoomForSignal(place.x(), place.y(), heading)) {
                rails.signal(null, false, place.x(), place.y(), heading);
            }
        }
    }

    /** From one crossing to the next one. */
    private void street(BuildingSite site, RailNet rails, int x, int y, Direction direction) {
        for (Direction heading : new Direction[]{direction, direction.opposite()}) {
            Direction right = heading.turned(1);
            Tile lane = new Tile(x + RailNet.LANE * right.dx, y + RailNet.LANE * right.dy);
            int sign = heading == direction ? 1 : -1;
            rails.track(lane, heading, Math.min(sign * RailNet.CROSSING, sign * (size - RailNet.CROSSING)), Math.max(sign * RailNet.CROSSING, sign * (size - RailNet.CROSSING)));
        }
        int spans = Math.ceilDiv(size - 2 * FIRST_POLE, POLE_DISTANCE);
        for (int i = 0; i <= spans; i++) {
            int along = FIRST_POLE + (size - 2 * FIRST_POLE) * i / spans;
            for (int step : new int[]{0, 1, -1, 2, -2}) {
                PlacedEntity large = new PlacedEntity(PowerGrid.RELAY, x + direction.dx * (along + step) - 1, y + direction.dy * (along + step) - 1, 2, 2, Direction.NORTH,
                        new PlacedEntity.PoleKind(null));
                if (large.tiles().stream().allMatch(site::isFree)) {
                    site.add(large);
                    break;
                }
            }
        }
    }
}
