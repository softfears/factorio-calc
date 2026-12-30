package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Wire;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

/** Joins the poles of all rows into one network. Large poles that already stand along the streets of a city are part of it. */
final class PowerGrid {

    /** Poles along streets. They have no power for machines, only long wires. */
    static final String RELAY = "big-electric-pole";
    /** The shortest one of all versions of the game. */
    static final double RELAY_REACH = 30;

    private record Span(int from, int to, double length) {
    }

    private final BuildingSite site;
    private final Pole pole;
    private final int firstRow;
    private final int lastRow;

    PowerGrid(BuildingSite site, Pole pole) {
        this(site, pole, Integer.MIN_VALUE, Integer.MAX_VALUE);
    }

    /** Leaves the rows outside free, because another part of the factory is going to stand there. */
    PowerGrid(BuildingSite site, Pole pole, int firstRow, int lastRow) {
        this.site = site;
        this.pole = pole;
        this.firstRow = firstRow;
        this.lastRow = lastRow;
    }

    private boolean isFree(Tile corner) {
        return pole.at(corner).tiles().stream().allMatch(t -> t.y() >= firstRow && t.y() <= lastRow && site.isFree(t));
    }

    private boolean isPole(PlacedEntity entity) {
        return entity.name().equals(pole.id()) || entity.name().equals(RELAY);
    }

    private double reach(PlacedEntity first, PlacedEntity second) {
        return isRelay(first) && isRelay(second) ? RELAY_REACH : pole.wireReach();
    }

    private boolean isRelay(PlacedEntity entity) {
        return entity.name().equals(RELAY) && !pole.id().equals(RELAY);
    }

    /** Adds poles in the column of the first poles, where every row leaves free tiles. */
    void connectRows(List<MachineRow> rows) {
        for (int i = 0; i + 1 < rows.size(); i++) {
            int from = poleRow(rows.get(i));
            int to = poleRow(rows.get(i + 1));
            while (to - from > pole.wireReach()) {
                int next = from + (int) pole.wireReach();
                while (!site.isFree(new Tile(MachineRow.HEAD_WIDTH, next))) {
                    next--;
                }
                if (next <= from) {
                    throw new IllegalStateException("No room for a pole below row " + from);
                }
                site.add(pole.at(new Tile(MachineRow.HEAD_WIDTH, next)));
                from = next;
            }
        }
    }

    /** Adds poles on free tiles until all of them are one network. @return whether it worked */
    boolean connect() {
        while (true) {
            List<PlacedEntity> poles = site.entities().stream().filter(this::isPole).toList();
            // Keeps its order, so that the same factory always gets the same poles.
            Set<PlacedEntity> joined = new LinkedHashSet<>(List.of(poles.getFirst()));
            Deque<PlacedEntity> open = new ArrayDeque<>(joined);
            while (!open.isEmpty()) {
                PlacedEntity from = open.poll();
                poles.stream().filter(p -> distance(from, p) <= reach(from, p) && joined.add(p)).forEach(open::add);
            }
            if (joined.size() == poles.size()) {
                return true;
            }
            PlacedEntity from = null;
            PlacedEntity to = null;
            for (PlacedEntity a : joined) {
                for (PlacedEntity b : poles) {
                    if (!joined.contains(b) && (from == null || distance(a, b) < distance(from, to))) {
                        from = a;
                        to = b;
                    }
                }
            }
            Tile best = stepTowards(from, to);
            if (best != null) {
                site.add(pole.at(best));
                continue;
            }
            List<Tile> way = wayAround(joined, poles.stream().filter(p -> !joined.contains(p)).toList());
            if (way.isEmpty()) {
                return false;
            }
            way.forEach(t -> site.add(pole.at(t)));
        }
    }

    /** Adds poles for buildings that came to a finished factory. @return whether all of them have power */
    boolean supply(List<PlacedEntity> consumers) {
        List<PlacedEntity> joined = new ArrayList<>(poles());
        Set<PlacedEntity> standing = new HashSet<>(joined);
        List<PlacedEntity> dark = consumers.stream().filter(c -> joined.stream().noneMatch(p -> p.name().equals(pole.id()) && pole.powers(new Tile(p.left(), p.top()), c))).toList();
        boolean isPowered = new FieldPoles(site, pole).cover(dark);
        for (PlacedEntity added : poles().stream().filter(p -> !standing.contains(p)).toList()) {
            isPowered = isPowered && join(added, joined);
            joined.add(added);
        }
        return isPowered;
    }

    private List<PlacedEntity> poles() {
        return site.entities().stream().filter(this::isPole).toList();
    }

