package com.factorioplanner.construction;

import com.factorioplanner.construction.CityBlock.Ground;
import com.factorioplanner.construction.CityBlock.Haul;
import com.factorioplanner.construction.CityStop.Kind;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.logistics.LogisticsCalculator;
import com.factorioplanner.production.Compactness;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Lays a factory out as a city: square blocks of the same size with streets of tracks between them. Every block makes one
 * product, and trains carry everything from block to block. What comes from outside enters in the north, and finished products
 * leave in the south.
 */
final class CityBuilder {

    /** Sides of a block that the player can choose: three, four and five chunks. */
    static final List<Integer> SIZES = List.of(96, 128, 160);

    private static final int[] WIDTHS = {CompactBuilder.NARROWEST, 30, 48};
    /** Tiles of a block that machines can really take, next to belts, inserters and poles. */
    private static final double MOST_COVERED = 0.75;
    private static final double MORE_BLOCKS = 1.2;
    private static final int MOST_COPIES = 60;
    private static final double LEAST_FLOW = 1e-9;
    /** Fuel that a train burns per second on average, in pieces of coal. */
    private static final double FUEL_PER_TRAIN = 0.06;
    private static final int TRAINS_PER_FUEL_STATION = 30;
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
    CompactBuilder.Result build(BuildTask task, List<String> packs) {
        List<CityBlock> blocks = new ArrayList<>();
        if (!task.tasks().isEmpty()) {
            Set<String> cracking = Set.copyOf(dataset.content().defaults().conversionRecipes());
            List<CityWork.Part> parts = new CityWork(task.tasks().values(), task.nets(), packs, t -> cracking.contains(t.process().recipe().id())).parts();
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

    // --- blocks ----------------------------------------------------------------------------------

    /** Equal blocks that share the work, as few as possible. Empty when even many are not enough. */
    private List<CityBlock> blocks(CityWork.Part part) {
        double area = part.tasks().stream().mapToDouble(t -> (double) t.machines() * t.width() * t.height()).sum();
        int inside = size - 2 * CityBlock.STREET;
        double open = MOST_COVERED * inside * Math.max(1, size - CityYard.height(part.stations() - 1) - CityYard.height(1));
        int machines = part.tasks().stream().mapToInt(RowTask::machines).max().orElseThrow();
        for (int copies = Math.max(1, (int) (area / open)); copies <= MOST_COPIES; copies = Math.max(copies + 1, (int) (copies * MORE_BLOCKS))) {
            CityBlock block = block(part, copies);
            if (block != null) {
                List<CityBlock> blocks = new ArrayList<>();
                IntStream.range(0, copies).forEach(i -> blocks.add(block));
                return blocks;
            }
            if (copies > machines) {
                break;
            }
        }
        return List.of();
    }

    private CityBlock block(CityWork.Part part, int copies) {
        // More than one station for an item does not help: the block would only be more crowded.
        for (ItemNet net : part.nets()) {
            double most = Math.max(net.isSupplied ? net.supply : 0, net.isDelivered ? net.delivery : 0) / copies;
            if (net.belt == null && most > flow().capacity(net.item, null)) {
                return null;
            }
        }
        for (int width : WIDTHS) {
            CompactBuilder.Result factory = new CompactBuilder(designer, part.tasks(), part.nets(), pole, pipeReach, width, Compactness.NORMAL, null).part(copies);
            if (factory == null) {
                continue;
            }
            CityBlock block = CityBlock.factory(factory);
            if (block.hauls().anyMatch(h -> h.perSecond() > flow().capacity(h.item(), h.belt()))) {
                return null;
            }
            if (block.fits(trial(block))) {
                return block;
            }
        }
        return null;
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
        int width = size - CityYard.column(2 * part.lines().size()) - CityBlock.STREET;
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
            int stations = Math.max(1, (int) Math.ceil(rate / most - 1e-6));
            for (int i = 0; i < stations; i++) {
                (isArriving ? arriving : leaving).add(new Haul(isArriving ? Kind.LOAD : Kind.UNLOAD, item, rate / stations, belt, null));
            }
        });
        long trains = CityFlow.TRAINS * (arriving.size() + blocks.stream().mapToLong(b -> b.taken.size()).sum());
        int fuelStations = (int) Math.ceilDiv(trains, TRAINS_PER_FUEL_STATION);
        for (int i = 0; i < fuelStations; i++) {
            arriving.add(new Haul(Kind.FUEL, flow().fuel(), trains * FUEL_PER_TRAIN / fuelStations, logistics.defaultBelt(), null));
        }
        shared(arriving).forEach(hauls -> blocks.add(CityBlock.arrival(hauls)));
        shared(leaving).forEach(hauls -> blocks.add(CityBlock.departure(hauls)));
    }

    private static boolean isDelivered(BuildTask task, String item) {
        return task.nets().stream().anyMatch(n -> n.item.equals(item) && n.isDelivered) && task.laboratories().lines().stream().noneMatch(l -> l.carries(item));
    }

    private List<List<Haul>> shared(List<Haul> hauls) {
        int most = CityYard.mostStations(size);
        List<List<Haul>> shares = new ArrayList<>();
        for (int i = 0; i < hauls.size(); i += most) {
            shares.add(hauls.subList(i, Math.min(hauls.size(), i + most)));
        }
        return shares;
    }

    // --- the city --------------------------------------------------------------------------------

    private CompactBuilder.Result build(List<CityBlock> blocks, BuildTask task) {
        CityMap map = CityMap.arrange(blocks);
        CityFlow flow = flow();
        blocks.stream().flatMap(CityBlock::hauls).filter(h -> h.kind() == Kind.LOAD).forEach(h -> flow.load(h.item(), h.perSecond()));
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
            Tile end = ground.frame(isArrival).place(new Tile(CityYard.column(i), size + CityBlock.OUTSIDE));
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
                    signals(site, rails, new Tile(x, y + size), Direction.SOUTH, west == null ? 0 : west.taken.size(), west == null ? 0 : west.brought.size());
                    signals(site, rails, new Tile(x, y), Direction.NORTH, east == null ? 0 : east.brought.size(), east == null ? 0 : east.taken.size());
                }
            }
        }
    }

    /**
     * Signals between two crossings, so that several trains can drive on a street. They stand after the tracks that join the
     * street and before those that leave it, and a train that waits at one of them never reaches back into a crossing.
     *
     * @param crossing the one that the trains drive to
     * @param leaving  how many tracks to stations leave the street
     * @param joining  how many come from other stations
     */
    private void signals(BuildingSite site, RailNet rails, Tile crossing, Direction heading, int leaving, int joining) {
        Direction right = heading.turned(1);
        int nearest = Math.max(FIRST_SIGNAL, leaving == 0 ? 0 : CityYard.track(leaving - 1) + RailShape.TURN + 3);
        int farthest = Math.min(size - FIRST_SIGNAL, joining == 0 ? size : size - CityYard.track(joining - 1) - RailShape.TURN - 3);
        for (int distance = nearest; distance <= farthest; distance += SIGNAL_DISTANCE) {
            Tile place = CityLine.step(new Tile(crossing.x() + RailNet.LANE * right.dx, crossing.y() + RailNet.LANE * right.dy), heading, -distance);
            if (rails.hasRoomForSignal(place.x(), place.y(), heading)) {
                rails.signal(null, false, place.x(), place.y(), heading);
            } else {
                distance += 2 - SIGNAL_DISTANCE;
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
