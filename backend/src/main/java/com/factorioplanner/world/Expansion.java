package com.factorioplanner.world;

import com.factorioplanner.world.SurfaceState.Group;
import com.factorioplanner.world.WorldReview.Step;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Works out which machines to add for more of an item. Uses the same machines the factory already has, and what they
 * could make if somebody took it. Follows the ingredients until the present machines are enough.
 */
final class Expansion {

    private record Added(Group group, double machines, double perMinute) {
    }

    private final SurfaceState state;
    private final Map<String, Added> added = new LinkedHashMap<>();
    private final Map<String, Double> taken = new LinkedHashMap<>();
    private final Set<String> spare = new LinkedHashSet<>();

    Expansion(SurfaceState state) {
        this.state = state;
    }

    Expansion more(String item, double perMinute) {
        supply(item, perMinute, false, new HashSet<>());
        return this;
    }

    private void supply(String item, double perMinute, boolean useSpare, Set<String> path) {
        double missing = perMinute;
        if (useSpare) {
            double free = Math.max(0, spareOf(item) - taken.getOrDefault(item, 0.0));
            double fromSpare = Math.min(free, perMinute);
            taken.merge(item, fromSpare, Double::sum);
            missing -= fromSpare;
            if (missing <= 0.02 * perMinute) {
                spare.add(item);
                return;
            }
        }
        Group group = state.producers(item).stream().max(Comparator.comparingDouble(g -> g.sum(w -> w.makes(item)))).orElse(null);
        double each = group == null ? 0 : group.sum(w -> w.makes(item)) / group.workers().size();
        if (each <= 0 || !path.add(item)) {
            return;
        }
        double machines = missing / each;
        double rate = missing;
        added.merge(group.recipeId(), new Added(group, machines, rate), (a, b) -> new Added(group, a.machines() + b.machines(), a.perMinute() + b.perMinute()));
        group.recipe().ingredients().stream().map(WorldCensus.Amount::name).distinct()
                .forEach(i -> supply(i, machines * group.sum(w -> w.takes(i)) / group.workers().size(), true, path));
        path.remove(item);
    }

    /** What stands in full machines: they would work if somebody took their product. */
    private double spareOf(String item) {
        return state.producers(item).stream().mapToDouble(g -> g.sum(w -> w.makes(item) * w.time().blocked())).sum();
    }

    /** The item itself first, then what it needs. */
    List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        added.forEach((recipe, a) -> steps.add(new Step(recipe, a.group().typical().seen().name(), (int) Math.ceil(a.machines() - 1e-6), a.perMinute())));
        return steps;
    }

    List<String> spare() {
        return List.copyOf(spare);
    }
}
