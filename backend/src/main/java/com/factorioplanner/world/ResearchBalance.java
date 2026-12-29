package com.factorioplanner.world;

import com.factorioplanner.world.SurfaceState.Group;
import com.factorioplanner.world.WorldCensus.Amount;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Laboratories compared with the machines that make packs for them. Fast laboratories wait for packs even when every
 * machine of the factory does its work, so waiting alone does not mean that something is missing.
 *
 * @param laboratories {@code null} when nothing is researched with packs made here
 * @param supplied     part of what the laboratories could use that all machines making the pack can give, by pack
 */
record ResearchBalance(Group laboratories, Map<String, Double> supplied) {

    /** Laboratories a little too fast are a sensible reserve. */
    private static final double RESERVE = 0.9;
    /** Packs made in such similar amounts belong to one plan; a pack further behind the others is a shortage. */
    private static final double SIMILAR = 0.75;

    static ResearchBalance of(SurfaceState state) {
        Group laboratories = state.groups.stream().filter(g -> g.recipe() != null && g.isResearch()).findFirst().orElse(null);
        Map<String, Double> supplied = new LinkedHashMap<>();
        if (laboratories != null) {
            for (Amount pack : laboratories.recipe().ingredients()) {
                double use = laboratories.sum(w -> w.takes(pack.name()));
                double capacity = state.capacity(pack.name());
                // Packs brought from elsewhere say nothing about this factory.
                if (use > 0 && capacity > 0) {
                    supplied.put(pack.name(), capacity / use);
                }
            }
        }
        return new ResearchBalance(laboratories, supplied);
    }

    /** The laboratories could do more than the factory was built for, with every pack. */
    boolean isTooFast() {
        return !supplied.isEmpty() && most() < RESERVE && least() >= SIMILAR * most();
    }

    /** Part of the laboratories that uses up everything the factory can make. */
    double enough() {
        return Math.min(1, least());
    }

    /** Units per minute after which the pack is no longer behind all the others. */
    double lag(String pack) {
        double full = laboratories.sum(w -> w.takes(pack));
        return (Math.min(1, most()) - supplied.get(pack)) * full;
    }

    private double least() {
        return supplied.values().stream().mapToDouble(Double::doubleValue).min().orElse(1);
    }

    private double most() {
        return supplied.values().stream().mapToDouble(Double::doubleValue).max().orElse(1);
    }
}
