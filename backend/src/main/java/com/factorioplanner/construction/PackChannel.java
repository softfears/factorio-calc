package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.logistics.Belt;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;


/**
 * The strip between the factory and its laboratories, in which the packs meet on their common belts.
 *
 * <p>Every output of the factory turns west in a row of its own, the westernmost one first, so they never cross. The
 * common belts run south on their western side. A pack enters its lane from that side of the belt; for the far lane it
 * dives under the belt and turns back. Whatever is not a pack goes on to the western edge.
 */
final class PackChannel {

    /** Room for the turn on one side of a common belt and for the arrival on the other. */
    private static final int SPACING = 4;
    /** A pipe going down needs two tiles for a pair of underground ends. */
    private static final int LEAD = 3;
    private static final int ROWS_PER_PORT = 2;

    private final BuildingSite site;
    private final int pipeReach;
    /** Column and first tile that is still to be built of every common belt. */
    private final Map<PackLine, int[]> collectors = new LinkedHashMap<>();
    private final List<Port> ports = new ArrayList<>();
    private int row;
    private int edge;

    PackChannel(BuildingSite site, int pipeReach) {
        this.site = site;
        this.pipeReach = pipeReach;
    }

    /** Ports of the whole blueprint after {@link #build}. */
    List<Port> ports() {
        return ports;
    }

    int column(PackLine line) {
        return collectors.get(line)[0];
    }

    int firstRow(PackLine line) {
        return collectors.get(line)[1];
    }

    /**
     * @param turnsInputs whether the inputs at the top have to come from the west too, because something will stand above
     * @return first free row below the strip
     */
    int build(CompactBuilder.Result factory, Laboratories laboratories, Function<String, Belt> beltOf, boolean turnsInputs) {
        List<Port> outputs = new ArrayList<>(factory.ports().stream().filter(p -> !p.isInput()).sorted(Comparator.comparingInt(Port::x)).toList());
        List<Port> inputs = factory.ports().stream().filter(Port::isInput).sorted(Comparator.comparingInt(Port::x)).toList();
        factory.packLines().forEach(e -> collectors.put(e.line(), new int[]{e.x(), e.y() + 1}));
        int bottom = site.entities().stream().mapToInt(e -> e.top() + e.height()).max().orElse(0);
        row = bottom + LEAD;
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
        if (turnsInputs && !inputs.isEmpty()) {
            edge = Math.min(edge, inputs.getFirst().x() - LEAD);
        }

        Set<String> made = new HashSet<>();
        factory.packLines().forEach(e -> made.addAll(e.present()));
        for (Port port : outputs) {
            PackLine line = laboratories.lines().stream().filter(l -> l.carries(port.itemId())).findFirst().orElse(null);
            if (line == null) {
                leaveWest(port, beltOf.apply(port.itemId()));
            } else {
                made.add(port.itemId());
                Belt belt = line.belt();
                descend(belt, port);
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
        int below = row;
        if (turnsInputs) {
            row = site.entities().stream().mapToInt(PlacedEntity::top).min().orElse(0) - LEAD;
            for (Port port : inputs) {
                arriveFromWest(port, beltOf.apply(port.itemId()));
                row -= ROWS_PER_PORT;
            }
        } else {
            ports.addAll(inputs);
        }
        return below;
    }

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

    /** From below the port to the row in which it turns. */
    private void descend(Belt belt, Port port) {
        for (int y = port.y() + 1; y < row; y++) {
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
            descend(belt, port);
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
                if (!blocked.contains(exit.x()) && (isLast || left - length >= 2 && !blocked.contains(exit.x() + direction.dx))) {
                    site.undergroundPipe(at, exit);
                    if (isLast) {
                        return;
                    }
                    at = exit.next(direction);
                    break;
                }
                length--;
            }
        }
    }
}
