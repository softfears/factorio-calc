package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.logistics.Belt;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * The strip between the factory and its laboratories, in which the packs meet on their common belts.
 *
 * <p>Each common belt starts right below the factory, runs past all outputs with its packs and turns south behind the last
 * one. A pack enters its lane from that side of the belt; for the far lane it dives under the belt and turns back. Outputs
 * for lower belts pass below. Whatever is not a pack turns west in a row of its own, the westernmost one first, so they
 * never cross.
 */
final class PackChannel {

    /** Room for the turn on one side of a common belt and for the arrival on the other. */
    private static final int SPACING = 4;
    /** A pipe going down needs two tiles for a pair of underground ends. */
    private static final int LEAD = 3;
    private static final int ROWS_PER_PORT = 2;
    /** A common belt, two rows in which packs turn back to it, and the rows where belts for others come up and dive. */
    private static final int ROWS_PER_TRUNK = 5;
    /** Rows of those that belts for others pass below. The slowest underground belt reaches that far. */
    private static final int TRUNK_DEPTH = 3;
    /** Free tiles between a common belt and an output that has nothing to do with it. */
    private static final int DISTANCE = 2;

    private final BuildingSite site;
    private final int pipeReach;
    private final boolean preferLocalFluids;
    private final List<Port> localFluids = new ArrayList<>();
    private final List<Port> localOutlets = new ArrayList<>();
    /** Column and first tile that is still to be built of every common belt. */
    private final Map<PackLine, int[]> collectors = new LinkedHashMap<>();
    /** Rows in which common belts run along the factory. */
    private final Set<Integer> trunks = new TreeSet<>();
    private final List<Port> ports = new ArrayList<>();
    /** Inputs at the top of the factory. */
    private final List<Port> inputs = new ArrayList<>();
    private int row;
    private int edge;

    PackChannel(BuildingSite site, int pipeReach) {
        this(site, pipeReach, true);
    }

    PackChannel(BuildingSite site, int pipeReach, boolean preferLocalFluids) {
        this.site = site;
        this.pipeReach = pipeReach;
        this.preferLocalFluids = preferLocalFluids;
    }

    /** Ports of the whole blueprint after {@link #build}. */
    List<Port> ports() {
        return Stream.concat(inputs.stream(), ports.stream()).toList();
    }

    int column(PackLine line) {
        return collectors.get(line)[0];
    }

    int firstRow(PackLine line) {
        return collectors.get(line)[1];
    }

    /**
     * @param isEastward  whether the common belts run to the eastern side of the factory
     * @return first free row below the strip
     */
    int build(CompactBuilder.Result factory, Laboratories laboratories, Function<String, Belt> beltOf, boolean isEastward) {
        List<Port> outputs = new ArrayList<>(factory.ports().stream().filter(p -> !p.isInput()).sorted(Comparator.comparingInt(Port::x)).toList());
        // Only inputs from above can be in the way of what will stand there.
        factory.ports().stream().filter(Port::isInput).sorted(Comparator.comparingInt(Port::x)).forEach(p -> (p.edge() == Edge.NORTH ? inputs : ports).add(p));
        int bottom = site.entities().stream().mapToInt(e -> e.top() + e.height()).max().orElse(0);
        row = bottom + LEAD;
        Set<String> made = new HashSet<>();
        List<Port> gathered = gather(laboratories.lines(), outputs, isEastward);
        gathered.forEach(p -> made.add(p.itemId()));
        outputs.removeAll(gathered);
        int west = Math.min(outputs.stream().mapToInt(Port::x).min().orElse(0),
                collectors.values().stream().mapToInt(c -> c[0]).min().orElse(0) - 1);
        for (PackLine line : laboratories.lines()) {
            if (!collectors.containsKey(line)) {
                west -= SPACING;
                collectors.put(line, new int[]{west + SPACING - 2, Integer.MAX_VALUE});
            }
        }
        edge = Math.min(site.entities().stream().mapToInt(PlacedEntity::left).min().orElse(0),
                collectors.values().stream().mapToInt(c -> c[0]).min().orElse(0) - 3);

        for (Port port : outputs) {
            PackLine line = laboratories.lines().stream().filter(l -> l.carries(port.itemId())).findFirst().orElse(null);
            if (line == null) {
                Belt belt = beltOf.apply(port.itemId());
                // A leftover fluid does not belong to the science-pack collector. Keep
                // its existing local pipe tap rather than taking it across the whole
                // factory to the side of the laboratory channel. The collector starts
                // at least LEAD rows beyond the factory, leaving room for a connection.
                if (preferLocalFluids && belt == null && port.edge() == Edge.SOUTH
                        && site.isFree(port.ahead(1))) {
                    localFluids.add(port);
                } else {
                    leaveWest(port, belt);
                }
            } else {
                made.add(port.itemId());
                Belt belt = line.belt();
                descend(belt, port, row);
                enter(line, port.itemId().equals(line.east()), port.x(), Direction.WEST);
            }
            row += ROWS_PER_PORT;
        }
        for (PackLine line : laboratories.lines()) {
            for (String pack : new String[]{line.west(), line.east()}) {
                if (pack != null && !made.contains(pack)) {
                    ports.add(new Port(pack, true, laboratories.use(pack), edge, row, Edge.WEST));
                    enter(line, pack.equals(line.east()), edge, Direction.EAST);
                    row += ROWS_PER_PORT;
                }
            }
        }
        return row;
    }

