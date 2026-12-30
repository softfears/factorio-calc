package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.logistics.Belt;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * Builds a main bus: parallel belts from north to south, and beside them, on one edge or on both, areas of machines that
 * take what they need and give back what they make.
 *
 * <p>Branches always leave the belt of an item that is nearest to the area. After each of them a row of splitters moves
 * items outwards from belt to belt, so that the nearest one is full again. Every branch has a row of its own above its
 * area, the branch to the farthest entrance first, so they never cross each other. Below the area the outputs go back
 * the same way.
 */
final class BusBuilder {

    private static final int LARGEST_DELAY = 400;
    /** Columns beside the bus in which the two sides of a belt are evened out. */
    private static final int BALANCER_WIDTH = 6;
    /** Leaves less than a fiftieth of the difference between three belts. */
    private static final int ROWS_FOR_THREE = 6;
    /** What gets through where two belts enter a third one from its sides. In the game it was four fifths. */
    static final double JUNCTION_SHARE = 0.75;
    /** What surely fits on one side of a belt. */
    private static final double SIDE_SHARE = 0.35;
    /**
     * What one belt surely carries when several areas share it. The last output only finds gaps between the items of the
     * others, and areas do not empty both sides of a belt quite alike.
     */
    private static final double SHARED_BELT = 0.85;
    /**
     * Part of an item from which on its user can wait. Less than that goes first: science packs are used up in equal numbers, so a
     * cheap one that gets nothing, such as the automation science pack, holds up the laboratories as much as an expensive one.
     */
    private static final double SMALL_SHARE = 0.1;
    /**
     * Part of an item that such a user may take at full speed and still go first. A single machine that makes two pumps per minute can make
     * twenty. Until the belt to their chest is full it would take all engine units that robots, and so the utility science pack, wait for.
     */
    private static final double MOST_OF_SMALL = 0.2;
    /**
     * Part of what is left on a belt below which a branch gets a quarter of it instead of half. Half would starve the areas behind it
     * until the machines and belts of the branch are full, which takes most of an hour for slow products such as engine units.
     */
    private static final double QUARTER_SHARE = 0.3;
    /** Rows in which a branch looks for the place that three splitters need. */
    private static final int QUARTER_DELAY = 12;
    /** Where two branches become one belt. */
    private static final int MEETING_POSITION = 1;
    /** Free rows between two bands of a loose factory. The wiki finds six to ten tiles between two builds fitting. */
    private static final int SPACE_BETWEEN_BANDS = 8;
    /** Free columns between two areas of a band. */
    private static final int AISLE = 1;

    private final boolean isLoose;
    private final boolean isDense;
    private final Pole pole;
    private final int pipeReach;
    /** What travels on the bus. */
    private final List<ItemNet> shared;
    private final List<ItemNet> plannedNets;

    private final BuildingSite site = new BuildingSite();
    private final BusRows rows;
    private final Map<ItemNet, BusItem> items = new LinkedHashMap<>();
    private final Set<ItemNet> scarce = new HashSet<>();
    private final List<BuildWarnings.Station> stations = new ArrayList<>();
    /** Last row that the bus uses so far. */
    private int lastRow;

    /**
     * @param plannedNets streams of the whole factory
     * @param isLoose     whether every output of an area gets a belt of its own, groups of belts stay small and areas far apart
     * @param isDense     whether two branches to one entrance leave the bus right after each other
     */
    BusBuilder(List<ItemNet> shared, List<ItemNet> plannedNets, boolean isLoose, boolean isDense, Pole pole, int pipeReach) {
        this.shared = shared;
        this.plannedNets = plannedNets;
        this.isLoose = isLoose;
        this.isDense = isDense;
        this.pole = pole;
        this.pipeReach = pipeReach;
        this.rows = new BusRows(site, pipeReach);
    }

    /** @return {@code null} when something cannot be connected to electricity */
    CompactBuilder.Result build(List<BusSchedule.Band> bands) {
        readItems(bands.stream().flatMap(b -> b.modules().stream()).toList());
        BusColumns.assign(List.copyOf(items.values()), isLoose ? 1 : dive());
        for (BusItem item : items.values()) {
            for (int i = 0; i < item.suppliedLanes; i++) {
                item.lanes.add(rows.start(item.net.belt, item.columns[item.firstLane() + i], 0));
            }
            if (item.isFluid()) {
                rows.reserve(item.columns[0], item.net.isSupplied ? 0 : Integer.MAX_VALUE);
                if (item.net.isSupplied) {
                    item.knots.add(0);
                }
            }
        }
        items.values().stream().filter(i -> !i.isFluid() && i.joinsLeft == 0).forEach(i -> {
            balance(i, 1);
            keepBelt(i);
        });
        int westernmost = items.values().stream().flatMapToInt(i -> Arrays.stream(i.columns)).min().orElse(0);
        BusEdge west = new BusEdge(false, westernmost - BusColumns.GAP - 1);
        BusEdge east = new BusEdge(true, 0);
        int westernRow = 2;
        int easternRow = 2;
        for (BusSchedule.Band band : bands) {
            if (band.isEast()) {
                easternRow = place(band, east, easternRow);
            } else {
                westernRow = place(band, west, westernRow);
            }
        }
        return finish();
    }

    /** Tiles that every belt of the factory can pass below at once. */
    private int dive() {
        return shared.stream().filter(n -> n.belt != null).mapToInt(n -> n.belt.undergroundDistance() - 1).min().orElse(BusColumns.GROUP);
    }

    // --- areas -----------------------------------------------------------------------------------

