package com.factorioplanner.construction;

import com.factorioplanner.logistics.Belt;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.stream.IntStream;

/** The tiles of the main bus: its belts and pipes, and the ways that cross them from west to east or back. */
final class BusRows {

    private static final double IMPOSSIBLE = Double.POSITIVE_INFINITY;
    private static final double DIVE = 3;
    /** Making a belt of the bus dive is possible, but looks messy. */
    private static final double MOVE_ASIDE = 6;
    /** Since version 2.0 a pipe stops working when it spreads over more than 320 tiles. This leaves room for the pipes in the areas. */
    private static final int LONGEST_PIPE = 200;

    /** A stretch of a way: one piece on the surface, or a pair of underground ends. */
    private record Piece(int from, int to) {
    }

    /** Pieces in one row between two corners, without the corners. */
    record Way(int row, int from, int to, Direction direction, List<Piece> pieces) {

        /** Touching counts too, because pipes that touch are connected. */
        boolean meets(int first, int last) {
            return Math.min(from, to) - 1 <= Math.max(first, last) && Math.min(first, last) - 1 <= Math.max(from, to);
        }
    }

    private final BuildingSite site;
    private final int pipeReach;
    private final Map<Integer, List<BusLane>> lanes = new HashMap<>();
    /** First row of the pipe in a column. */
    private final Map<Integer, Integer> pipes = new HashMap<>();
    /** Tiles where a belt would take items from a splitter or from the end of another belt. */
    private final Set<Tile> closed = new HashSet<>();
    /** Ways by row. Areas on both sides of the bus may use the same row when their ways do not meet. */
    private final Map<Integer, List<Way>> ways = new HashMap<>();

    BusRows(BuildingSite site, int pipeReach) {
        this.site = site;
        this.pipeReach = pipeReach;
    }

    BusLane start(Belt belt, int x, int row) {
        BusLane lane = new BusLane(belt, x, row);
        occupied(x, row).forEach(r -> lane.hide(r, r));
        lanes.computeIfAbsent(x, k -> new ArrayList<>()).add(lane);
        return lane;
    }

    void forget(BusLane lane) {
        lanes.get(lane.x).remove(lane);
    }

    /** Keeps a column for a pipe. */
    void reserve(int x, int firstRow) {
        pipes.put(x, firstRow);
    }

    private BusLane lane(int x, int row) {
        return lanes.getOrDefault(x, List.of()).stream().filter(l -> l.isVisible(row)).findFirst().orElse(null);
    }

    // --- tiles -----------------------------------------------------------------------------------

    /** Whether something can stand on these tiles of a column, if need be with a belt of the bus below it. */
    boolean canClear(int x, int first, int last) {
        for (int row = first; row <= last; row++) {
            if (pipes.containsKey(x) || !site.isFree(new Tile(x, row)) || closed.contains(new Tile(x, row))) {
                return false;
            }
            BusLane lane = lane(x, row);
            if (lane != null && !lane.canHide(first, last)) {
                return false;
            }
        }
        return true;
    }

    void clear(int x, int first, int last) {
        for (int row = first; row <= last; row++) {
            BusLane lane = lane(x, row);
            if (lane != null) {
                lane.hide(first, last);
            }
        }
    }

    /** @param ending belt that stops above the tile, or {@code null} */
    boolean canClose(int x, int row, BusLane ending) {
        BusLane lane = lane(x, row);
        return site.isFree(new Tile(x, row)) && (lane == null || lane == ending);
    }

    void close(int x, int row) {
        closed.add(new Tile(x, row));
    }

    int lastClosed() {
        return closed.stream().mapToInt(Tile::y).max().orElse(0);
    }

    /** Whether a new belt of the bus can start here and run on. It dives below what already crosses its column. */
    boolean canStart(Belt belt, int x, int row) {
        if (lane(x, row) != null || closed.stream().anyMatch(t -> t.x() == x && t.y() >= row)) {
            return false;
        }
        BusLane lane = new BusLane(belt, x, row);
        for (int taken : occupied(x, row)) {
            if (!lane.canHide(taken, taken)) {
                return false;
            }
            lane.hide(taken, taken);
        }
        return true;
    }

    /**
     * Lets a belt of the bus begin in an earlier row, if there is room for it.
     *
     * @return whether the belt now reaches the row
     */
    boolean startEarlier(BusLane lane, int row) {
        if (row >= lane.start) {
            return true;
        }
        int x = lane.x;
        int last = lane.start - 1;
        BusLane piece = new BusLane(lane.belt, x, row);
        piece.end = last;
        if (IntStream.rangeClosed(row, last).anyMatch(r -> lane(x, r) != null || closed.contains(new Tile(x, r)))) {
            return false;
        }
        for (int taken : occupied(x, row).headSet(lane.start)) {
            if (!piece.canHide(taken, taken)) {
                return false;
            }
            piece.hide(taken, taken);
        }
        lane.startWith(piece);
        return true;
    }

    /** Rows from the given one on in which something stands in a column. */
    private SortedSet<Integer> occupied(int x, int firstRow) {
        SortedSet<Integer> rows = new TreeSet<>();
        for (PlacedEntity e : site.entities()) {
            if (e.left() <= x && x < e.left() + e.width()) {
                for (int row = Math.max(firstRow, e.top()); row < e.top() + e.height(); row++) {
                    rows.add(row);
                }
            }
        }
        return rows;
    }

