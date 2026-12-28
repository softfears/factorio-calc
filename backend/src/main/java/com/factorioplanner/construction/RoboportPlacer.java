package com.factorioplanner.construction;

import com.factorioplanner.logistics.Roboport;
import com.factorioplanner.production.RobotNetwork;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToLongFunction;

/**
 * Chooses free squares of a finished factory for roboports. They start from an even lattice, each on the free square
 * nearest to its point. Then come those that join the network and those that cover what is left.
 */
final class RoboportPlacer {

    /** Tiles by which the areas of neighbours overlap at least. */
    private static final int OVERLAP = 2;
    /** Points of the lattice are closer still, because roboports rarely fit exactly there. */
    private static final int LATTICE_OVERLAP = 4;
    /** Of all free squares one in so many columns and rows is enough to choose from when filling gaps. */
    private static final int SAMPLE = 5;
    /** Another roboport is not worth it for less of the transport area than this part of what it could cover. */
    private static final double WORTHWHILE = 0.2;
    private static final long FAR_FROM_NEIGHBOUR = 100_000;

    private final BuildingSite site;
    private final Area area;
    private final int size;
    private final int distance;
    private final int constructionDistance;
    private final int logisticDistance;
    private final boolean isForTransport;
    /** Tiles to which robots have to carry items, however far they are from the rest. */
    private final List<Tile> deliveries;
    /** Farthest apart, along both axes, that two roboports still work together. */
    private final int link;
    private final List<Tile> spots;
    private final List<Tile> sample;
    private final List<Tile> chosen = new ArrayList<>();

    /**
     * @param area       what has to be covered
     * @param margin     tiles around it on which roboports may stand too
     * @param deliveries tiles of the area to which robots carry items
     */
    RoboportPlacer(Roboport roboport, RobotNetwork network, BuildingSite site, Area area, int margin, List<Tile> deliveries) {
        this.site = site;
        this.area = area;
        this.size = roboport.size();
        this.deliveries = deliveries;
        this.isForTransport = network == RobotNetwork.TRANSPORT;
        this.constructionDistance = roboport.constructionDistance();
        this.logisticDistance = roboport.logisticDistance();
        this.distance = isForTransport ? logisticDistance : constructionDistance;
        this.link = 2 * logisticDistance - OVERLAP;
        this.spots = freeSpots(margin);
        this.sample = sample();
    }

    /** @return upper left tiles of the roboports; empty when there is no room for any */
    List<Tile> place() {
        if (spots.isEmpty()) {
            return List.of();
        }
        placeOnLattice();
        join();
        cover(distance, isForTransport ? (long) (WORTHWHILE * 4 * distance * distance) : 1);
        reachDeliveries();
        cover(constructionDistance, 1);
        dropSuperfluous();
        if (chosen.size() == 1) {
            // A lone roboport would have nobody to rebuild it.
            sample.stream().filter(s -> isLinked(s, chosen.getFirst()) && !overlap(s, chosen.getFirst()))
                    .max(Comparator.comparingInt(s -> apart(s, chosen.getFirst()))).ifPresent(chosen::add);
        }
        return List.copyOf(chosen);
    }

    /** Part of the area within the given distance of a roboport. */
    double share(int reach) {
        return 1 - (double) new Gaps(reach, chosen).count() / ((long) area.width() * area.height());
    }

