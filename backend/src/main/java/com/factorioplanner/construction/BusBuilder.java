package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.production.BusSide;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;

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

    private static final int FAILURES_ACCEPTED = 40;
    private static final int LARGEST_DELAY = 400;
    /** Columns beside the bus in which the two sides of a belt are evened out. */
    private static final int BALANCER_WIDTH = 6;
    /** Leaves less than a fiftieth of the difference between three belts. */
    private static final int ROWS_FOR_THREE = 6;
    private static final int ROUNDS_BETWEEN_GROUPS = 2;
    /** What gets through where two belts enter a third one from its sides. In the game it was four fifths. */
    private static final double JUNCTION_SHARE = 0.75;
    /** Where two branches become one belt. */
    private static final int MEETING_POSITION = 1;

    private final RowDesigner designer;
    private final Pole pole;
    private final int pipeReach;
    private final BusSide side;
    private final BusModulePlanner planner;
    private final List<ItemNet> plannedNets;
    private final List<PackLine> packLines;

    private final BuildingSite site = new BuildingSite();
    private final BusRows rows;
    private final Map<ItemNet, BusItem> items = new LinkedHashMap<>();
    private final Set<ItemNet> scarce = new HashSet<>();
    private final List<BuildWarnings.Station> stations = new ArrayList<>();
    /** Last row that the bus uses so far. */
    private int lastRow;

    /** @param packLines pairs of packs that share a belt to the laboratories */
    BusBuilder(RowDesigner designer, Map<String, RowTask> tasks, List<ItemNet> nets, List<PackLine> packLines, Pole pole, int pipeReach,
               BusSide side) {
        this.packLines = packLines;
        this.designer = designer;
        this.side = side;
        this.pole = pole;
        this.pipeReach = pipeReach;
        this.plannedNets = nets;
        this.planner = new BusModulePlanner(tasks.values(), nets);
        this.rows = new BusRows(site, pipeReach);
    }

    /** @return {@code null} when some area cannot be connected */
    CompactBuilder.Result build() {
        List<BusModule> modules = connectedModules();
        if (modules == null) {
            return null;
        }
        List<BusSchedule.Place> places = BusSchedule.places(modules, planner.nets.stream().filter(planner::isShared).toList(), side);
        readItems(places.stream().map(BusSchedule.Place::module).toList());
        sharePackBelts();
        BusColumns.assign(Stream.concat(ordinaryItems(), packColumns().map(p -> p.place)).toList());
        for (BusItem item : ordinaryItems().toList()) {
            for (int i = 0; i < item.suppliedLanes; i++) {
                item.lanes.add(rows.start(item.net.belt, item.columns[i], 0));
            }
            if (item.isFluid()) {
                rows.reserve(item.columns[0], item.net.isSupplied ? 0 : Integer.MAX_VALUE);
                if (item.net.isSupplied) {
                    item.knots.add(0);
                }
            }
        }
        ordinaryItems().filter(i -> !i.isFluid() && i.joinsLeft == 0).forEach(i -> balance(i, 1));
        int westernmost = Stream.concat(ordinaryItems(), packColumns().map(p -> p.place)).flatMapToInt(i -> Arrays.stream(i.columns)).min().orElse(0);
        BusEdge west = new BusEdge(false, westernmost - BusColumns.GAP - 1);
        BusEdge east = new BusEdge(true, 0);
        int westernRow = 2;
        int easternRow = 2;
        for (BusSchedule.Place place : places) {
            if (place.isEast()) {
                easternRow = place(place.module(), east, easternRow);
            } else {
                westernRow = place(place.module(), west, westernRow);
            }
        }
        return finish();
    }

    // --- areas -----------------------------------------------------------------------------------

    private List<BusModule> connectedModules() {
        Map<String, CompactBuilder.Result> known = new HashMap<>();
        for (int failures = 0; failures < FAILURES_ACCEPTED; failures++) {
            List<BusModule> modules = planner.modules();
            modules.stream().filter(m -> !known.containsKey(m.key())).toList().parallelStream().forEach(m -> m.result =
                    new CompactBuilder(designer, m.tasks, m.nets, pole, pipeReach).build());
            modules.forEach(m -> {
                if (m.result != null) {
                    known.put(m.key(), m.result);
                }
                m.result = known.get(m.key());
            });
            List<BusModule> failed = modules.stream().filter(m -> m.result == null).toList();
            if (failed.isEmpty()) {
                return modules;
            }
            for (BusModule module : failed) {
                if (!planner.simplify(module)) {
                    return null;
                }
            }
        }
        return null;
    }

    private void readItems(List<BusModule> modules) {
        for (ItemNet net : planner.nets) {
            if (!planner.isShared(net)) {
                continue;
            }
            BusItem item = new BusItem(net);
            item.firstModule = net.isSupplied ? -1 : Integer.MAX_VALUE;
            item.lastModule = net.isDelivered ? Integer.MAX_VALUE : -1;
            double largestTap = 0;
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
                largestTap = Math.max(largestTap, module.local(net).supply);
            }
            if (item.uses == 0) {
                continue;
            }
            if (item.isFluid()) {
                item.columns = new int[1];
            } else {
                item.suppliedLanes = net.isSupplied ? Math.max(1, (int) Math.ceil(net.supply / item.usableBelt() - 1e-3)) : 0;
                item.columns = new int[item.suppliedLanes + item.joinsLeft];
                item.tapsLeft += modules.stream().filter(m -> m.touches(net) && m.uses(net) && isDouble(m, item))
                        .mapToInt(m -> (int) m.ports(true).stream().filter(p -> p.itemId().equals(net.item)).count()).sum();
                item.isEvenedOut = item.columns.length > 1 && item.tapsLeft > 0 && (net.isDelivered || largestTap > item.usableBelt() / 2);
            }
            items.put(net, item);
        }
    }

    /** Two packs get one belt. A pack that needs more than its lane keeps its own belts. */
    private void sharePackBelts() {
        for (PackLine line : packLines) {
            List<BusItem> packs = items.values().stream().filter(i -> line.carries(i.net.item) && !i.net.isSupplied && i.tapsLeft == 0).toList();
            if (packs.isEmpty() || packs.stream().anyMatch(i -> i.net.delivery > line.capacity())) {
                continue;
            }
            BusItem.PackColumn column = new BusItem.PackColumn(line, packs.getFirst().net);
            for (BusItem pack : packs) {
                pack.packs = column;
                pack.isWestLane = pack.net.item.equals(line.west());
                column.place.uses += pack.uses;
                column.place.firstModule = Math.min(column.place.firstModule, pack.firstModule);
            }
        }
    }

    private Stream<BusItem> ordinaryItems() {
        return items.values().stream().filter(i -> i.packs == null);
    }

    private Stream<BusItem.PackColumn> packColumns() {
        return items.values().stream().map(i -> i.packs).filter(Objects::nonNull).distinct();
    }

    private BusItem item(BusModule module, Port port) {
        return items.values().stream().filter(i -> i.net.item.equals(port.itemId()) && module.touches(i.net)
                && (port.isInput() ? module.uses(i.net) : module.makes(i.net))).findFirst().orElseThrow();
    }

    /** @return first row below everything that belongs to the area */
    private int place(BusModule module, BusEdge edge, int freeRow) {
        List<Port> inputs = edge.outwards(module.ports(true));
        List<Port> outputs = edge.outwards(module.ports(false));
        // On the western edge positions run against the columns, but the area itself is not mirrored.
        BusEdge inside = new BusEdge(edge.isEast(), 0);
        int shift = 1 - module.result.site().entities().stream().mapToInt(inside::position).min().orElseThrow();
        for (Port port : module.result.ports()) {
            shift = Math.max(shift, firstPosition(module, port) - inside.column(port.x()));
        }
        int[] positions = new int[inputs.size()];
        int[] entries = new int[inputs.size()];
        int row = inputs.stream().mapToInt(p -> item(module, p).madeRow).reduce(freeRow, Math::max);
        for (int i = inputs.size() - 1; i >= 0; i--) {
            BusItem item = item(module, inputs.get(i));
            positions[i] = inside.column(inputs.get(i).x()) + shift;
            if (isDouble(module, item)) {
                entries[i] = tapTwice(item, edge, positions[i], row);
                row = entries[i] + 2;
            } else {
                entries[i] = tap(item, edge, positions[i], row);
                row = entries[i] + 1;
            }
        }
        // A single tile between two corners would connect neighbouring pipes.
        int top = row;
        while (isTooClose(module, inputs, entries, top)) {
            top++;
        }
        for (int i = 0; i < entries.length; i++) {
            descend(item(module, inputs.get(i)), edge.column(positions[i]), entries[i], top);
        }
        int right = edge.column(shift);
        int down = top - inputs.stream().mapToInt(Port::y).min().orElse(module.result.site().entities().stream().mapToInt(PlacedEntity::top).min().orElseThrow());
        for (PlacedEntity e : module.result.site().entities()) {
            site.add(new PlacedEntity(e.name(), e.left() + right, e.top() + down, e.width(), e.height(), e.direction(), e.details()));
        }
        row = 0;
        for (Port port : outputs) {
            row = join(item(module, port), isEvenedOut(module, port), edge, inside.column(port.x()) + shift, port.y() + down, Math.max(row, port.y() + down + 1));
        }
        stations.addAll(module.result.stations());
        for (ItemNet net : module.result.scarce()) {
            plannedNets.stream().filter(n -> n.item.equals(net.item)).forEach(scarce::add);
        }
        for (BusItem item : items.values()) {
            if (!item.isFluid() && module.makes(item.net) && item.joinsLeft == 0 && item.tapsLeft > 0) {
                balance(item, item.readyRow);
                gather(item, edge, item.readyRow);
            }
        }
        int bottom = site.entities().stream().filter(e -> edge.position(e) >= 0).mapToInt(e -> e.top() + e.height()).max().orElse(0);
        return Math.max(row, bottom);
    }

    private boolean isTooClose(BusModule module, List<Port> inputs, int[] entries, int top) {
        for (int i = 0; i < entries.length; i++) {
            if (item(module, inputs.get(i)).isFluid() && top - entries[i] == 2) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether a branch may need more than one side of a belt can carry. A branch that needs even more than a junction
     * lets through stays a single one and takes both sides.
     */
    private static boolean isDouble(BusModule module, BusItem item) {
        double supply = module.local(item.net).supply;
        return !item.isFluid() && item.columns.length > 1 && supply > item.usableBelt() / 2 && supply <= item.net.belt.itemsPerSecond() * JUNCTION_SHARE;
    }

    /** Nearest place to the bus that leaves room for what stands between it and this end of the area. */
    private int firstPosition(BusModule module, Port port) {
        return isEvenedOut(module, port) ? BALANCER_WIDTH : port.isInput() && isDouble(module, item(module, port)) ? MEETING_POSITION + 1 : MEETING_POSITION;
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
     * Two branches that enter one belt from both sides, each on its own lane. Machines often empty one side of all belts
     * of an item. A single branch would then carry only half a belt, although the other side stands full on the bus.
     *
     * @return row in which the common belt reaches the position
     */
    private int tapTwice(BusItem item, BusEdge edge, int position, int firstRow) {
        Belt belt = item.net.belt;
        int first = tap(item, edge, MEETING_POSITION, firstRow);
        int second = tap(item, edge, MEETING_POSITION, first + 2);
        for (int row = first; row < second - 1; row++) {
            site.beltTile(belt, new Tile(edge.column(MEETING_POSITION), row), Direction.SOUTH);
        }
        site.beltTile(belt, new Tile(edge.column(MEETING_POSITION), second), Direction.NORTH);
        for (int i = MEETING_POSITION; i < position; i++) {
            site.beltTile(belt, new Tile(edge.column(i), second - 1), edge.outwards());
        }
        return second - 1;
    }

    /** Leads a branch from the bus to a position beside it in the first row that has room for it. @return that row */
    private int tap(BusItem item, BusEdge edge, int position, int firstRow) {
        int column = edge.column(position);
        if (item.tapsLeft == 1 && item.lanes.size() > 1 && !item.net.isDelivered) {
            gather(item, edge, Math.max(item.readyRow, firstRow));
        } else if (item.lanes.size() > 1 && item.isFullInEast != edge.isEast()) {
            gather(item, edge, item.readyRow);
        }
        item.tapsLeft--;
        for (int row = firstRow; row < firstRow + LARGEST_DELAY; row++) {
            if (item.isFluid()) {
                BusRows.Way way = rows.pipeWay(row, item.columns[0], column);
                if (way != null) {
                    rows.build(way, null);
                    item.knots.add(row);
                    return used(row);
                }
                continue;
            }
            BusLane lane = edge.outwards(item.lanes).getLast();
            int beside = lane.x + edge.step();
            boolean isLast = item.tapsLeft == 0 && !item.net.isDelivered;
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
                split(item.net.belt, edge, lane, beside, splitter);
                site.beltTile(item.net.belt, new Tile(beside, row), edge.outwards());
            }
            rows.build(way, item.net.belt);
            used(row);
            if (!isLast) {
                gather(item, edge, row);
            }
            return row;
        }
        throw new IllegalStateException("No room on the main bus for a branch of " + item.net.item);
    }

    private int used(int row) {
        lastRow = Math.max(lastRow, row);
        return row;
    }

    private void split(Belt belt, BusEdge edge, BusLane lane, int beside, int row) {
        lane.split(row);
        site.splitter(belt, new Tile(lane.x, row), new Tile(beside, row), Direction.SOUTH, edge.outerOutput());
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
        if (item.tapsLeft == 0 && item.net.isDelivered) {
            needed = Math.clamp((int) Math.ceil(item.net.delivery / item.usableBelt() - 1e-3), 1, needed);
        } else if (item.tapsLeft == 1 && !item.net.isDelivered) {
            needed = 1;
        }
        int dropped = lanes.size() - needed;
        int row = firstRow;
        for (int i = 0; i + 1 < lanes.size(); i++) {
            BusLane far = lanes.get(i);
            BusLane near = lanes.get(i + 1);
            boolean isEnd = i < dropped;
            boolean isAcross = Math.abs(near.x - far.x) > 1;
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
        site.splitter(belt, new Tile(near.x - edge.step(), row + 2), new Tile(near.x, row + 2), Direction.SOUTH, edge.outerOutput());
        rows.close(near.x - edge.step(), row + 3);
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
        for (int round = 0; groups.size() > 1 && round < ROUNDS_BETWEEN_GROUPS; round++) {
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
    private int join(BusItem item, boolean isEvenedOut, BusEdge edge, int position, int exit, int firstRow) {
        int column = edge.column(position);
        if (item.packs != null) {
            return joinPacks(item, edge, column, exit, firstRow);
        }
        item.joinsLeft--;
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
            int lane = item.columns[item.suppliedLanes + item.started];
            int busRow = isEvenedOut ? row + 1 : row;
            // A splitter at the edge of the area could push items onto a belt right below it.
            if (row < exit + 2 || !rows.canStart(item.net.belt, lane, busRow)) {
                continue;
            }
            BusRows.Way way = rows.beltWay(item.net.belt, busRow, isEvenedOut ? edge.column(1) : column, lane);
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
            item.lanes.add(rows.start(belt, lane, busRow));
            item.started++;
            item.readyRow = Math.max(item.readyRow, busRow + 1);
            item.madeRow = Math.max(item.madeRow, busRow + 1);
            used(busRow);
            return row + (isEvenedOut ? 3 : 1);
        }
        throw new IllegalStateException("No room on the main bus for " + item.net.item);
    }

    /** Puts packs on their lane of the common belt: from the side of the area, or around it from the other one. */
    private int joinPacks(BusItem item, BusEdge edge, int column, int exit, int firstRow) {
        BusItem.PackColumn packs = item.packs;
        Belt belt = packs.line.belt();
        int x = packs.place.columns[0];
        boolean isAround = item.isWestLane == edge.isEast();
        int beside = x - edge.step();
        int turn = beside - edge.step();
        item.joinsLeft--;
        for (int row = Math.max(firstRow, exit + 2); row < firstRow + LARGEST_DELAY; row++) {
            int entrance = isAround ? row + 1 : row;
            // With a belt behind the entrance the common belt stays straight, so the packs keep to one lane.
            if (packs.lane == null ? !rows.canStart(belt, x, row - 1) : !rows.startEarlier(packs.lane, row - 1) || !packs.lane.isOrdinary(entrance)) {
                continue;
            }
            if (isAround && !(rows.canClear(turn, row, row + 1) && rows.canClear(beside, row, row + 1))) {
                continue;
            }
            BusLane lane = packs.lane == null ? rows.start(belt, x, row - 1) : packs.lane;
            BusRows.Way way = rows.beltWay(belt, row, column, isAround ? turn : x);
            if (way == null) {
                if (packs.lane == null) {
                    rows.forget(lane);
                }
                continue;
            }
            packs.lane = lane;
            packs.present.add(item.net.item);
            for (int y = exit + 1; y < row; y++) {
                site.beltTile(belt, new Tile(column, y), Direction.SOUTH);
            }
            site.beltTile(belt, new Tile(column, row), edge.inwards());
            rows.build(way, belt);
            if (isAround) {
                rows.clear(turn, row, row + 1);
                rows.clear(beside, row + 1, row + 1);
                site.beltTile(belt, new Tile(turn, row), Direction.SOUTH);
                site.beltTile(belt, new Tile(turn, row + 1), edge.outwards());
                site.beltTile(belt, new Tile(beside, row + 1), edge.outwards());
            }
            lane.enter(entrance);
            return used(entrance) + 1;
        }
        throw new IllegalStateException("No room on the main bus for " + item.net.item);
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
        ordinaryItems().filter(i -> !i.isFluid() && i.net.isDelivered).forEach(i -> balance(i, i.readyRow));
        int bottom = Math.max(lastRow, rows.lastClosed()) + 3;
        List<Port> ports = new ArrayList<>();
        List<PlacedEntity> pumps = new ArrayList<>();
        List<PackLine.End> ends = new ArrayList<>();
        packColumns().forEach(p -> {
            p.lane.end(bottom, Direction.SOUTH);
            ends.add(new PackLine.End(p.line, p.lane.x, bottom, p.present));
        });
        for (BusItem item : ordinaryItems().toList()) {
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
                ports.add(new Port(net.item, true, net.supply / item.suppliedLanes, item.columns[i], 0));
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
                ? new CompactBuilder.Result(site, ports, Collections.unmodifiableList(stations), scarce, ends) : null;
    }
}
