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
 * <p>Branches always leave the belt of an item that is nearest to the area. After a branch a row of splitters moves
 * items towards the next consumer, avoiding a second refill when the next branch is on the other side. Every branch
 * has a row of its own above its area, the branch to the farthest entrance first, so they never cross each other.
 * Below the area the outputs go back the same way.
 */
final class BusBuilder {

    private static final int LARGEST_DELAY = 400;
    /** Extra room for paths crossing many already placed bus rows; never search forever. */
    private static final int MAX_ROUTE_DELAY = 10_000;
    /** Columns beside the bus in which the two sides of a belt are evened out. */
    private static final int BALANCER_WIDTH = 6;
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
    private final BusBalancer balancer;
    private List<BusItem> items = List.of();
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
        this.balancer = new BusBalancer(site, rows);
    }

    /** @return {@code null} when something cannot be connected to electricity */
    CompactBuilder.Result build(List<BusSchedule.Band> bands) {
        items = new BusLanePlanner(shared, isLoose).plan(bands);
        BusColumns.assign(items, isLoose ? 1 : dive());
        for (BusItem item : items) {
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
        items.stream().filter(i -> !i.isFluid() && i.joinsLeft == 0).forEach(i -> {
            balance(i, 1);
            keepBelt(i);
        });
        int westernmost = items.stream().flatMapToInt(i -> Arrays.stream(i.columns)).min().orElse(0);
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

    private BusItem item(Gate gate) {
        return item(gate.module, gate.port);
    }

    private BusItem item(BusModule module, Port port) {
        return items.stream().filter(i -> i.net.item.equals(port.itemId()) && module.touches(i.net)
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
            if (item.needsTwoBranches(port)) {
                entries[i] = tapTwice(item, edge, inputs.get(i), row);
                row = entries[i] + 2;
            } else {
                boolean isFromSide = isFromSide(port, item);
                int firstRow = isFromSide ? row + 1 : row;
                entries[i] = needsQuarter(item, port.perSecond()) ? tapQuarter(item, edge, inputs.get(i), firstRow) : -1;
                if (entries[i] < 0) {
                    entries[i] = tap(item, edge, inputs.get(i), inputs.get(i).position, port.perSecond(),
                            item.isFluid() ? null : priority(item, edge, port.perSecond(), port.perSecond()), firstRow, true);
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
        for (BusItem item : items) {
            if (!item.isFluid() && band.stream().anyMatch(m -> m.makes(item.net)) && item.joinsLeft == 0 && item.tapsLeft() > 0) {
                balance(item, item.readyRow);
                keepBelt(item);
                gather(item, nextBranchEdge(item, edge), item.readyRow);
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

    /** Whether a branch enters its belt from the side. It then takes from both sides of the bus, but fills only one of its own. */
    private static boolean isFromSide(Port port, BusItem item) {
        return !item.isFluid() && port.perSecond() <= item.net.belt.itemsPerSecond() * BusItem.SIDE_SHARE;
    }

    /** Nearest place to the bus that leaves room for what stands between it and this end of the area. */
    private int firstPosition(BusModule module, Port port) {
        return isEvenedOut(module, port) ? BALANCER_WIDTH : port.isInput() && item(module, port).needsTwoBranches(port) ? MEETING_POSITION + 1 : MEETING_POSITION;
    }

    /**
     * Machines often put everything on one side of a belt, which then has to be divided. A belt that carries more than
     * the junction lets through uses both sides anyway.
     */
    private boolean isEvenedOut(BusModule module, Port port) {
        BusItem item = item(module, port);
        return !port.isInput() && item.isEvenedOut && port.perSecond() <= item.net.belt.itemsPerSecond() * BusItem.JUNCTION_SHARE;
    }

    // --- branches --------------------------------------------------------------------------------

    /**
     * Two branches that enter one belt from both sides, each on its own lane.
     *
     * <p>In a dense factory or on a wide external supply the outermost belt need not be refilled between them. Together they never need more than it brings,
     * so the second one only has to go first.
     *
     * @return row in which the common belt reaches the position
     */
    private int tapTwice(BusItem item, BusEdge edge, Gate gate, int firstRow) {
        Belt belt = item.net.belt;
        double half = gate.port.perSecond() / 2;
        boolean together = isDense || (!isLoose && item.net.isSupplied && item.lanes.size() > 1 && item.joinsLeft == 0);
        int first = tap(item, edge, gate, MEETING_POSITION, half, priority(item, edge, half, gate.port.perSecond()), firstRow, !together);
        int second = tap(item, edge, gate, MEETING_POSITION, half, priority(item, edge, together ? Double.MAX_VALUE : half, gate.port.perSecond()), first + 2, true);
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
        item.invalidateBalance();
        int column = edge.column(position);
        if (item.tapsLeft() == 1 && item.lanes.size() > 1 && !item.goesToEnd()) {
            gather(item, edge, Math.max(item.readyRow, firstRow));
        } else if (item.lanes.size() > 1 && item.isFullInEast != edge.isEast()) {
            gather(item, edge, item.readyRow);
        }
        item.branchSides.removeFirst();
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
            boolean isLast = item.tapsLeft() == 0 && !item.goesToEnd();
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
                gather(item, nextBranchEdge(item, edge), row);
            }
            return row;
        }
        throw new BusRoutingException("No room on the main bus for a branch of " + item.net.item);
    }

    private boolean isPipe(Tile tile) {
        return site.at(tile).filter(e -> e.name().equals(BuildingSite.PIPE)).isPresent();
    }

    /** Whether half of the only belt is far more than a branch needs, while what is behind it needs far more than the other half. */
    private static boolean needsQuarter(BusItem item, double needed) {
        if (item.isFluid() || item.lanes.size() != 1 || item.tapsLeft() == 1 && !item.goesToEnd()) {
            return false;
        }
        double behind = item.demand - (item.keepsBelt ? item.net.delivery : 0);
        return needed > item.wholeDemand * BusItem.SMALL_SHARE && needed <= (needed + behind) * QUARTER_SHARE;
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
            item.branchSides.removeFirst();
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
        return items.stream().filter(i -> i.isCostly).mapToDouble(i -> 1 - i.shares.worst()).sum();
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
     * @param whole  what its area needs, maybe through two branches
     */
    private static String priority(BusItem item, BusEdge edge, double needed, double whole) {
        if (item.lanes.size() == 1 && item.demand <= whole && !item.keepsBelt && !(item.isCostly && item.goesToEnd())) {
            return edge.innerSide();
        }
        if (whole <= item.wholeDemand * BusItem.SMALL_SHARE) {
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

    /** Refill toward the next consumer, not the current one: opposite-side branches otherwise refill the same belts twice. */
    private static BusEdge nextBranchEdge(BusItem item, BusEdge current) {
        Boolean next = item.branchSides.peekFirst();
        return next == null || next == current.isEast() ? current : new BusEdge(next, 0);
    }

    /** Fills the belt of an item that is nearest to an edge from its neighbours. Belts that nobody needs any more end here. */
    private void gather(BusItem item, BusEdge edge, int firstRow) {
        item.invalidateBalance();
        List<BusLane> lanes = edge.outwards(item.lanes);
        int needed = lanes.size();
        if (item.tapsLeft() == 0 && item.goesToEnd()) {
            needed = Math.clamp(beltsAtEnd(item), 1, needed);
        } else if (item.tapsLeft() == 1 && !item.goesToEnd()) {
            needed = 1;
        }
        if (!isLoose && item.joinsLeft == 0 && !item.goesToEnd() && item.tapsLeft() > 1) {
            // Each remaining tap can consume at most one full belt.
            needed = Math.min(needed, item.tapsLeft());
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
            int start = row;
            while (!(isAcross ? canCross(far, near, edge, row) : far.isOrdinary(row) && near.isOrdinary(row))
                    || isEnd && !(far.canEnd(row) && rows.canClose(far.x, row + 1, far))) {
                row = nextRouteRow(start, row, Math.min(far.end, near.end), item);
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
                int start = row;
                while (!rows.canStart(item.net.belt, column, row)) {
                    row = nextRouteRow(start, row, Integer.MAX_VALUE, item);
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
            row = nextRouteRow(item.readyRow, row, next.end, item);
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

    private static int nextRouteRow(int first, int row, int end, BusItem item) {
        if (row >= end || row - first >= MAX_ROUTE_DELAY) {
            throw new BusRoutingException("No room on the main bus for " + item.net.item);
        }
        return row + 1;
    }

    // --- balancers -------------------------------------------------------------------------------

    private void balance(BusItem item, int firstRow) {
        if (item.lanes.size() > 1 && !item.hasCompleteBalance()) {
            int below = balancer.balance(item.net.belt, item.lanes, firstRow);
            item.readyRow = Math.max(item.readyRow, used(below));
            item.markBalanced();
        }
    }

    // --- outputs ---------------------------------------------------------------------------------

    /** Brings an output of an area to the bus, where it starts a new belt. @return first row that the next output can use */
    private int join(BusItem item, Gate gate, BusEdge edge, int exit, int firstRow) {
        int position = gate.position;
        int column = edge.column(position);
        item.joinsLeft--;
        item.invalidateBalance();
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
        throw new BusRoutingException("No room on the main bus for " + item.net.item);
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
        items.stream().filter(i -> !i.isFluid() && i.net.isDelivered).forEach(i -> {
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
        for (BusItem item : items) {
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