    private List<Tile> freeSpots(int margin) {
        int left = area.x() - margin;
        int top = area.y() - margin;
        int width = area.width() + 2 * margin;
        int height = area.height() + 2 * margin;
        int[][] taken = new int[height + 1][width + 1];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                taken[y + 1][x + 1] = (site.isFree(new Tile(left + x, top + y)) ? 0 : 1) + taken[y][x + 1] + taken[y + 1][x] - taken[y][x];
            }
        }
        List<Tile> free = new ArrayList<>();
        for (int y = 0; y + size <= height; y++) {
            for (int x = 0; x + size <= width; x++) {
                if (taken[y + size][x + size] - taken[y][x + size] - taken[y + size][x] + taken[y][x] == 0) {
                    free.add(new Tile(left + x, top + y));
                }
            }
        }
        return free;
    }

    private List<Tile> sample() {
        Set<Tile> cells = new HashSet<>();
        return spots.stream().filter(s -> cells.add(new Tile(Math.floorDiv(s.x(), SAMPLE), Math.floorDiv(s.y(), SAMPLE)))).toList();
    }

    /**
     * For transport the areas have to follow one another in both directions. For repairs that is only needed along the
     * longer side, because the construction area is more than twice as wide.
     */
    private void placeOnLattice() {
        int step = link + OVERLAP - LATTICE_OVERLAP;
        int wideStep = isForTransport ? step : 2 * (constructionDistance - LATTICE_OVERLAP);
        boolean isUpright = area.height() >= area.width();
        int columns = Math.ceilDiv(area.width(), isUpright ? wideStep : step);
        int rows = Math.ceilDiv(area.height(), isUpright ? step : wideStep);
        double cellWidth = (double) area.width() / columns;
        double cellHeight = (double) area.height() / rows;
        Tile[][] lattice = new Tile[rows][columns];
        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < columns; column++) {
                double x = area.x() + (column + 0.5) * cellWidth - size / 2.0;
                double y = area.y() + (row + 0.5) * cellHeight - size / 2.0;
                List<Tile> neighbours = new ArrayList<>();
                if (row > 0 && cellHeight <= link && lattice[row - 1][column] != null) {
                    neighbours.add(lattice[row - 1][column]);
                }
                if (column > 0 && cellWidth <= link && lattice[row][column - 1] != null) {
                    neighbours.add(lattice[row][column - 1]);
                }
                lattice[row][column] = spots.stream()
                        .filter(s -> Math.abs(s.x() - x) <= cellWidth / 2 + size && Math.abs(s.y() - y) <= cellHeight / 2 + size)
                        .filter(s -> chosen.stream().noneMatch(c -> overlap(s, c)))
                        .min(Comparator.comparingDouble(s -> Math.pow(s.x() - x, 2) + Math.pow(s.y() - y, 2)
                                + FAR_FROM_NEIGHBOUR * neighbours.stream().filter(n -> !isLinked(s, n)).count())).orElse(null);
                if (lattice[row][column] != null) {
                    chosen.add(lattice[row][column]);
                }
            }
        }
        if (chosen.isEmpty()) {
            chosen.add(spots.getFirst());
        }
    }

    /** Adds the fewest roboports that make one network of all. Those that cannot be reached are given up. */
    private void join() {
        while (true) {
            Set<Tile> network = network(chosen);
            if (network.size() == chosen.size()) {
                return;
            }
            Set<Tile> others = new HashSet<>(chosen);
            others.removeAll(network);
            List<Tile> way = way(network, others);
            if (way == null) {
                List<Tile> larger = network.size() >= others.size() ? List.copyOf(network) : List.copyOf(others);
                chosen.retainAll(larger);
            } else {
                chosen.addAll(way);
            }
        }
    }

    private List<Tile> way(Set<Tile> from, Set<Tile> to) {
        Map<Tile, Tile> previous = new HashMap<>();
        Deque<Tile> open = new ArrayDeque<>(from);
        List<Tile> unseen = new ArrayList<>(sample.stream().filter(s -> chosen.stream().noneMatch(c -> overlap(s, c))).toList());
        while (!open.isEmpty()) {
            Tile at = open.poll();
            if (to.stream().anyMatch(t -> isLinked(at, t))) {
                List<Tile> way = new ArrayList<>();
                for (Tile step = at; previous.containsKey(step); step = previous.get(step)) {
                    way.add(step);
                }
                return way;
            }
            unseen.removeIf(s -> {
                if (!isLinked(at, s)) {
                    return false;
                }
                previous.put(s, at);
                return open.add(s);
            });
        }
        return null;
    }

    /** Extends the network to whatever is out of reach, each time by the roboport that covers the most of it. */
    private void cover(int reach, long worthwhile) {
        while (true) {
            Gaps gaps = new Gaps(reach, chosen);
            if (gaps.count() == 0) {
                return;
            }
            ToLongFunction<Tile> gain = gaps::within;
            Tile best = sample.stream().filter(s -> chosen.stream().anyMatch(c -> isLinked(s, c)) && chosen.stream().noneMatch(c -> overlap(s, c)))
                    .max(Comparator.comparingLong(gain)).orElse(null);
            if (best == null || gaps.within(best) < worthwhile) {
                return;
            }
            chosen.add(best);
        }
    }

    /** Adds roboports, also poorly placed ones, until robots carry items to every delivery that they can get to. */
    private void reachDeliveries() {
        List<Tile> waiting = new ArrayList<>(deliveries);
        while (true) {
            waiting.removeIf(d -> chosen.stream().anyMatch(c -> delivers(c, d)));
            ToLongFunction<Tile> gain = s -> waiting.stream().filter(d -> delivers(s, d)).count();
            Tile best = spots.stream().filter(s -> chosen.stream().anyMatch(c -> isLinked(s, c)) && chosen.stream().noneMatch(c -> overlap(s, c)))
                    .max(Comparator.comparingLong(gain)).orElse(null);
            if (best == null || gain.applyAsLong(best) == 0) {
                return;
            }
            chosen.add(best);
        }
    }

    boolean isDelivered(Tile tile) {
        return chosen.stream().anyMatch(c -> delivers(c, tile));
    }

    private boolean delivers(Tile roboport, Tile tile) {
        int x = tile.x() - roboport.x() - size / 2;
        int y = tile.y() - roboport.y() - size / 2;
        return x >= -logisticDistance && x < logisticDistance && y >= -logisticDistance && y < logisticDistance;
    }

    /** Takes away roboports without which the network still holds together and covers as much. */
    private void dropSuperfluous() {
        for (Tile candidate : List.copyOf(chosen)) {
            List<Tile> rest = chosen.stream().filter(c -> !c.equals(candidate)).toList();
            if (rest.size() > 1 && network(rest).size() == rest.size()
                    && new Gaps(distance, rest).count() == new Gaps(distance, chosen).count()
                    && new Gaps(constructionDistance, rest).count() == new Gaps(constructionDistance, chosen).count()) {
                chosen.remove(candidate);
            }
        }
    }

    private Set<Tile> network(List<Tile> all) {
        Set<Tile> joined = new HashSet<>(Set.of(all.getFirst()));
        Deque<Tile> open = new ArrayDeque<>(joined);
        while (!open.isEmpty()) {
            Tile from = open.poll();
            all.stream().filter(t -> isLinked(from, t) && joined.add(t)).forEach(open::add);
        }
        return joined;
    }

    private boolean isLinked(Tile a, Tile b) {
        return apart(a, b) <= link;
    }

    private boolean overlap(Tile a, Tile b) {
        return apart(a, b) < size;
    }

    private static int apart(Tile a, Tile b) {
        return Math.max(Math.abs(a.x() - b.x()), Math.abs(a.y() - b.y()));
    }

    /** Tiles of the area that no roboport reaches, summed up so that any rectangle of them is counted at once. */
    private final class Gaps {

        private final int reach;
        private final int[][] sums = new int[area.height() + 1][area.width() + 1];

        Gaps(int reach, List<Tile> roboports) {
            this.reach = reach;
            boolean[][] isReached = new boolean[area.height()][area.width()];
            for (Tile roboport : roboports) {
                for (int y = top(roboport); y < bottom(roboport); y++) {
                    for (int x = left(roboport); x < right(roboport); x++) {
                        isReached[y][x] = true;
                    }
                }
            }
            for (int y = 0; y < area.height(); y++) {
                for (int x = 0; x < area.width(); x++) {
                    sums[y + 1][x + 1] = (isReached[y][x] ? 0 : 1) + sums[y][x + 1] + sums[y + 1][x] - sums[y][x];
                }
            }
        }

        long count() {
            return sums[area.height()][area.width()];
        }

        long within(Tile roboport) {
            int left = left(roboport);
            int right = Math.max(left, right(roboport));
            int top = top(roboport);
            int bottom = Math.max(top, bottom(roboport));
            return sums[bottom][right] - sums[top][right] - sums[bottom][left] + sums[top][left];
        }

        private int left(Tile roboport) {
            return Math.clamp(roboport.x() + size / 2 - reach - area.x(), 0, area.width());
        }

        private int right(Tile roboport) {
            return Math.clamp(roboport.x() + size / 2 + reach - area.x(), 0, area.width());
        }

        private int top(Tile roboport) {
            return Math.clamp(roboport.y() + size / 2 - reach - area.y(), 0, area.height());
        }

        private int bottom(Tile roboport) {
            return Math.clamp(roboport.y() + size / 2 + reach - area.y(), 0, area.height());
        }
    }
}