    private void readItems(List<BusModule> modules) {
        for (ItemNet net : shared) {
            BusItem item = new BusItem(net);
            item.demand = net.delivery + modules.stream().filter(m -> m.touches(net) && m.uses(net)).flatMap(m -> m.ports(true).stream())
                    .filter(p -> p.itemId().equals(net.item)).mapToDouble(Port::perSecond).sum();
            item.wholeDemand = item.demand;
            item.firstModule = net.isSupplied ? -1 : Integer.MAX_VALUE;
            item.lastModule = net.isDelivered ? Integer.MAX_VALUE : -1;
            for (int i = 0; i < modules.size(); i++) {
                BusModule module = modules.get(i);
                if (!module.touches(net)) {
                    continue;
                }
                int inputs = (int) module.ports(true).stream().filter(p -> p.itemId().equals(net.item) && module.uses(net)).count();
                int outputs = (int) module.ports(false).stream().filter(p -> p.itemId().equals(net.item) && module.makes(net)).count();
                item.tapsLeft += inputs;
                item.uses += inputs + outputs;
                item.joinsLeft += outputs;
                if (inputs + outputs > 0) {
                    item.firstModule = Math.min(item.firstModule, i);
                    item.lastModule = Math.max(item.lastModule, i);
                }
            }
            if (item.uses == 0 && !(net.isSupplied && net.isDelivered)) {
                continue;
            }
            if (item.isFluid()) {
                item.columns = new int[1];
            } else {
                item.suppliedLanes = net.isSupplied ? suppliedLanes(net, modules) : 0;
                item.tapsLeft += (int) modules.stream().filter(m -> m.touches(net) && m.uses(net)).flatMap(m -> m.ports(true).stream())
                        .filter(p -> p.itemId().equals(net.item) && isDouble(p, item)).count();
                item.isEvenedOut = item.tapsLeft > 0 || net.delivery > item.usableBelt() / 2;
                planLanes(item, modules);
            }
            items.put(net, item);
        }
    }

    /** So many that all machines can start at once. Until their belts are full, none of them stops, and the last ones would get nothing. */
    private static int suppliedLanes(ItemNet net, List<BusModule> modules) {
        double rush = modules.stream().filter(m -> m.touches(net) && m.uses(net)).mapToDouble(m -> m.rush(net, false)).average().orElse(1);
        return Math.max(1, (int) Math.ceil(net.supply * rush / (net.beltRate() * SHARED_BELT) - 1e-3));
    }

    /** Decides which belt of the bus each output of an area goes to. */
    private void planLanes(BusItem item, List<BusModule> modules) {
        double belt = item.net.belt.itemsPerSecond();
        List<Double> loads = new ArrayList<>();
        for (BusModule module : modules) {
            if (!module.touches(item.net) || !module.makes(item.net)) {
                continue;
            }
            double rush = module.rush(item.net, true);
            for (Port port : module.ports(false)) {
                if (!port.itemId().equals(item.net.item)) {
                    continue;
                }
                // Only what is on both sides of a belt can share it.
                double load = !isLoose && item.isEvenedOut && port.perSecond() <= belt * JUNCTION_SHARE ? Math.min(belt, port.perSecond() * rush * item.net.reserve) : belt;
                int lane = IntStream.range(0, loads.size()).filter(i -> loads.get(i) + load <= belt * SHARED_BELT).findFirst().orElse(loads.size());
                if (lane == loads.size()) {
                    loads.add(load);
                } else {
                    loads.set(lane, loads.get(lane) + load);
                }
                item.laneOf.computeIfAbsent(module, m -> new HashMap<>()).put(port, lane);
                // Makers that could give more often wait for something themselves.
                item.shares.bring(port.perSecond() * Math.min(rush, 1 + RowTask.SPARE));
            }
        }
        int lanes = item.suppliedLanes + loads.size();
        boolean isSmall = item.tapsLeft > 0 && lanes > 1 && item.net.delivery <= item.wholeDemand * SMALL_SHARE;
        item.keepsBelt = item.net.isDelivered && item.net.beltsAtEnd <= 1 && item.net.delivery <= belt * SIDE_SHARE
                && (isSmall || modules.stream().filter(m -> m.touches(item.net) && m.uses(item.net)).count() > 1 && !isMadeFromPlates(item.net, modules));
        item.isCostly = !item.net.isSupplied && !isMadeFromPlates(item.net, modules);
        item.columns = new int[Math.max(lanes, item.net.beltsAtEnd) + item.firstLane()];
        item.shares.bring(belt * item.suppliedLanes);
    }

    /**
     * Whether the item comes from outside or its makers need nothing but plates, as gears do. Costlier ones, such as advanced circuits,
     * run short sooner. When what stands at the end of the bus then took its share from the belt with the branches, nothing would be
     * left for the last area, while the one before it fills its belts with a product that is useless without the other.
     */
    private boolean isMadeFromPlates(ItemNet net, List<BusModule> modules) {
        return modules.stream().filter(m -> m.touches(net) && m.makes(net)).allMatch(m -> m.isSmelting()
                || shared.stream().filter(n -> m.touches(n) && m.uses(n))
                .allMatch(n -> n.isSupplied || modules.stream().anyMatch(f -> f.isSmelting() && f.touches(n) && f.makes(n))));
    }

    private BusItem item(Gate gate) {
        return item(gate.module, gate.port);
    }

    private BusItem item(BusModule module, Port port) {
        return items.values().stream().filter(i -> i.net.item.equals(port.itemId()) && module.touches(i.net)
                && (port.isInput() ? module.uses(i.net) : module.makes(i.net))).findFirst().orElseThrow();
    }

    /**
     * An input or output of an area.
     *
     * @param position place in the band, counted from the bus
     */
    private record Gate(BusModule module, Port port, int position) {
    }

    /**
     * Areas that stand one behind another, the first one at the bus, with branches that lead to them.
     *
     * @param shifts  how far each area moves away from the bus
     * @param entries row in which the branch to each input leaves the bus
     * @param top     first row that the inputs can begin in
     */
    private record Site(List<BusModule> band, BusEdge edge, Map<BusModule, Integer> shifts, List<Gate> gates, int[] entries, int top) {

        List<Gate> inputs() {
            return gates.stream().filter(g -> g.port.isInput()).toList();
        }
    }

