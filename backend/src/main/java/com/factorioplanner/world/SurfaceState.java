package com.factorioplanner.world;

import com.factorioplanner.world.WorldCensus.Amount;
import com.factorioplanner.world.WorldCensus.SeenMachine;
import com.factorioplanner.world.WorldCensus.SeenRecipe;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToDoubleFunction;

/** Machines of one surface grouped by what they make, with rates worked out from the recipes and speeds in the game. */
final class SurfaceState {

    /** One machine with what follows from its recipe. */
    record Worker(SeenMachine seen, MachineTime time, SeenRecipe recipe) {

        /** Crafts per minute at full speed; zero without a recipe. */
        double crafts() {
            if (recipe == null || recipe.seconds() <= 0) {
                return 0;
            }
            double yield = seen.infinite() ? seen.yield() / 100 : 1;
            return seen.speed() * yield / recipe.seconds() * 60;
        }

        double makes(String item) {
            return recipe == null ? 0 : amount(recipe.products(), item) * crafts() * (1 + seen.productivity() + recipe.productivity());
        }

        double takes(String item) {
            return recipe == null ? 0 : amount(recipe.ingredients(), item) * crafts();
        }

        /** Share of the time in which this item was missing. */
        double misses(String item) {
            int samples = seen.status().values().stream().mapToInt(Integer::intValue).sum();
            return samples == 0 ? 0 : Math.min(1, seen.missing().getOrDefault(item, 0) / (double) samples);
        }

        private static double amount(List<Amount> amounts, String item) {
            return amounts.stream().filter(a -> a.name().equals(item)).mapToDouble(Amount::amount).sum();
        }
    }

    record Group(String recipeId, SeenRecipe recipe, List<Worker> workers) {

        double sum(ToDoubleFunction<Worker> value) {
            return workers.stream().mapToDouble(value).sum();
        }

        /** Mean over all machines of the group. */
        double share(ToDoubleFunction<MachineTime> part) {
            return sum(w -> part.applyAsDouble(w.time())) / workers.size();
        }

        /** The kind of machine there is most of. */
        Worker typical() {
            Map<String, List<Worker>> byName = new LinkedHashMap<>();
            workers.forEach(w -> byName.computeIfAbsent(w.seen().name(), n -> new ArrayList<>()).add(w));
            return byName.values().stream().max(Comparator.comparingInt(List::size)).orElseThrow().getFirst();
        }

        boolean isResearch() {
            return workers.getFirst().seen().type().equals("lab");
        }

        /** Work whose only purpose is to turn one liquid into another, such as cracking. */
        boolean isConversion(FluidNames fluids) {
            return recipe != null && !recipe.products().isEmpty() && recipe.products().stream().allMatch(p -> fluids.isFluid(p.name()))
                    && !recipe.ingredients().isEmpty() && recipe.ingredients().stream().allMatch(i -> fluids.isFluid(i.name()));
        }
    }

    interface FluidNames {

        boolean isFluid(String name);
    }

    final int index;
    final WorldCensus.Surface surface;
    final List<Worker> workers;
    final List<Group> groups;
    private final Map<String, List<Group>> producers = new HashMap<>();
    private final Map<String, List<Group>> consumers = new HashMap<>();
    private final double minutes;

    SurfaceState(WorldCensus census, int index) {
        this.index = index;
        this.surface = census.surfaces().get(index);
        this.minutes = census.seconds() / 60;
        this.workers = census.machines().stream().filter(m -> m.surface() == index)
                .map(m -> new Worker(m, MachineTime.of(m), m.recipe() == null ? null : census.recipes().get(m.recipe()))).toList();
        Map<String, List<Worker>> byRecipe = new LinkedHashMap<>();
        workers.forEach(w -> byRecipe.computeIfAbsent(w.seen().recipe(), r -> new ArrayList<>()).add(w));
        this.groups = byRecipe.entrySet().stream().map(e -> new Group(e.getKey(), e.getValue().getFirst().recipe(), e.getValue())).toList();
        for (Group group : groups) {
            if (group.recipe() != null) {
                group.recipe().products().stream().map(Amount::name).distinct().forEach(i -> producers.computeIfAbsent(i, x -> new ArrayList<>()).add(group));
                group.recipe().ingredients().stream().map(Amount::name).distinct().forEach(i -> consumers.computeIfAbsent(i, x -> new ArrayList<>()).add(group));
            }
        }
    }

    List<Group> producers(String item) {
        return producers.getOrDefault(item, List.of());
    }

    List<Group> consumers(String item) {
        return consumers.getOrDefault(item, List.of());
    }

    double capacity(String item) {
        return producers(item).stream().mapToDouble(g -> g.sum(w -> w.makes(item))).sum();
    }

    double demand(String item) {
        return consumers(item).stream().mapToDouble(g -> g.sum(w -> w.takes(item))).sum();
    }

    double made(String item) {
        return minutes <= 0 ? 0 : surface.made().getOrDefault(item, 0.0) / minutes;
    }

    double used(String item) {
        return minutes <= 0 ? 0 : surface.used().getOrDefault(item, 0.0) / minutes;
    }

    /** Machine time lost for lack of this item, in machines. */
    double lost(Group group, String item) {
        return group.sum(w -> w.time().losesToShortage() ? w.misses(item) : 0);
    }

    /** Units per minute that waiting machines would take at once. */
    double shortage(String item) {
        return consumers(item).stream().mapToDouble(g -> shortage(g, item)).sum();
    }

    private static double shortage(Group group, String item) {
        return group.sum(w -> w.time().losesToShortage() ? w.misses(item) * w.takes(item) : 0);
    }

    /**
     * Units per minute worth adding: a waiting machine counts only as far as somebody waits for its own product. Without
     * that limit a few fast machines of a cheap product would ask for a whole new smelter.
     */
    double need(String item) {
        return need(item, new HashSet<>());
    }

    private double need(String item, Set<String> visited) {
        if (!visited.add(item)) {
            return shortage(item);
        }
        double sum = 0;
        for (Group group : consumers(item)) {
            double wanted = shortage(group, item);
            boolean isIntermediate = !group.recipe().products().isEmpty() && group.recipe().products().stream().noneMatch(p -> consumers(p.name()).isEmpty());
            if (wanted > 0 && isIntermediate) {
                double shareOfProducts = group.recipe().products().stream().mapToDouble(p -> {
                    double full = group.sum(w -> w.makes(p.name()));
                    return full <= 0 ? 0 : need(p.name(), visited) / full;
                }).max().orElse(1);
                wanted = Math.min(wanted, shareOfProducts * group.sum(w -> w.takes(item)));
            }
            sum += wanted;
        }
        visited.remove(item);
        return sum;
    }
}
