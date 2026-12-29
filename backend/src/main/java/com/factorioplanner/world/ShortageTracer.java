package com.factorioplanner.world;

import com.factorioplanner.world.SurfaceState.FluidNames;
import com.factorioplanner.world.SurfaceState.Group;
import com.factorioplanner.world.WorldReview.FindingKind;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToDoubleFunction;

/**
 * Follows missing items back to where the trouble starts. Ten kinds of machines may wait because of one, and only that
 * one is worth fixing first.
 */
final class ShortageTracer {

    /** Less than this much lost machine time is a hiccup, not a problem. */
    private static final double NOTICEABLE = 0.2;
    /** Machines this busy have nothing left to give. */
    private static final double BUSY = 0.8;

    /** @param item the item that has to be supplied first */
    record Cause(FindingKind kind, String item) {
    }

    static final class Effects {

        double lost;
        boolean stopsScience;
        final Set<String> recipes = new LinkedHashSet<>();
    }

    private final SurfaceState state;
    private final FluidNames fluids;

    ShortageTracer(SurfaceState state, FluidNames fluids) {
        this.state = state;
        this.fluids = fluids;
    }

    /** Causes with everything that waits because of them. */
    Map<Cause, Effects> trace() {
        Map<Cause, Effects> found = new LinkedHashMap<>();
        for (Group group : state.groups) {
            if (group.recipe() == null || isPointless(group, new HashSet<>())) {
                continue;
            }
            for (String item : missing(group)) {
                List<String> path = new ArrayList<>(List.of(group.recipeId()));
                for (Cause cause : causes(item, path, new HashSet<>())) {
                    Effects effects = found.computeIfAbsent(cause, c -> new Effects());
                    effects.lost += state.lost(group, item);
                    effects.stopsScience |= group.isResearch();
                    effects.recipes.addAll(path.reversed());
                }
            }
        }
        return found;
    }

    /**
     * Cracking without anything to crack is no loss as long as nobody waits for its product. Another cracking that is
     * pointless itself does not count as waiting.
     */
    private boolean isPointless(Group group, Set<Group> visited) {
        if (!group.isConversion(fluids)) {
            return false;
        }
        return !visited.add(group) || group.recipe().products().stream().flatMap(p -> state.consumers(p.name()).stream()
                .filter(g -> state.lost(g, p.name()) > 0)).allMatch(g -> isPointless(g, visited));
    }

    /** Items for which the group loses a noticeable part of its time, the worst first. */
    private List<String> missing(Group group) {
        return group.recipe().ingredients().stream().map(WorldCensus.Amount::name).distinct()
                .filter(i -> state.lost(group, i) >= NOTICEABLE)
                .sorted(Comparator.comparingDouble((String i) -> state.lost(group, i)).reversed()).toList();
    }

    /** @param path recipes passed on the way, extended by those that wait between the cause and the first one */
    private Set<Cause> causes(String item, List<String> path, Set<String> visited) {
        if (!visited.add(item)) {
            return Set.of();
        }
        List<Group> makers = state.producers(item).stream().filter(g -> g.sum(w -> w.makes(item)) > 0).toList();
        if (makers.isEmpty()) {
            return Set.of(new Cause(FindingKind.NOT_PRODUCED, item));
        }
        double all = state.capacity(item);
        double working = lostCapacity(makers, item, MachineTime::working) / all;
        double blocked = lostCapacity(makers, item, MachineTime::blocked) / all;
        double starved = lostCapacity(makers, item, MachineTime::starved) / all;
        double unpowered = lostCapacity(makers, item, t -> t.noPower() + t.noFuel()) / all;
        if (working < BUSY) {
            if (unpowered > Math.max(blocked, starved)) {
                boolean fuel = lostCapacity(makers, item, MachineTime::noFuel) / all > unpowered / 2;
                return Set.of(new Cause(fuel ? FindingKind.NO_FUEL : FindingKind.NO_POWER, item));
            }
            if (starved > blocked) {
                Set<Cause> deeper = new LinkedHashSet<>();
                for (Group maker : makers) {
                    List<String> lacking = missing(maker);
                    if (!lacking.isEmpty()) {
                        path.add(maker.recipeId());
                    }
                    lacking.forEach(i -> deeper.addAll(causes(i, path, visited)));
                }
                return deeper.isEmpty() ? Set.of(new Cause(FindingKind.LOOP_EMPTY, item)) : deeper;
            }
            if (blocked > 1 - BUSY) {
                boolean hasOther = makers.stream().filter(g -> g.share(MachineTime::blocked) > 1 - BUSY)
                        .allMatch(g -> g.recipe().products().stream().anyMatch(p -> !p.name().equals(item)));
                return Set.of(new Cause(hasOther ? FindingKind.BY_PRODUCT_BLOCKED : FindingKind.NOT_DELIVERED, item));
            }
        }
        return Set.of(new Cause(FindingKind.TOO_FEW_MACHINES, item));
    }

    private static double lostCapacity(List<Group> makers, String item, ToDoubleFunction<MachineTime> part) {
        return makers.stream().mapToDouble(g -> g.sum(w -> w.makes(item) * part.applyAsDouble(w.time()))).sum();
    }
}