    /**
     * The science-pack paths and laboratories have now been placed. Keep each surplus
     * fluid outlet where it was, or bend it by a few tiles to a nearby accessible tap.
     * If there is no safe local outlet, the caller retries with the old perimeter route.
     */
    boolean finishLocalFluids() {
        for (Port source : localFluids) {
            Port tap = new LocalFluidOutlet(site).place(source, Stream.concat(ports().stream(), localFluids.stream())
                    .filter(p -> !p.equals(source)).toList());
            if (tap == null) {
                return false;
            }
            ports.add(tap);
            localOutlets.add(tap);
        }
        localFluids.clear();
        return true;
    }

    List<Port> localOutlets() {
        return List.copyOf(localOutlets);
    }

    // --- inputs when something will stand above the factory ----------------------------------------

    /** First column to the east of all inputs. */
    int inputsEnd() {
        return inputs.stream().mapToInt(p -> p.x() + 1).max().orElse(Integer.MIN_VALUE);
    }

    /** Whether the inputs get past the western side of what stands above, and sooner than round the corner of the factory. */
    boolean passesBeside(Area above) {
        int turned = Math.min(edge, inputs.isEmpty() ? edge : inputs.getFirst().x() - LEAD);
        int upwards = inputs.stream().mapToInt(p -> p.y() - above.y()).sum();
        int westwards = inputs.stream().mapToInt(p -> p.x() - turned).sum() + ROWS_PER_PORT * inputs.size() * inputs.size() / 2;
        return inputsEnd() + DISTANCE <= above.x() && upwards <= westwards;
    }

    /** Makes the inputs begin in the given row, straight above where they were. */
    void raiseInputs(int top, Function<String, Belt> beltOf) {
        for (Port port : inputs) {
            Tile start = new Tile(port.x(), top);
            Tile end = new Tile(port.x(), port.y() - 1);
            Belt belt = beltOf.apply(port.itemId());
            if (belt != null) {
                site.belt(belt, start, end);
            } else {
                pipe(start, end);
            }
            ports.add(new Port(port.itemId(), true, port.perSecond(), port.x(), top, port.edge()));
        }
        inputs.clear();
    }

    /** Makes the inputs begin at the western edge. */
    void turnInputs(Function<String, Belt> beltOf) {
        if (inputs.isEmpty()) {
            return;
        }
        edge = Math.min(edge, inputs.getFirst().x() - LEAD);
        row = site.entities().stream().mapToInt(PlacedEntity::top).min().orElse(0) - LEAD;
        for (Port port : inputs) {
            arriveFromWest(port, beltOf.apply(port.itemId()));
            row -= ROWS_PER_PORT;
        }
        inputs.clear();
    }

    // --- common belts along the factory ----------------------------------------------------------