    /** Builds the branches from the bus to the areas. */
    private Site connect(List<BusModule> band, BusEdge edge, int freeRow) {
        // On the western edge positions run against the columns, but the areas themselves are not mirrored.
        BusEdge inside = new BusEdge(edge.isEast(), 0);
        Map<BusModule, Integer> shifts = new LinkedHashMap<>();
        List<Gate> gates = new ArrayList<>();
        int nearest = 1;
        for (BusModule module : band) {
            int shift = nearest - module.first(inside);
            for (Port port : module.result.ports()) {
                shift = Math.max(shift, firstPosition(module, port) - inside.column(port.x()));
            }
            shifts.put(module, shift);
            for (Port port : module.result.ports()) {
                gates.add(new Gate(module, port, inside.column(port.x()) + shift));
            }
            nearest = shift + module.last(inside) + 1 + AISLE;
        }
        gates.sort(Comparator.comparingInt(Gate::position));
        List<Gate> inputs = gates.stream().filter(g -> g.port.isInput()).toList();
        int[] entries = new int[inputs.size()];
        int row = inputs.stream().mapToInt(g -> item(g).madeRow).reduce(freeRow, Math::max);
        for (int i = inputs.size() - 1; i >= 0; i--) {
            BusItem item = item(inputs.get(i));
            Port port = inputs.get(i).port;
            item.demand -= port.perSecond();
            if (isDouble(port, item)) {
                entries[i] = tapTwice(item, edge, inputs.get(i), row);
                row = entries[i] + 2;
            } else {
                boolean isFromSide = isFromSide(port, item);
                int firstRow = isFromSide ? row + 1 : row;
                entries[i] = needsQuarter(item, inputs.get(i)) ? tapQuarter(item, edge, inputs.get(i), firstRow) : -1;
                if (entries[i] < 0) {
                    entries[i] = tap(item, edge, inputs.get(i), inputs.get(i).position, port.perSecond(),
                            item.isFluid() ? null : priority(item, edge, port.perSecond(), inputs.get(i)), firstRow, true);
                }
                if (isFromSide) {
                    site.beltTile(item.net.belt, new Tile(edge.column(inputs.get(i).position), entries[i] - 1), Direction.SOUTH);
                }
                row = entries[i] + 1;
            }
        }
        return new Site(band, edge, shifts, gates, entries, row);
    }

    /** @return first row below everything that belongs to the band */
    private int place(BusSchedule.Band modules, BusEdge edge, int freeRow) {
        Site place = connect(modules.modules(), edge, freeRow);
        List<BusModule> band = place.band;
        List<Gate> inputs = place.inputs();
        int[] entries = place.entries;
        // First row of the inputs of each area.
        Map<BusModule, Integer> tops = new HashMap<>();
        for (BusModule module : band) {
            // Poles may stand above the entrance, where the branches run.
            int top = place.top + module.rowsAboveInputs();
            // A single tile between two corners would connect neighbouring pipes.
            while (isTooClose(module, inputs, entries, top)) {
                top++;
            }
            tops.put(module, top);
        }
        for (int i = 0; i < entries.length; i++) {
            descend(item(inputs.get(i)), edge.column(inputs.get(i).position), entries[i], tops.get(inputs.get(i).module));
        }
        int row = 0;
        for (BusModule module : band) {
            int right = edge.column(place.shifts.get(module));
            int down = tops.get(module) - module.firstRow();
            for (PlacedEntity e : module.result.site().entities()) {
                site.add(new PlacedEntity(e.name(), e.left() + right, e.top() + down, e.width(), e.height(), e.direction(), e.details()));
                // Belts from areas farther away pass below this one.
                row = Math.max(row, module == band.getLast() ? 0 : e.top() + down + e.height());
            }
        }
        for (Gate gate : place.gates) {
            if (!gate.port.isInput()) {
                int exit = gate.port.y() + tops.get(gate.module) - gate.module.firstRow();
                row = join(item(gate), gate, edge, exit, Math.max(row, exit + 1));
            }
        }
        for (BusModule module : band) {
            stations.addAll(module.result.stations());
            for (ItemNet net : module.result.scarce()) {
                plannedNets.stream().filter(n -> n.item.equals(net.item)).forEach(scarce::add);
            }
        }
        for (BusItem item : items.values()) {
            if (!item.isFluid() && band.stream().anyMatch(m -> m.makes(item.net)) && item.joinsLeft == 0 && item.tapsLeft > 0) {
                balance(item, item.readyRow);
                keepBelt(item);
                gather(item, edge, item.readyRow);
            }
        }
        int bottom = site.entities().stream().filter(e -> edge.position(e) >= 0).mapToInt(e -> e.top() + e.height()).max().orElse(0);
        return Math.max(row, bottom) + (isLoose ? SPACE_BETWEEN_BANDS : 0);
    }