    /**
     * Adds poles on free tiles until the given one, which already stands, reaches one of the network.
     *
     * @return whether it worked
     */
    private boolean join(PlacedEntity added, List<PlacedEntity> network) {
        PlacedEntity last = added;
        while (true) {
            PlacedEntity from = last;
            PlacedEntity nearest = network.stream().min(Comparator.comparingDouble(p -> distance(from, p))).orElse(null);
            if (nearest == null || distance(from, nearest) <= reach(from, nearest)) {
                return true;
            }
            Tile next = stepTowards(from, nearest);
            if (next == null) {
                List<Tile> way = wayAround(new LinkedHashSet<>(network), List.of(from));
                way.forEach(t -> site.add(pole.at(t)));
                return !way.isEmpty();
            }
            last = pole.at(next);
            site.add(last);
        }
    }

    private Tile stepTowards(PlacedEntity from, PlacedEntity to) {
        int reach = (int) pole.wireReach();
        Tile best = null;
        double shortest = distance(from, to);
        for (int x = from.left() - reach; x <= from.left() + reach; x++) {
            for (int y = from.top() - reach; y <= from.top() + reach; y++) {
                double left = Math.hypot(x - to.left(), y - to.top());
                if (isFree(new Tile(x, y)) && Math.hypot(x - from.left(), y - from.top()) <= pole.wireReach() && left < shortest) {
                    shortest = left;
                    best = new Tile(x, y);
                }
            }
        }
        return best;
    }

    /** The fewest poles from the network to any other one, for when the straight way is built up. Empty without one. */
    private List<Tile> wayAround(Set<PlacedEntity> network, List<PlacedEntity> others) {
        int reach = (int) pole.wireReach();
        Area area = Area.around(site.entities());
        Set<Tile> open = new LinkedHashSet<>();
        for (int y = area.y() - reach; y < area.y() + area.height() + reach; y++) {
            for (int x = area.x() - reach; x < area.x() + area.width() + reach; x++) {
                if (isFree(new Tile(x, y))) {
                    open.add(new Tile(x, y));
                }
            }
        }
        Map<Tile, Tile> cameFrom = new HashMap<>();
        Deque<PlacedEntity> next = new ArrayDeque<>(network);
        while (!next.isEmpty()) {
            PlacedEntity from = next.poll();
            Tile at = new Tile(from.left(), from.top());
            if (cameFrom.containsKey(at) && others.stream().anyMatch(p -> distance(from, p) <= reach(from, p))) {
                List<Tile> way = new ArrayList<>();
                for (Tile tile = at; cameFrom.containsKey(tile); tile = cameFrom.get(tile)) {
                    way.add(tile);
                }
                return way;
            }
            for (int y = at.y() - reach; y <= at.y() + reach; y++) {
                for (int x = at.x() - reach; x <= at.x() + reach; x++) {
                    Tile tile = new Tile(x, y);
                    if (Math.hypot(x - at.x(), y - at.y()) <= pole.wireReach() && open.remove(tile)) {
                        cameFrom.put(tile, at);
                        next.add(pole.at(tile));
                    }
                }
            }
        }
        return List.of();
    }

    private static double distance(PlacedEntity a, PlacedEntity b) {
        return Math.hypot(a.centreX() - b.centreX(), a.centreY() - b.centreY());
    }

    private static int poleRow(MachineRow row) {
        return row.top() + (row.task.height() - 1) / 2;
    }

    /** The shortest wires that join everything. */
    List<Wire> wires() {
        List<PlacedEntity> entities = site.entities();
        List<Integer> poles = IntStream.range(0, entities.size()).filter(i -> isPole(entities.get(i))).boxed().toList();
        List<Span> spans = new ArrayList<>();
        for (int i = 0; i < poles.size(); i++) {
            for (int j = i + 1; j < poles.size(); j++) {
                PlacedEntity first = entities.get(poles.get(i));
                PlacedEntity second = entities.get(poles.get(j));
                double length = Math.hypot(first.centreX() - second.centreX(), first.centreY() - second.centreY());
                if (length <= reach(first, second)) {
                    spans.add(new Span(i, j, length));
                }
            }
        }
        spans.sort(Comparator.comparingDouble(Span::length));
        int[] network = IntStream.range(0, poles.size()).toArray();
        List<Wire> wires = new ArrayList<>();
        for (Span span : spans) {
            if (root(network, span.from()) != root(network, span.to())) {
                network[root(network, span.from())] = root(network, span.to());
                wires.add(new Wire(poles.get(span.from()), poles.get(span.to())));
            }
        }
        return wires;
    }

    private static int root(int[] network, int index) {
        int root = index;
        while (network[root] != root) {
            root = network[root];
        }
        network[index] = root;
        return root;
    }
}