    /**
     * Builds the common belts that run along the factory.
     *
     * @return outputs that lead to them; none when they stand too close together to turn back
     */
    private List<Port> gather(List<PackLine> lines, List<Port> outputs, boolean isEastward) {
        Map<PackLine, List<Port>> members = new LinkedHashMap<>();
        for (PackLine line : lines) {
            List<Port> own = outputs.stream().filter(p -> line.carries(p.itemId())).toList();
            if (!collectors.containsKey(line) && !own.isEmpty()) {
                members.put(line, own);
            }
        }
        List<Port> gathered = members.values().stream().flatMap(List::stream).toList();
        Direction along = isEastward ? Direction.EAST : Direction.WEST;
        Map<Port, Integer> returns = new HashMap<>();
        for (PackLine line : members.keySet()) {
            if (!planReturns(members.get(line).stream().filter(p -> !entersDirectly(line, p, along)).toList(), returns)) {
                return List.of();
            }
        }
        // The highest belt turns south last, so it never crosses the others.
        List<PackLine> fromInside = new ArrayList<>(members.keySet()).reversed();
        Set<Integer> others = outputs.stream().filter(p -> !gathered.contains(p)).map(Port::x).collect(Collectors.toSet());
        int column = gathered.stream().mapToInt(p -> p.x() * along.dx).max().orElse(0) * along.dx + (SPACING - 1) * along.dx;
        for (PackLine line : fromInside) {
            while (isNear(others, column)) {
                column += along.dx;
            }
            collectors.put(line, new int[]{column, Integer.MAX_VALUE});
            column += SPACING * along.dx;
        }
        for (Map.Entry<PackLine, List<Port>> entry : members.entrySet()) {
            PackLine line = entry.getKey();
            int turn = collectors.get(line)[0];
            // One tile before the first pack, so that the belt is straight where it arrives.
            int start = entry.getValue().stream().mapToInt(p -> p.x() * along.dx).min().orElseThrow() * along.dx - 2 * along.dx;
            for (int x = start; x != turn; x += along.dx) {
                site.beltTile(line.belt(), new Tile(x, row), along);
            }
            site.beltTile(line.belt(), new Tile(turn, row), Direction.SOUTH);
            collectors.get(line)[1] = row + 1;
            for (Port port : entry.getValue()) {
                join(line.belt(), port, returns.get(port));
            }
            trunks.add(row);
            row += ROWS_PER_TRUNK;
        }
        return gathered;
    }

    private static boolean isNear(Set<Integer> columns, int column) {
        return columns.stream().anyMatch(c -> Math.abs(c - column) <= DISTANCE);
    }

    /** Whether the lane of the pack is the one next to the factory. */
    private static boolean entersDirectly(PackLine line, Port port, Direction along) {
        // Behind the turn to the south the northern lane is the western one of a belt from the east.
        return port.itemId().equals(along == Direction.WEST ? line.west() : line.east());
    }

    /** Finds the side on which each belt turns back to the common one. */
    private static boolean planReturns(List<Port> ports, Map<Port, Integer> returns) {
        Set<Integer> used = new HashSet<>(ports.stream().map(Port::x).toList());
        for (Port port : ports) {
            Integer side = Stream.of(-1, 1).filter(s -> !used.contains(port.x() + s)).findFirst().orElse(null);
            if (side == null) {
                return false;
            }
            used.add(port.x() + side);
            returns.put(port, side);
        }
        return true;
    }

    /** @param side where the belt turns back from below, {@code null} when it enters from above */
    private void join(Belt belt, Port port, Integer side) {
        descend(belt, port, side == null ? row : row - 1);
        if (side == null) {
            return;
        }
        site.undergroundBelt(belt, new Tile(port.x(), row - 1), new Tile(port.x(), row + 1));
        Direction aside = side < 0 ? Direction.WEST : Direction.EAST;
        site.beltTile(belt, new Tile(port.x(), row + 2), aside);
        site.beltTile(belt, new Tile(port.x() + side, row + 2), Direction.NORTH);
        site.beltTile(belt, new Tile(port.x() + side, row + 1), Direction.NORTH);
    }

    // --- single belts and pipes ------------------------------------------------------------------

    /** Leads an input along the present row above the factory; the westernmost one runs lowest, so they never cross. */
    private void arriveFromWest(Port port, Belt belt) {
        Tile corner = new Tile(port.x(), row);
        Tile end = new Tile(port.x(), port.y() - 1);
        if (belt != null) {
            site.belt(belt, new Tile(edge, row), corner, end);
        } else {
            pipe(new Tile(edge, row), new Tile(port.x() - 1, row));
            site.pipe(corner);
            pipe(new Tile(port.x(), row + 1), end);
        }
        ports.add(new Port(port.itemId(), true, port.perSecond(), edge, row, Edge.WEST));
    }