    private boolean isTooClose(BusModule module, List<Gate> inputs, int[] entries, int top) {
        for (int i = 0; i < entries.length; i++) {
            if (inputs.get(i).module == module && item(inputs.get(i)).isFluid() && top - entries[i] == 2) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether an entrance gets two branches. Machines often empty one side of a belt only. A single branch would then
     * take everything from one side of the bus, while the other side stands. Two branches that meet head-on on one belt
     * take from both sides alike and fill both. One that needs more than a junction lets through uses both sides anyway.
     */
    private static boolean isDouble(Port port, BusItem item) {
        double belt = item.net.belt == null ? 0 : item.net.belt.itemsPerSecond();
        return port.perSecond() > belt * SIDE_SHARE && port.perSecond() <= belt * JUNCTION_SHARE;
    }

    /** Whether a branch enters its belt from the side. It then takes from both sides of the bus, but fills only one of its own. */
    private static boolean isFromSide(Port port, BusItem item) {
        return !item.isFluid() && port.perSecond() <= item.net.belt.itemsPerSecond() * SIDE_SHARE;
    }

    /** Nearest place to the bus that leaves room for what stands between it and this end of the area. */
    private int firstPosition(BusModule module, Port port) {
        return isEvenedOut(module, port) ? BALANCER_WIDTH : port.isInput() && isDouble(port, item(module, port)) ? MEETING_POSITION + 1 : MEETING_POSITION;
    }

    /**
     * Machines often put everything on one side of a belt, which then has to be divided. A belt that carries more than
     * the junction lets through uses both sides anyway.
     */
    private boolean isEvenedOut(BusModule module, Port port) {
        BusItem item = item(module, port);
        return !port.isInput() && item.isEvenedOut && port.perSecond() <= item.net.belt.itemsPerSecond() * JUNCTION_SHARE;
    }

    // --- branches --------------------------------------------------------------------------------

    /**
     * Two branches that enter one belt from both sides, each on its own lane.
     *
     * <p>In a dense factory the outermost belt is not filled up between them. Together they never need more than it brings,
     * so the second one only has to go first.
     *
     * @return row in which the common belt reaches the position
     */
    private int tapTwice(BusItem item, BusEdge edge, Gate gate, int firstRow) {
        Belt belt = item.net.belt;
        double half = gate.port.perSecond() / 2;
        int first = tap(item, edge, gate, MEETING_POSITION, half, priority(item, edge, half, gate), firstRow, !isDense);
        int second = tap(item, edge, gate, MEETING_POSITION, half, priority(item, edge, isDense ? Double.MAX_VALUE : half, gate), first + 2, true);
        for (int row = first; row < second - 1; row++) {
            site.beltTile(belt, new Tile(edge.column(MEETING_POSITION), row), Direction.SOUTH);
        }
        site.beltTile(belt, new Tile(edge.column(MEETING_POSITION), second), Direction.NORTH);
        for (int i = MEETING_POSITION; i < gate.position; i++) {
            site.beltTile(belt, new Tile(edge.column(i), second - 1), edge.outwards());
        }
        return second - 1;
    }

    /**
     * Leads a branch from the bus to a position beside it in the first row that has room for it.
     *
     * @param needed     planned stream of the branch
     * @param priority   which side of the splitter goes first
     * @param isRefilled whether the outermost belt is filled up again from the others behind the branch
     * @return that row
     */
    private int tap(BusItem item, BusEdge edge, Gate gate, int position, double needed, String priority, int firstRow, boolean isRefilled) {
        int column = edge.column(position);
        if (item.tapsLeft == 1 && item.lanes.size() > 1 && !item.goesToEnd()) {
            gather(item, edge, Math.max(item.readyRow, firstRow));
        } else if (item.lanes.size() > 1 && item.isFullInEast != edge.isEast()) {
            gather(item, edge, item.readyRow);
        }
        item.tapsLeft--;
        for (int row = firstRow; row < firstRow + LARGEST_DELAY; row++) {
            if (item.isFluid()) {
                // The corner would join a pipe that an area above sends to the bus from the same column.
                BusRows.Way way = isPipe(new Tile(column, row - 1)) ? null : rows.pipeWay(row, item.columns[0], column);
                if (way != null) {
                    rows.build(way, null);
                    item.knots.add(row);
                    return used(row);
                }
                continue;
            }
            BusLane lane = edge.outwards(item.lanes).getLast();
            int beside = lane.x + edge.step();
            boolean isLast = item.tapsLeft == 0 && !item.goesToEnd();
            int splitter = row - 1;
            boolean isPossible = isLast ? row >= item.readyRow && lane.isOrdinary(row) && lane.canEnd(row)
                    : splitter >= item.readyRow && lane.isOrdinary(splitter) && rows.canClear(beside, splitter, row);
            if (!isPossible) {
                continue;
            }
            BusRows.Way way = rows.beltWay(item.net.belt, row, isLast ? lane.x : beside, column);
            if (way == null) {
                continue;
            }
            if (isLast) {
                lane.end(row, edge.outwards());
            } else {
                rows.clear(beside, splitter, row);
                lane.split(splitter);
                site.splitter(item.net.belt, new Tile(lane.x, splitter), new Tile(beside, splitter), Direction.SOUTH, priority);
                site.beltTile(item.net.belt, new Tile(beside, row), edge.outwards());
            }
            rows.build(way, item.net.belt);
            used(row);
            share(item, gate, isLast || edge.outerSide().equals(priority) ? BranchShares.FIRST : priority == null ? BranchShares.HALF : BranchShares.LAST, needed);
            if (!isLast && isRefilled) {
                gather(item, edge, row);
            }
            return row;
        }
        throw new IllegalStateException("No room on the main bus for a branch of " + item.net.item);
    }

    private boolean isPipe(Tile tile) {
        return site.at(tile).filter(e -> e.name().equals(BuildingSite.PIPE)).isPresent();
    }

    /** Whether half of the only belt is far more than a branch needs, while what is behind it needs far more than the other half. */
    private static boolean needsQuarter(BusItem item, Gate gate) {
        if (item.isFluid() || item.lanes.size() != 1 || item.tapsLeft == 1 && !item.goesToEnd()) {
            return false;
        }
        double behind = item.demand - (item.keepsBelt ? item.net.delivery : 0);
        double needed = gate.port.perSecond();
        return !isSmall(item, gate) && needed <= (needed + behind) * QUARTER_SHARE;
    }

    /** Whether the others hardly miss what an area takes, even while its machines never stop. */
    private static boolean isSmall(BusItem item, Gate gate) {
        double needed = gate.port.perSecond();
        return needed <= item.wholeDemand * SMALL_SHARE && needed * gate.module.rush(item.net, false) <= item.wholeDemand * MOST_OF_SMALL;
    }

    /**
     * A branch that gets a quarter of the belt: a second splitter halves its half, and a third one gives the rest back. As without
     * priority, each side gets more as soon as the other one has enough.
     *
     * @return row of the branch, or -1 when there is no room nearby
     */
    private int tapQuarter(BusItem item, BusEdge edge, Gate gate, int firstRow) {
        Belt belt = item.net.belt;
        BusLane lane = item.lanes.getFirst();
        int beside = lane.x + edge.step();
        int beyond = beside + edge.step();
        int column = edge.column(gate.position);
        if ((column - beyond) * edge.step() <= 0) {
            return -1;
        }
        for (int row = Math.max(firstRow, item.readyRow + 2); row < firstRow + QUARTER_DELAY; row++) {
            if (!lane.isOrdinary(row - 2) || !lane.isOrdinary(row - 1) || !lane.isOrdinary(row)
                    || !rows.canClear(beside, row - 2, row + 1) || !rows.canClear(beyond, row - 1, row)) {
                continue;
            }
            BusRows.Way way = rows.beltWay(belt, row, beyond, column);
            if (way == null) {
                continue;
            }
            // Nothing may take items from the free side of the last splitter.
            rows.clear(beside, row - 2, row + 1);
            rows.close(beside, row + 1);
            rows.clear(beyond, row - 1, row);
            lane.split(row - 2);
            lane.split(row);
            site.splitter(belt, new Tile(lane.x, row - 2), new Tile(beside, row - 2), Direction.SOUTH, null);
            site.splitter(belt, new Tile(beside, row - 1), new Tile(beyond, row - 1), Direction.SOUTH, null);
            site.splitter(belt, new Tile(lane.x, row), new Tile(beside, row), Direction.SOUTH, null);
            site.beltTile(belt, new Tile(beyond, row), edge.outwards());
            rows.build(way, belt);
            share(item, gate, BranchShares.QUARTER, gate.port.perSecond());
            item.tapsLeft--;
            item.readyRow = used(row + 1);
            item.isFullInEast = edge.isEast();
            return row;
        }
        return -1;
    }

    private static void share(BusItem item, Gate gate, double share, double needed) {
        item.shares.branch(gate.module, share, needed, needed * gate.module.rush(item.net, false));
    }

    /**
     * What the worst supplied area lacks while all of them fill their belts, as a part of its planned stream, added up over the
     * items. A sum, because one item that is short in every arrangement must not hide the others.
     */
    double shortage() {
        return items.values().stream().filter(i -> i.isCostly).mapToDouble(i -> 1 - i.shares.worst()).sum();
    }

    private int used(int row) {
        lastRow = Math.max(lastRow, row);
        return row;
    }

    /**
     * What goes first at a branch. Usually nothing: with priority, the first areas would fill all their machines and belts
     * before the last ones got anything, which takes hours in a large factory. Without it a branch gets half a belt at
     * once, and more as soon as the others have enough. Only a branch that needs more than that all the time goes first.
     * On a bus of one belt, everything behind the branch goes first if it needs less than the area. Otherwise little would be
     * left after several branches, and the packs at the end of the bus would wait until all others have filled their belts.
     * Not so with a costly item that goes on to the end: until that long belt is full, the area would get nothing at all.
     * An area that needs only a little of the item goes first as well, because the others hardly miss it.
     *
     * @param needed what this branch needs
     * @param gate   entrance of the area, which maybe gets two branches
     */
    private static String priority(BusItem item, BusEdge edge, double needed, Gate gate) {
        if (item.lanes.size() == 1 && item.demand <= gate.port.perSecond() && !item.keepsBelt && !(item.isCostly && item.goesToEnd())) {
            return edge.innerSide();
        }
        if (isSmall(item, gate)) {
            return edge.outerSide();
        }
        return item.lanes.size() > 1 && needed > item.usableBelt() / 2 ? edge.outerSide() : null;
    }

    private void split(Belt belt, BusEdge edge, BusLane lane, int beside, int row) {
        lane.split(row);
        site.splitter(belt, new Tile(lane.x, row), new Tile(beside, row), Direction.SOUTH, edge.outerSide());
    }

    /** From the corner above the area to the entrance in row {@code top}. */
    private void descend(BusItem item, int column, int corner, int top) {
        if (item.isFluid()) {
            site.pipe(new Tile(column, corner));
            rows.uprightPipe(column, corner + 1, top - 1);
        } else {
            for (int row = corner; row < top; row++) {
                site.beltTile(item.net.belt, new Tile(column, row), Direction.SOUTH);
            }
        }
    }

    /** Fills the belt of an item that is nearest to an edge from its neighbours. Belts that nobody needs any more end here. */
    private void gather(BusItem item, BusEdge edge, int firstRow) {
        List<BusLane> lanes = edge.outwards(item.lanes);
        int needed = lanes.size();
        if (item.tapsLeft == 0 && item.goesToEnd()) {
            needed = Math.clamp(beltsAtEnd(item), 1, needed);
        } else if (item.tapsLeft == 1 && !item.goesToEnd()) {
            needed = 1;
        }
        int dropped = lanes.size() - needed;
        // The farthest belts begin early, so that the items arrive at the nearest one just when it needs them.
        int row = firstRow - IntStream.range(0, lanes.size() - 2).map(i -> isAcross(lanes, i) ? 3 : 1).sum();
        for (int i = 0; i + 1 < lanes.size(); i++) {
            BusLane far = lanes.get(i);
            BusLane near = lanes.get(i + 1);
            row = Math.max(row, Math.max(far.freeRow(), near.freeRow()));
            if (i == lanes.size() - 2) {
                row = Math.max(row, firstRow);
            }
            boolean isEnd = i < dropped;
            boolean isAcross = isAcross(lanes, i);
            while (!(isAcross ? canCross(far, near, edge, row) : far.isOrdinary(row) && near.isOrdinary(row))
                    || isEnd && !(far.canEnd(row) && rows.canClose(far.x, row + 1, far))) {
                row++;
            }
            if (isAcross) {
                cross(item.net.belt, edge, far, near, row);
            } else {
                split(item.net.belt, edge, far, near.x, row);
                near.split(row);
            }
            if (isEnd) {
                far.end(row, Direction.SOUTH);
                rows.close(far.x, row + 1);
            }
            row += isAcross ? 3 : 1;
        }
        lanes.subList(0, dropped).clear();
        item.readyRow = row;
        item.isFullInEast = edge.isEast();
        used(row);
    }

    private static int beltsAtEnd(BusItem item) {
        return item.net.beltsAtEnd > 0 ? item.net.beltsAtEnd : (int) Math.ceil(item.net.delivery / item.usableBelt() - 1e-3);
    }

    /** Gives an item that leaves the bus as many belts as the machines behind its end need. */
    private void fitBeltsAtEnd(BusItem item) {
        if (item.net.beltsAtEnd == 0) {
            return;
        }
        if (item.lanes.size() > item.net.beltsAtEnd) {
            gather(item, new BusEdge(true, 0), Math.max(item.readyRow, item.lanes.stream().mapToInt(BusLane::freeRow).max().orElseThrow()));
        }
        for (int column : item.columns) {
            if (item.lanes.size() < item.net.beltsAtEnd && item.lanes.stream().noneMatch(l -> l.x == column)) {
                int row = item.lanes.stream().mapToInt(BusLane::freeRow).max().orElseThrow();
                while (!rows.canStart(item.net.belt, column, row)) {
                    row++;
                }
                item.lanes.add(rows.start(item.net.belt, column, used(row)));
                item.readyRow = Math.max(item.readyRow, row + 1);
            }
        }
        item.lanes.sort(Comparator.comparingInt(l -> l.x));
    }

    /** Whether a belt and the next one stand in different groups. */
    private static boolean isAcross(List<BusLane> lanes, int index) {
        return Math.abs(lanes.get(index).x - lanes.get(index + 1).x) > 1;
    }

    /** Between two groups the items change over in the free columns. */
    private boolean canCross(BusLane far, BusLane near, BusEdge edge, int row) {
        return far.isOrdinary(row) && near.isOrdinary(row + 2) && rows.canClear(far.x + edge.step(), row, row + 1) && rows.canClear(far.x + 2 * edge.step(), row + 1, row + 2)
                && rows.canClose(far.x + 2 * edge.step(), row + 3, null);
    }

    private void cross(Belt belt, BusEdge edge, BusLane far, BusLane near, int row) {
        split(belt, edge, far, far.x + edge.step(), row);
        site.beltTile(belt, new Tile(far.x + edge.step(), row + 1), edge.outwards());
        site.beltTile(belt, new Tile(far.x + 2 * edge.step(), row + 1), Direction.SOUTH);
        near.split(row + 2);
        // Only fills the gaps. Otherwise what comes from the other group would hold up this one.
        site.prioritySplitter(belt, new Tile(near.x - edge.step(), row + 2), new Tile(near.x, row + 2), Direction.SOUTH,
                new PlacedEntity.SplitterPriority(edge.outerSide(), edge.outerSide()));
        rows.close(near.x - edge.step(), row + 3);
    }

    /**
     * Leads a belt of its own to the machines at the end of the bus. With what the branches leave, they would stand as soon as the
     * item runs short, or they would take all that is left for the last area.
     *
     * <p>It holds eight items per tile, so filled before all others it would swallow everything that a small factory makes in an
     * hour. Of a costly item it only gets about the part that the end of the bus needs. More follows once the others have enough.
     */
    private void keepBelt(BusItem item) {
        if (!item.keepsBelt || item.kept != null) {
            return;
        }
        double part = item.net.delivery * item.lanes.size() / item.wholeDemand;
        if (item.isCostly && part <= QUARTER_SHARE && keepQuarter(item)) {
            return;
        }
        boolean isFirst = !item.isCostly || part > BranchShares.HALF;
        Belt belt = item.net.belt;
        int column = item.columns[0];
        BusLane next = item.lanes.getFirst();
        int row = item.readyRow;
        while (!next.isOrdinary(row) || !rows.canClear(column, row, row) || !rows.canStart(belt, column, row + 1)) {
            row++;
        }
        next.split(row);
        site.splitter(belt, new Tile(column, row), new Tile(next.x, row), Direction.SOUTH, isFirst ? new BusEdge(false, 0).outerSide() : null);
        item.kept = rows.start(belt, column, row + 1);
        item.readyRow = used(row + 1);
        item.shares.end(isFirst ? BranchShares.FIRST : BranchShares.HALF, item.net.delivery);
    }

    /**
     * Gives the end of the bus a quarter of the belt, with splitters like those of {@link #tapQuarter}. The quarter goes around
     * the last splitter and then into the column of its own.
     *
     * @return whether there is room nearby
     */
    private boolean keepQuarter(BusItem item) {
        Belt belt = item.net.belt;
        BusLane next = item.lanes.getFirst();
        int column = item.columns[0];
        int beyond = column - 1;
        for (int row = item.readyRow; row < item.readyRow + QUARTER_DELAY; row++) {
            if (!next.isOrdinary(row) || !next.isOrdinary(row + 1) || !next.isOrdinary(row + 2) || !rows.canClear(column, row, row + 3)
                    || !rows.canClear(beyond, row + 1, row + 4) || !rows.canStart(belt, column, row + 4)) {
                continue;
            }
            rows.clear(beyond, row + 1, row + 4);
            next.split(row);
            next.split(row + 2);
            site.splitter(belt, new Tile(column, row), new Tile(next.x, row), Direction.SOUTH, null);
            site.splitter(belt, new Tile(beyond, row + 1), new Tile(column, row + 1), Direction.SOUTH, null);
            site.splitter(belt, new Tile(column, row + 2), new Tile(next.x, row + 2), Direction.SOUTH, null);
            // Nothing may take items from the free side of the last splitter.
            rows.close(column, row + 3);
            site.beltTile(belt, new Tile(beyond, row + 2), Direction.SOUTH);
            site.beltTile(belt, new Tile(beyond, row + 3), Direction.SOUTH);
            site.beltTile(belt, new Tile(beyond, row + 4), Direction.EAST);
            item.kept = rows.start(belt, column, row + 4);
            item.readyRow = used(row + 4);
            item.shares.end(BranchShares.QUARTER, item.net.delivery);
            return true;
        }
        return false;
    }

    // --- balancers -------------------------------------------------------------------------------

    /**
     * Mixes the belts of an item, so that each of them brings and carries the same share. Without it the belt nearest to
     * the areas would run all the time while the farthest one stands. Groups are mixed one by one and then through their
     * nearest belts, which leaves a small difference between groups.
     */
    private void balance(BusItem item, int firstRow) {
        List<List<BusLane>> groups = new ArrayList<>();
        for (BusLane lane : item.lanes) {
            if (groups.isEmpty() || groups.getLast().getLast().x + 1 != lane.x) {
                groups.add(new ArrayList<>());
            }
            groups.getLast().add(lane);
        }
        int row = balanceGroups(item.net.belt, groups, firstRow);
        if (groups.size() > 1) {
            int below = row;
            for (int i = 0; i + 1 < groups.size(); i++) {
                below = exchange(item.net.belt, groups.get(i).getLast(), groups.get(i + 1).getFirst(), below);
            }
            row = balanceGroups(item.net.belt, groups, below);
        }
        if (item.lanes.size() > 1) {
            item.readyRow = Math.max(item.readyRow, used(row));
        }
    }

    private int balanceGroups(Belt belt, List<List<BusLane>> groups, int firstRow) {
        return groups.stream().filter(g -> g.size() > 1).mapToInt(g -> balanceGroup(belt, g, firstRow)).max().orElse(firstRow);
    }

    /** Mixes the belts on both sides of the free columns between two groups. @return first row below */
    private int exchange(Belt belt, BusLane west, BusLane east, int firstRow) {
        int row = firstRow;
        while (!isOrdinary(List.of(west, east), row, 3) || !rows.canClear(west.x + 1, row, row + 2) || !rows.canClear(east.x - 1, row, row + 2)) {
            row++;
        }
        rows.clear(west.x + 1, row, row + 2);
        rows.clear(east.x - 1, row, row + 2);
        for (int i = 0; i < 3; i++) {
            west.split(row + i);
            east.split(row + i);
        }
        site.beltTile(belt, new Tile(west.x, row), Direction.EAST);
        site.beltTile(belt, new Tile(west.x + 1, row), Direction.SOUTH);
        site.beltTile(belt, new Tile(east.x, row), Direction.WEST);
        site.beltTile(belt, new Tile(east.x - 1, row), Direction.SOUTH);
        mix(belt, west.x + 1, row + 1);
        site.beltTile(belt, new Tile(west.x + 1, row + 2), Direction.WEST);
        site.beltTile(belt, new Tile(west.x, row + 2), Direction.SOUTH);
        site.beltTile(belt, new Tile(east.x - 1, row + 2), Direction.EAST);
        site.beltTile(belt, new Tile(east.x, row + 2), Direction.SOUTH);
        return row + 3;
    }

    /** @return first row below the balancer */
    private int balanceGroup(Belt belt, List<BusLane> lanes, int firstRow) {
        int height = switch (lanes.size()) {
            case 2 -> 1;
            case 3 -> ROWS_FOR_THREE;
            default -> 8;
        };
        int row = firstRow;
        while (!isOrdinary(lanes, row, height)) {
            row++;
        }
        for (BusLane lane : lanes) {
            for (int i = 0; i < height; i++) {
                lane.split(row + i);
            }
        }
        int x = lanes.getFirst().x;
        switch (lanes.size()) {
            case 2 -> mix(belt, x, row);
            case 3 -> {
                // Three belts cannot be divided evenly in a few steps, but every pair of rows leaves a quarter of the difference.
                for (int i = 0; i < height; i++) {
                    mix(belt, x + i % 2, row + i);
                    site.beltTile(belt, new Tile(x + 2 - i % 2 * 2, row + i), Direction.SOUTH);
                }
            }
            default -> balanceFour(belt, x, row);
        }
        return row + height;
    }

    private static boolean isOrdinary(List<BusLane> lanes, int firstRow, int height) {
        return lanes.stream().allMatch(l -> IntStream.range(firstRow, firstRow + height).allMatch(l::isOrdinary));
    }

    private void mix(Belt belt, int x, int row) {
        site.splitter(belt, new Tile(x, row), new Tile(x + 1, row), Direction.SOUTH, null);
    }

    /**
     * Neighbours are mixed, then the inner two and, above the inner belts that dive, the outer two. Each belt now has a
     * quarter of everything. The last two splitters let any two inputs fill any two outputs.
     */
    private void balanceFour(Belt belt, int x, int row) {
        mix(belt, x, row);
        mix(belt, x + 2, row);
        site.belt(belt, new Tile(x, row + 1), new Tile(x, row + 2));
        site.belt(belt, new Tile(x + 3, row + 1), new Tile(x + 3, row + 2));
        mix(belt, x + 1, row + 1);
        site.undergroundBelt(belt, new Tile(x + 1, row + 2), new Tile(x + 1, row + 6));
        site.undergroundBelt(belt, new Tile(x + 2, row + 2), new Tile(x + 2, row + 6));
        site.beltTile(belt, new Tile(x, row + 3), Direction.EAST);
        site.beltTile(belt, new Tile(x + 1, row + 3), Direction.SOUTH);
        site.beltTile(belt, new Tile(x + 3, row + 3), Direction.WEST);
        site.beltTile(belt, new Tile(x + 2, row + 3), Direction.SOUTH);
        mix(belt, x + 1, row + 4);
        site.beltTile(belt, new Tile(x + 1, row + 5), Direction.WEST);
        site.beltTile(belt, new Tile(x, row + 5), Direction.SOUTH);
        site.beltTile(belt, new Tile(x + 2, row + 5), Direction.EAST);
        site.beltTile(belt, new Tile(x + 3, row + 5), Direction.SOUTH);
        site.beltTile(belt, new Tile(x, row + 6), Direction.SOUTH);
        site.beltTile(belt, new Tile(x + 3, row + 6), Direction.SOUTH);
        mix(belt, x, row + 7);
        mix(belt, x + 2, row + 7);
    }

    // --- outputs ---------------------------------------------------------------------------------

    /** Brings an output of an area to the bus, where it starts a new belt. @return first row that the next output can use */
    private int join(BusItem item, Gate gate, BusEdge edge, int exit, int firstRow) {
        int position = gate.position;
        int column = edge.column(position);
        item.joinsLeft--;
        boolean isEvenedOut = isEvenedOut(gate.module, gate.port);
        for (int row = firstRow; row < firstRow + LARGEST_DELAY; row++) {
            if (item.isFluid()) {
                BusRows.Way way = row == exit + 2 ? null : rows.pipeWay(row, column, item.columns[0]);
                if (way != null) {
                    rows.uprightPipe(column, exit + 1, row - 1);
                    site.pipe(new Tile(column, row));
                    rows.build(way, null);
                    item.knots.add(row);
                    item.madeRow = Math.max(item.madeRow, row + 1);
                    return used(row) + 1;
                }
                continue;
            }
            int lane = item.columns[item.firstLane() + item.suppliedLanes + item.laneOf.get(gate.module).get(gate.port)];
            BusLane present = item.lanes.stream().filter(l -> l.x == lane).findFirst().orElse(null);
            int target = present == null ? lane : lane + edge.step();
            int busRow = isEvenedOut ? row + 1 : row;
            // A splitter at the edge of the area could push items onto a belt right below it.
            if (row < exit + 2 || (present == null ? !rows.canStart(item.net.belt, lane, busRow) : !canMerge(present, target, busRow))) {
                continue;
            }
            BusRows.Way way = rows.beltWay(item.net.belt, busRow, isEvenedOut ? edge.column(1) : column, target);
            if (way == null) {
                continue;
            }
            Belt belt = item.net.belt;
            for (int y = exit + 1; y < row; y++) {
                site.beltTile(belt, new Tile(column, y), Direction.SOUTH);
            }
            site.beltTile(belt, new Tile(column, row), edge.inwards());
            if (isEvenedOut) {
                for (int i = position - 1; i > 4; i--) {
                    site.beltTile(belt, new Tile(edge.column(i), row), edge.inwards());
                }
                evenOut(belt, edge, row);
            }
            rows.build(way, belt);
            if (present == null) {
                item.lanes.add(rows.start(belt, lane, busRow));
                item.lanes.sort(Comparator.comparingInt(l -> l.x));
            } else {
                merge(belt, present, target, busRow);
                busRow++;
            }
            item.readyRow = Math.max(item.readyRow, busRow + 1);
            item.madeRow = Math.max(item.madeRow, busRow + 1);
            used(busRow);
            return row + (isEvenedOut ? 3 : 1);
        }
        throw new IllegalStateException("No room on the main bus for " + item.net.item);
    }

    /** The tile below the splitter stays empty, so that everything goes on on the belt of the bus. */
    private boolean canMerge(BusLane lane, int beside, int row) {
        return row > lane.start && lane.isOrdinary(row + 1) && rows.canClear(beside, row, row + 2);
    }

    private void merge(Belt belt, BusLane lane, int beside, int row) {
        rows.clear(beside, row, row + 2);
        rows.close(beside, row + 2);
        site.beltTile(belt, new Tile(beside, row), Direction.SOUTH);
        lane.split(row + 1);
        site.splitter(belt, new Tile(Math.min(lane.x, beside), row + 1), new Tile(Math.max(lane.x, beside), row + 1), Direction.SOUTH, null);
    }

    /** Divides a belt that moves towards the bus and lets both halves enter it again from the sides, each on its own lane. */
    private void evenOut(Belt belt, BusEdge edge, int row) {
        site.splitter(belt, new Tile(edge.column(4), row), new Tile(edge.column(4), row + 1), edge.inwards(), null);
        site.belt(belt, new Tile(edge.column(3), row), new Tile(edge.column(2), row));
        site.beltTile(belt, new Tile(edge.column(1), row), Direction.SOUTH);
        site.beltTile(belt, new Tile(edge.column(3), row + 1), Direction.SOUTH);
        site.belt(belt, new Tile(edge.column(3), row + 2), new Tile(edge.column(2), row + 2));
        site.beltTile(belt, new Tile(edge.column(1), row + 2), Direction.NORTH);
        site.beltTile(belt, new Tile(edge.column(1), row + 1), edge.inwards());
    }

    /** Puts a pole beside a pump unless one is near. */
    private boolean power(PlacedEntity pump) {
        if (site.entities().stream().anyMatch(e -> e.name().equals(pole.id()) && pole.powers(new Tile(e.left(), e.top()), pump))) {
            return true;
        }
        for (int distance = 1; distance <= pole.supplyDistance() + 1; distance++) {
            for (int x : new int[]{pump.left() + distance, pump.left() + 1 - distance - pole.size()}) {
                for (int y = pump.top() - pole.size(); y <= pump.top() + 2; y++) {
                    Tile tile = new Tile(x, y);
                    if (pole.powers(tile, pump) && pole.at(tile).tiles().stream().allMatch(site::isFree)) {
                        site.add(pole.at(tile));
                        return true;
                    }
                }
            }
        }
        return false;
    }

    // --- end -------------------------------------------------------------------------------------

    private CompactBuilder.Result finish() {
        items.values().stream().filter(i -> !i.isFluid() && i.net.isDelivered).forEach(i -> {
            if (i.kept == null) {
                i.shares.end(BranchShares.FIRST, i.net.delivery);
            } else {
                i.lanes.clear();
                i.lanes.add(i.kept);
            }
            fitBeltsAtEnd(i);
            balance(i, i.readyRow);
        });
        int bottom = Math.max(lastRow, rows.lastClosed()) + 3;
        List<Port> ports = new ArrayList<>();
        List<PlacedEntity> pumps = new ArrayList<>();
        for (BusItem item : items.values()) {
            ItemNet net = item.net;
            if (item.isFluid()) {
                if (net.isDelivered) {
                    item.knots.add(bottom);
                }
                pumps.addAll(rows.pipeLane(item.columns[0], item.knots));
                if (net.isSupplied) {
                    ports.add(new Port(net.item, true, net.supply, item.columns[0], 0));
                }
                if (net.isDelivered) {
                    ports.add(new Port(net.item, false, net.delivery, item.columns[0], bottom));
                }
                continue;
            }
            for (int i = 0; i < item.suppliedLanes; i++) {
                ports.add(new Port(net.item, true, net.supply / item.suppliedLanes, item.columns[item.firstLane() + i], 0));
            }
            if (net.isDelivered) {
                for (BusLane lane : item.lanes) {
                    lane.end(bottom, Direction.SOUTH);
                    ports.add(new Port(net.item, false, net.delivery / item.lanes.size(), lane.x, bottom));
                }
            }
        }
        rows.build();
        return pumps.stream().allMatch(this::power) && new PowerGrid(site, pole).connect()
                ? new CompactBuilder.Result(site, ports, Collections.unmodifiableList(stations), scarce) : null;
    }
}
