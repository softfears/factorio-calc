package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.logistics.Belt;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Builds a main bus: parallel belts from north to south, and east of them areas of machines that take what they need
 * and give back what they make.
 *
 * <p>Branches always leave the easternmost belt of an item. After each of them a row of splitters moves items east from
 * belt to belt, so that the easternmost one is full again. Every branch has a row of its own above its area, the
 * branch to the easternmost entrance first, so they never cross each other. Below the area the outputs go back the same way.
 */
final class BusBuilder {

    private static final int FAILURES_ACCEPTED = 40;
    private static final int LARGEST_DELAY = 400;
    /** Columns beside the bus in which the two sides of a belt are evened out. */
    private static final int BALANCER_WIDTH = 6;
    /** Where two branches become one belt. */
    private static final int MEETING_COLUMN = 1;
    /** The output of a splitter that is nearer to the areas. */
    private static final String EASTERN_OUTPUT = "left";

    private final RowDesigner designer;
    private final Pole pole;
    private final int pipeReach;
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
    BusBuilder(RowDesigner designer, Map<String, RowTask> tasks, List<ItemNet> nets, List<PackLine> packLines, Pole pole, int pipeReach) {
        this.packLines = packLines;
        this.designer = designer;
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
        readItems(modules);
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
        int row = 2;
        for (BusModule module : modules) {
            row = place(module, row);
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
    private int place(BusModule module, int firstRow) {
        List<Port> inputs = module.ports(true);
        List<Port> outputs = module.ports(false);
        int west = module.result.site().entities().stream().mapToInt(PlacedEntity::left).min().orElseThrow();
        int shift = 1 - west;
        for (Port port : module.result.ports()) {
            shift = Math.max(shift, (item(module, port).isEvenedOut ? BALANCER_WIDTH : 1) - port.x());
        }
        int row = firstRow;
        int[] entries = new int[inputs.size()];
        for (int i = inputs.size() - 1; i >= 0; i--) {
            BusItem item = item(module, inputs.get(i));
            int column = inputs.get(i).x() + shift;
            if (isDouble(module, item)) {
                entries[i] = tapTwice(item, column, row);
                row = entries[i] + 2;
            } else {
                entries[i] = tap(item, column, row);
                row = entries[i] + 1;
            }
        }
        // A single tile between two corners would connect neighbouring pipes.
        int top = row;
        while (isTooClose(module, inputs, entries, top)) {
            top++;
        }
        for (int i = 0; i < entries.length; i++) {
            descend(item(module, inputs.get(i)), inputs.get(i).x() + shift, entries[i], top);
        }
        int down = top - inputs.stream().mapToInt(Port::y).min().orElse(module.result.site().entities().stream().mapToInt(PlacedEntity::top).min().orElseThrow());
        for (PlacedEntity e : module.result.site().entities()) {
            site.add(new PlacedEntity(e.name(), e.left() + shift, e.top() + down, e.width(), e.height(), e.direction(), e.details()));
        }
        row = 0;
        for (Port port : outputs) {
            row = join(item(module, port), port.x() + shift, port.y() + down, Math.max(row, port.y() + down + 1));
        }
        stations.addAll(module.result.stations());
        for (ItemNet net : module.result.scarce()) {
            plannedNets.stream().filter(n -> n.item.equals(net.item)).forEach(scarce::add);
        }
        for (BusItem item : items.values()) {
            if (!item.isFluid() && module.makes(item.net) && item.joinsLeft == 0 && item.tapsLeft > 0) {
                gather(item, item.readyRow);
            }
        }
        int bottom = site.entities().stream().mapToInt(e -> e.left() < 0 ? 0 : e.top() + e.height()).max().orElse(0);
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

    /** Whether a branch may need more than one side of a belt can carry. */
    private static boolean isDouble(BusModule module, BusItem item) {
        return !item.isFluid() && item.columns.length > 1 && module.local(item.net).supply > item.usableBelt() / 2;
    }

    // --- branches --------------------------------------------------------------------------------

    /**
     * Two branches that enter one belt from both sides, each on its own lane. Machines often empty one side of all belts
     * of an item. A single branch would then carry only half a belt, although the other side stands full on the bus.
     *
     * @return row in which the common belt reaches the column
     */
    private int tapTwice(BusItem item, int column, int firstRow) {
        Belt belt = item.net.belt;
        int first = tap(item, MEETING_COLUMN, firstRow);
        int second = tap(item, MEETING_COLUMN, first + 2);
        for (int row = first; row < second - 1; row++) {
            site.beltTile(belt, new Tile(MEETING_COLUMN, row), Direction.SOUTH);
        }
        site.beltTile(belt, new Tile(MEETING_COLUMN, second), Direction.NORTH);
        for (int x = MEETING_COLUMN; x < column; x++) {
            site.beltTile(belt, new Tile(x, second - 1), Direction.EAST);
        }
        return second - 1;
    }

    /** Leads a branch from the bus to a column in the first row that has room for it. @return that row */
    private int tap(BusItem item, int column, int firstRow) {
        if (item.tapsLeft == 1 && item.lanes.size() > 1 && !item.net.isDelivered) {
            gather(item, Math.max(item.readyRow, firstRow));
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
            BusLane lane = item.east();
            boolean isLast = item.tapsLeft == 0 && !item.net.isDelivered;
            int splitter = row - 1;
            boolean isPossible = isLast ? row >= item.readyRow && lane.isOrdinary(row) && lane.isUntouchedAfter(row)
                    : splitter >= item.readyRow && lane.isOrdinary(splitter) && rows.canClear(lane.x + 1, splitter, row);
            if (!isPossible) {
                continue;
            }
            BusRows.Way way = rows.beltWay(item.net.belt, row, isLast ? lane.x : lane.x + 1, column);
            if (way == null) {
                continue;
            }
            if (isLast) {
                lane.end(row, Direction.EAST);
            } else {
                rows.clear(lane.x + 1, splitter, row);
                split(item.net.belt, lane, lane.x + 1, splitter);
                site.beltTile(item.net.belt, new Tile(lane.x + 1, row), Direction.EAST);
            }
            rows.build(way, item.net.belt);
            used(row);
            if (!isLast) {
                gather(item, row);
            }
            return row;
        }
        throw new IllegalStateException("No room on the main bus for a branch of " + item.net.item);
    }

    private int used(int row) {
        lastRow = Math.max(lastRow, row);
        return row;
    }

    private void split(Belt belt, BusLane lane, int beside, int row) {
        lane.split(row);
        site.splitter(belt, new Tile(lane.x, row), new Tile(beside, row), Direction.SOUTH, EASTERN_OUTPUT);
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

    /** Fills the easternmost belt of an item from its neighbours. Belts that nobody needs any more end here. */
    private void gather(BusItem item, int firstRow) {
        int needed = item.lanes.size();
        if (item.tapsLeft == 0 && item.net.isDelivered) {
            needed = Math.clamp((int) Math.ceil(item.net.delivery / item.usableBelt() - 1e-3), 1, needed);
        } else if (item.tapsLeft == 1 && !item.net.isDelivered) {
            needed = 1;
        }
        int dropped = item.lanes.size() - needed;
        int row = firstRow;
        for (int i = 0; i + 1 < item.lanes.size(); i++) {
            BusLane west = item.lanes.get(i);
            BusLane east = item.lanes.get(i + 1);
            boolean isEnd = i < dropped;
            boolean isAcross = east.x > west.x + 1;
            while (!(isAcross ? canCross(west, east, row) : west.isOrdinary(row) && east.isOrdinary(row))
                    || isEnd && !(west.isUntouchedAfter(row) && rows.canClose(west.x, row + 1, west))) {
                row++;
            }
            if (isAcross) {
                cross(item.net.belt, west, east, row);
            } else {
                split(item.net.belt, west, east.x, row);
                east.split(row);
            }
            if (isEnd) {
                west.end(row, Direction.SOUTH);
                rows.close(west.x, row + 1);
            }
            row += isAcross ? 3 : 1;
        }
        item.lanes.subList(0, dropped).clear();
        item.readyRow = row;
        used(row);
    }

    /** Between two groups the items change over in the free columns. */
    private boolean canCross(BusLane west, BusLane east, int row) {
        return west.isOrdinary(row) && east.isOrdinary(row + 2) && rows.canClear(west.x + 1, row, row + 1) && rows.canClear(west.x + 2, row + 1, row + 2)
                && rows.canClose(west.x + 2, row + 3, null);
    }

    private void cross(Belt belt, BusLane west, BusLane east, int row) {
        split(belt, west, west.x + 1, row);
        site.beltTile(belt, new Tile(west.x + 1, row + 1), Direction.EAST);
        site.beltTile(belt, new Tile(west.x + 2, row + 1), Direction.SOUTH);
        east.split(row + 2);
        site.splitter(belt, new Tile(east.x - 1, row + 2), new Tile(east.x, row + 2), Direction.SOUTH, EASTERN_OUTPUT);
        rows.close(east.x - 1, row + 3);
    }

    // --- outputs ---------------------------------------------------------------------------------

    /** Brings an output of an area to the bus, where it starts a new belt. @return first row that the next output can use */
    private int join(BusItem item, int column, int exit, int firstRow) {
        if (item.packs != null) {
            return joinPacks(item, column, exit, firstRow);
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
                    return used(row) + 1;
                }
                continue;
            }
            int lane = item.columns[item.suppliedLanes + item.started];
            int busRow = item.isEvenedOut ? row + 1 : row;
            // A splitter at the edge of the area could push items onto a belt right below it.
            if (row < exit + 2 || !rows.isFreeBelow(lane, busRow)) {
                continue;
            }
            BusRows.Way way = rows.beltWay(item.net.belt, busRow, item.isEvenedOut ? 1 : column, lane);
            if (way == null) {
                continue;
            }
            Belt belt = item.net.belt;
            for (int y = exit + 1; y < row; y++) {
                site.beltTile(belt, new Tile(column, y), Direction.SOUTH);
            }
            site.beltTile(belt, new Tile(column, row), Direction.WEST);
            if (item.isEvenedOut) {
                for (int x = column - 1; x > 4; x--) {
                    site.beltTile(belt, new Tile(x, row), Direction.WEST);
                }
                evenOut(belt, row);
            }
            rows.build(way, belt);
            item.lanes.add(rows.start(belt, lane, busRow));
            item.started++;
            item.readyRow = Math.max(item.readyRow, busRow + 1);
            used(busRow);
            return row + (item.isEvenedOut ? 3 : 1);
        }
        throw new IllegalStateException("No room on the main bus for " + item.net.item);
    }

    /** Puts packs on their lane of the common belt: from the east side, or around it from the west side. */
    private int joinPacks(BusItem item, int column, int exit, int firstRow) {
        BusItem.PackColumn packs = item.packs;
        Belt belt = packs.line.belt();
        int x = packs.place.columns[0];
        item.joinsLeft--;
        for (int row = Math.max(firstRow, exit + 2); row < firstRow + LARGEST_DELAY; row++) {
            int entrance = item.isWestLane ? row + 1 : row;
            // With a belt behind the entrance the common belt stays straight, so the packs keep to one lane.
            if (packs.lane == null ? !rows.isFreeBelow(x, row - 1) : !packs.lane.isOrdinary(entrance)) {
                continue;
            }
            if (item.isWestLane && !(rows.canClear(x - 2, row, row + 1) && rows.canClear(x - 1, row, row + 1))) {
                continue;
            }
            BusLane lane = packs.lane == null ? rows.start(belt, x, row - 1) : packs.lane;
            BusRows.Way way = rows.beltWay(belt, row, column, item.isWestLane ? x - 2 : x);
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
            site.beltTile(belt, new Tile(column, row), Direction.WEST);
            rows.build(way, belt);
            if (item.isWestLane) {
                rows.clear(x - 2, row, row + 1);
                rows.clear(x - 1, row + 1, row + 1);
                site.beltTile(belt, new Tile(x - 2, row), Direction.SOUTH);
                site.beltTile(belt, new Tile(x - 2, row + 1), Direction.EAST);
                site.beltTile(belt, new Tile(x - 1, row + 1), Direction.EAST);
            }
            lane.enter(entrance);
            return used(entrance) + 1;
        }
        throw new IllegalStateException("No room on the main bus for " + item.net.item);
    }

    /** Divides a belt that moves west and lets both halves enter it again from the sides, each on its own lane. */
    private void evenOut(Belt belt, int row) {
        site.splitter(belt, new Tile(4, row), new Tile(4, row + 1), Direction.WEST, null);
        site.belt(belt, new Tile(3, row), new Tile(2, row));
        site.beltTile(belt, new Tile(1, row), Direction.SOUTH);
        site.beltTile(belt, new Tile(3, row + 1), Direction.SOUTH);
        site.belt(belt, new Tile(3, row + 2), new Tile(2, row + 2));
        site.beltTile(belt, new Tile(1, row + 2), Direction.NORTH);
        site.beltTile(belt, new Tile(1, row + 1), Direction.WEST);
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
