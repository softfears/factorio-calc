package com.factorioplanner.construction;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Plans connected arm/chest pairs before committing any of them to the building site. */
final class SurplusStorage {
    private final Tile origin;
    private final int reach;
    private final Predicate<Tile> free;
    private final Map<Tile, Boolean> usable = new HashMap<>();
    private final Set<Tile> occupied = new HashSet<>();
    private final List<Direction> trail = new ArrayList<>();
    private List<Direction> best = List.of();
    private int budget = 512;

    private SurplusStorage(Tile origin, int reach, Predicate<Tile> free) {
        this.origin = origin;
        this.reach = reach;
        this.free = free;
        occupied.add(origin);
    }

    /** The origin is already built and counts towards wanted. */
    static List<Direction> steps(Tile origin, int wanted, int reach, Predicate<Tile> free) {
        var search = new SurplusStorage(origin, reach, free);
        search.visit(origin, wanted - 1);
        return search.best;
    }

    private int distance(Tile tile) {
        return Math.abs(tile.x() - origin.x()) + Math.abs(tile.y() - origin.y());
    }

    private boolean available(Tile tile) {
        return !occupied.contains(tile) && usable.computeIfAbsent(tile, free::test);
    }

    private boolean visit(Tile current, int remaining) {
        if (trail.size() > best.size()) best = List.copyOf(trail);
        if (remaining <= 0) return true;
        // Preserve the original nearest-first order. Only backtrack at a dead end.
        Direction[] directions = Direction.values();
        Arrays.sort(directions, Comparator.comparingInt(d -> distance(current.next(d).next(d))));
        for (Direction direction : directions) {
            if (budget == 0) return false;
            Tile arm = current.next(direction);
            Tile chest = arm.next(direction);
            if (distance(chest) > reach || !available(arm) || !available(chest)) continue;
            budget--;
            occupied.add(arm);
            occupied.add(chest);
            trail.add(direction);
            if (visit(chest, remaining - 1)) return true;
            trail.removeLast();
            occupied.remove(chest);
            occupied.remove(arm);
        }
        return false;
    }
}