    // --- ways ------------------------------------------------------------------------------------

    /** @return the simplest way for a belt between two corners in a row, or {@code null} */
    Way beltWay(Belt belt, int row, int from, int to) {
        return way(row, from, to, belt.undergroundDistance(), true);
    }

    /** Pipes only surface to dive again, because pipes that touch are connected. */
    Way pipeWay(int row, int from, int to) {
        return way(row, from, to, pipeReach, false);
    }

    private Way way(int row, int from, int to, int reach, boolean isBelt) {
        if (ways.getOrDefault(row, List.of()).stream().anyMatch(w -> w.meets(from, to))) {
            return null;
        }
        int step = Integer.signum(to - from);
        int length = Math.abs(to - from) - 1;
        double[] tileCost = new double[length];
        for (int i = 0; i < length; i++) {
            tileCost[i] = cost(from + step * (i + 1), row, isBelt);
        }
        double[] best = new double[length + 1];
        int[] previous = new int[length + 1];
        Arrays.fill(best, IMPOSSIBLE);
        best[0] = 0;
        for (int i = 0; i < length; i++) {
            if (best[i] == IMPOSSIBLE || tileCost[i] == IMPOSSIBLE) {
                continue;
            }
            if (isBelt && best[i] + tileCost[i] < best[i + 1]) {
                best[i + 1] = best[i] + tileCost[i];
                previous[i + 1] = i;
            }
            for (int n = 1; n <= reach && i + n < length; n++) {
                double cost = best[i] + tileCost[i] + tileCost[i + n] + DIVE;
                if (cost < best[i + n + 1]) {
                    best[i + n + 1] = cost;
                    previous[i + n + 1] = i;
                }
            }
        }
        if (best[length] == IMPOSSIBLE) {
            return null;
        }
        List<Piece> pieces = new ArrayList<>();
        for (int end = length; end > 0; end = previous[end]) {
            pieces.addFirst(new Piece(from + step * (previous[end] + 1), from + step * end));
        }
        return new Way(row, from, to, step > 0 ? Direction.EAST : Direction.WEST, pieces);
    }

    private double cost(int x, int row, boolean isBelt) {
        Tile tile = new Tile(x, row);
        if (pipes.containsKey(x) || !site.isFree(tile) || isBelt && closed.contains(tile)) {
            return IMPOSSIBLE;
        }
        BusLane lane = lane(x, row);
        return lane == null ? 1 : lane.canHide(row, row) ? MOVE_ASIDE : IMPOSSIBLE;
    }

    /** @param belt {@code null} for a pipe */
    void build(Way way, Belt belt) {
        ways.computeIfAbsent(way.row(), k -> new ArrayList<>()).add(way);
        for (Piece piece : way.pieces()) {
            Tile from = new Tile(piece.from(), way.row());
            Tile to = new Tile(piece.to(), way.row());
            clear(from.x(), way.row(), way.row());
            clear(to.x(), way.row(), way.row());
            if (belt == null) {
                site.undergroundPipe(from, to);
            } else if (from.equals(to)) {
                site.beltTile(belt, from, way.direction());
            } else {
                site.undergroundBelt(belt, from, to);
            }
        }
    }

    // --- pipes -----------------------------------------------------------------------------------

    /** Pipe through these rows of a column, both included; nothing when there are none. */
    void uprightPipe(int x, int first, int last) {
        int row = first;
        while (row < last) {
            int exit = Math.min(last, row + pipeReach);
            // A single tile left over would need an ordinary pipe.
            exit -= exit == last - 1 ? 1 : 0;
            site.undergroundPipe(new Tile(x, row), new Tile(x, exit));
            row = exit + 1;
        }
        if (row == last) {
            site.pipe(new Tile(x, row));
        }
    }

    /** @return pumps, which need electricity */
    List<PlacedEntity> pipeLane(int x, SortedSet<Integer> knots) {
        List<PlacedEntity> pumps = new ArrayList<>();
        Integer before = null;
        int start = knots.first();
        for (int knot : knots) {
            site.pipe(new Tile(x, knot));
            if (before != null) {
                int next = before + 1;
                // Everything flows south, because suppliers stand north of the areas that need them.
                while (knot - start > LONGEST_PIPE && knot - next >= 2) {
                    int row = Math.clamp(start + LONGEST_PIPE, next, knot - 2);
                    // A single tile before the pump would need an ordinary pipe, which could touch others.
                    row -= row == next + 1 ? 1 : 0;
                    uprightPipe(x, next, row - 1);
                    PlacedEntity pump = new PlacedEntity(BuildingSite.PUMP, x, row, 1, 2, Direction.SOUTH, PlacedEntity.PLAIN);
                    site.add(pump);
                    pumps.add(pump);
                    start = row;
                    next = row + 2;
                }
                uprightPipe(x, next, knot - 1);
            }
            before = knot;
        }
        return pumps;
    }

    /** Lays the belts of the bus around everything that crosses them. */
    void build() {
        lanes.values().forEach(column -> column.forEach(l -> l.build(site)));
    }
}
