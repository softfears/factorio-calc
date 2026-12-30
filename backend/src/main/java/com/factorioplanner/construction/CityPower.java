package com.factorioplanner.construction;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

/** One electric network for a whole city of blocks: large poles along the streets, and smaller ones from them into the blocks. */
final class CityPower {

    private static final double SMALL_TOLERANCE = 1e-6;

    private record Span(int from, int to, double length) {
    }

    private final Pole pole;

    CityPower(Pole pole) {
        this.pole = pole;
    }

    private double reach(PlacedEntity a, PlacedEntity b) {
        return Math.min(reach(a), reach(b));
    }

    private double reach(PlacedEntity entity) {
        return entity.name().equals(PowerGrid.RELAY) ? PowerGrid.RELAY_REACH : pole.wireReach();
    }

    private boolean isPole(PlacedEntity entity) {
        return entity.name().equals(pole.id()) || entity.name().equals(PowerGrid.RELAY);
    }

    /** Pairs of poles that a wire can join, from the shortest. */
    private List<Span> spans(List<PlacedEntity> poles) {
        List<Span> spans = new ArrayList<>();
        int cell = (int) Math.ceil(PowerGrid.RELAY_REACH);
        int near = (int) Math.ceil(pole.wireReach());
        Map<Tile, List<Integer>> all = new HashMap<>();
        Map<Tile, List<Integer>> largeOnes = new HashMap<>();
        for (int i = 0; i < poles.size(); i++) {
            PlacedEntity one = poles.get(i);
            boolean isLarge = one.name().equals(PowerGrid.RELAY);
            join(spans, poles, i, all, near);
            if (isLarge) {
                join(spans, poles, i, largeOnes, cell);
                largeOnes.computeIfAbsent(bucket(one, cell), k -> new ArrayList<>()).add(i);
            }
            all.computeIfAbsent(bucket(one, near), k -> new ArrayList<>()).add(i);
        }
        spans.sort(Comparator.comparingDouble(Span::length));
        return spans;
    }

    private void join(List<Span> spans, List<PlacedEntity> poles, int number, Map<Tile, List<Integer>> buckets, int cell) {
        PlacedEntity one = poles.get(number);
        Tile at = bucket(one, cell);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int other : buckets.getOrDefault(new Tile(at.x() + dx, at.y() + dy), List.of())) {
                    double length = distance(one, poles.get(other));
                    if (length <= reach(one, poles.get(other)) + SMALL_TOLERANCE) {
                        spans.add(new Span(other, number, length));
                    }
                }
            }
        }
    }

    private static Tile bucket(PlacedEntity entity, int cell) {
        return new Tile(Math.floorDiv((int) entity.centreX(), cell), Math.floorDiv((int) entity.centreY(), cell));
    }

    private static double distance(PlacedEntity a, PlacedEntity b) {
        return Math.hypot(a.centreX() - b.centreX(), a.centreY() - b.centreY());
    }

    private static boolean unite(int[] network, int a, int b) {
        int first = root(network, a);
        int second = root(network, b);
        network[first] = second;
        return first != second;
    }

    private static int root(int[] network, int index) {
        int root = index;
        while (network[root] != root) {
            network[root] = network[network[root]];
            root = network[root];
        }
        return root;
    }

    /** Adds poles on free tiles until all are one network. @return whether it worked */
    boolean connect(BuildingSite site) {
        while (true) {
            List<PlacedEntity> poles = site.entities().stream().filter(this::isPole).toList();
            int[] network = IntStream.range(0, poles.size()).toArray();
            spans(poles).forEach(s -> unite(network, s.from(), s.to()));
            Map<Integer, List<PlacedEntity>> parts = new LinkedHashMap<>();
            for (int i = 0; i < poles.size(); i++) {
                parts.computeIfAbsent(root(network, i), k -> new ArrayList<>()).add(poles.get(i));
            }
            if (parts.size() <= 1) {
                return true;
            }
            // Every small network grows until it meets another one. Two of them may do that at once, so afterwards all are counted again.
            List<PlacedEntity> main = parts.values().stream().max(Comparator.comparingInt(List::size)).orElseThrow();
            Set<PlacedEntity> done = new HashSet<>();
            for (List<PlacedEntity> part : parts.values()) {
                if (part == main || part.stream().anyMatch(done::contains)) {
                    continue;
                }
                Set<PlacedEntity> own = new HashSet<>(part);
                List<PlacedEntity> others = poles.stream().filter(p -> !own.contains(p)).toList();
                List<Tile> way = way(site, part, others);
                if (way == null) {
                    return false;
                }
                way.forEach(t -> site.add(pole.at(t)));
                done.addAll(part);
            }
        }
    }

    /** The fewest poles that lead from one network to another. {@code null} without a way. */
    private List<Tile> way(BuildingSite site, List<PlacedEntity> from, List<PlacedEntity> to) {
        int reach = (int) pole.wireReach();
        Map<Tile, List<PlacedEntity>> near = new HashMap<>();
        to.forEach(p -> near.computeIfAbsent(bucket(p, reach + 1), k -> new ArrayList<>()).add(p));
        Map<Tile, Tile> cameFrom = new HashMap<>();
        Deque<PlacedEntity> open = new ArrayDeque<>(from);
        Set<Tile> seen = new HashSet<>();
        while (!open.isEmpty()) {
            PlacedEntity at = open.poll();
            Tile tile = new Tile(at.left(), at.top());
            Tile bucket = bucket(at, reach + 1);
            if (cameFrom.containsKey(tile)) {
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dy = -1; dy <= 1; dy++) {
                        if (near.getOrDefault(new Tile(bucket.x() + dx, bucket.y() + dy), List.of()).stream().anyMatch(p -> distance(p, at) <= pole.wireReach())) {
                            List<Tile> way = new ArrayList<>();
                            for (Tile step = tile; step != null; step = cameFrom.get(step)) {
                                way.add(step);
                            }
                            return way;
                        }
                    }
                }
            }
            for (int y = tile.y() - reach; y <= tile.y() + reach; y++) {
                for (int x = tile.x() - reach; x <= tile.x() + reach; x++) {
                    Tile next = new Tile(x, y);
                    PlacedEntity added = pole.at(next);
                    if (distance(at, added) <= pole.wireReach() && seen.add(next) && site.isFree(next)) {
                        cameFrom.put(next, from.contains(at) ? null : tile);
                        open.add(added);
                    }
                }
            }
        }
        return null;
    }
}