    /** From below the port to the row before the given one, below all common belts on the way. */
    private void descend(Belt belt, Port port, int end) {
        for (int y = port.y() + 1; y < end; y++) {
            if (trunks.contains(y + 1)) {
                site.undergroundBelt(belt, new Tile(port.x(), y), new Tile(port.x(), y + 1 + TRUNK_DEPTH));
                y += 1 + TRUNK_DEPTH;
                continue;
            }
            site.beltTile(belt, new Tile(port.x(), y), Direction.SOUTH);
        }
    }

    /** Leads a belt along the row and puts its items on one lane of the common belt. */
    private void enter(PackLine line, boolean isEastLane, int from, Direction direction) {
        int[] collector = collectors.get(line);
        Belt belt = line.belt();
        int step = direction.dx;
        int near = collector[0] - step;
        // With a belt behind it the common belt stays straight, so items from the side keep to one lane.
        collector[1] = Math.min(collector[1], row - 1);
        boolean arrivesFromEast = direction == Direction.WEST;
        if (arrivesFromEast == isEastLane) {
            run(belt, from, near, direction);
            return;
        }
        int far = collector[0] + step;
        run(belt, from, far, direction);
        site.beltTile(belt, new Tile(far + step, row), Direction.SOUTH);
        site.beltTile(belt, new Tile(far + step, row + 1), direction.opposite());
        site.beltTile(belt, new Tile(far, row + 1), direction.opposite());
    }

    /** A straight belt in the present row that dives under every common belt on its way. */
    private void run(Belt belt, int from, int to, Direction direction) {
        int step = direction.dx;
        for (int x = from; x != to + step; x += step) {
            if (isCollector(x + step) && x != to) {
                site.undergroundBelt(belt, new Tile(x, row), new Tile(x + 2 * step, row));
                x += 2 * step;
            } else {
                site.beltTile(belt, new Tile(x, row), direction);
            }
        }
    }

    private boolean isCollector(int x) {
        return collectors.values().stream().anyMatch(c -> c[0] == x);
    }

    private void leaveWest(Port port, Belt belt) {
        if (belt != null) {
            descend(belt, port, row);
            run(belt, port.x(), edge, Direction.WEST);
        } else {
            Tile start = new Tile(port.x(), port.y() + 1);
            Tile corner = new Tile(port.x(), row);
            pipe(start, new Tile(port.x(), row - 1));
            site.pipe(corner);
            pipe(new Tile(port.x() - 1, row), new Tile(edge, row));
        }
        ports.add(new Port(port.itemId(), false, port.perSecond(), edge, row, Edge.WEST));
    }

    /** Pairs of underground pipes between two tiles, both included. */
    private void pipe(Tile from, Tile to) {
        Direction direction = from.towards(to);
        Set<Integer> blocked = new HashSet<>();
        if (direction.dx != 0) {
            collectors.values().forEach(c -> blocked.add(c[0]));
        } else {
            trunks.forEach(t -> IntStream.range(t, t + TRUNK_DEPTH).forEach(blocked::add));
        }
        Tile at = from;
        while (true) {
            int left = Math.abs(to.x() - at.x()) + Math.abs(to.y() - at.y());
            if (left == 0) {
                site.pipe(at);
                return;
            }
            int length = Math.min(left, pipeReach);
            while (true) {
                Tile exit = new Tile(at.x() + length * direction.dx, at.y() + length * direction.dy);
                boolean isLast = length == left;
                // The next pair starts right behind this one and may not leave a single tile over.
                Tile following = exit.next(direction);
                boolean isBlocked = blocked.contains(direction.dx != 0 ? exit.x() : exit.y())
                        || !isLast && (left - length < 2 || blocked.contains(direction.dx != 0 ? following.x() : following.y()));
                if (!isBlocked) {
                    site.undergroundPipe(at, exit);
                    if (isLast) {
                        return;
                    }
                    at = following;
                    break;
                }
                length--;
            }
        }
    }
}
