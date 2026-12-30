package com.factorioplanner.construction;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Divides a plan into compact factories that stand beside a main bus. Each of them makes what only it needs, so the bus
 * carries nothing but materials that several of them share. Parts made of a single material, such as gears, are made
 * in every factory that needs them.
 */
final class MiniFactories {

    /** Packs that need the same parts share a factory up to this many machines. */
    private static final int MOST_SHARED = 48;
    /** Another kind of machine joins the only factory that needs its product up to this many machines. */
    private static final int MOST_MACHINES = 80;

    private final int mostMachines;
    private final Map<String, RowTask> whole = new LinkedHashMap<>();
    private final List<ItemNet> wholeNets;
    /** Factories by the machines that work in them. */
    private final Map<String, Set<String>> homes = new LinkedHashMap<>();
    private final Map<String, Integer> sizes = new HashMap<>();

    final Map<String, RowTask> tasks = new LinkedHashMap<>();
    final List<ItemNet> nets = new ArrayList<>();
    private final Map<String, String> homeOf = new HashMap<>();

    /** @param packs in the order in which those that need the same parts look for a common factory */
    MiniFactories(Collection<RowTask> tasks, List<ItemNet> nets, List<String> packs) {
        this(tasks, nets, packs, MOST_MACHINES);
    }

    /** Every kind of machine on its own, and only parts made of a single material stand where they are needed. */
    static MiniFactories separate(Collection<RowTask> tasks, List<ItemNet> nets) {
        return new MiniFactories(tasks, nets, List.of(), 0);
    }

    /** @param mostMachines in a factory that takes in another kind of machine that works for nobody else */
    private MiniFactories(Collection<RowTask> tasks, List<ItemNet> nets, List<String> packs, int mostMachines) {
        this.mostMachines = mostMachines;
        tasks.forEach(t -> whole.put(t.nodeId(), t));
        this.wholeNets = nets;
        whole.keySet().forEach(id -> findHomes(id, new LinkedHashSet<>()));
        joinPacks(packs);
        divide();
    }

    /** Whether the item never leaves a factory. */
    boolean isLocal(ItemNet net) {
        return !net.isSupplied && !net.isDelivered
                && Stream.concat(net.producers.stream(), net.consumers.stream()).map(homeOf::get).distinct().count() == 1;
    }

    /** The factory in which these machines of {@link #tasks} work. */
    String home(String id) {
        return homeOf.get(id);
    }

    // --- who works where -------------------------------------------------------------------------

    private Set<String> findHomes(String id, Set<String> asked) {
        Set<String> known = homes.get(id);
        if (known != null) {
            return known;
        }
        Set<String> own = Set.of(id);
        // Machines that need each other in a circle are left to the planner of the bus.
        if (!asked.add(id)) {
            return own;
        }
        RowTask task = whole.get(id);
        List<ItemNet> products = wholeNets.stream().filter(n -> n.producers.contains(id)).toList();
        Set<String> users = new LinkedHashSet<>();
        products.forEach(n -> n.consumers.forEach(c -> users.addAll(findHomes(c, asked))));
        asked.remove(id);
        Set<String> found = own;
        if (!users.isEmpty() && !isFurnace(task) && products.stream().noneMatch(n -> n.isDelivered || n.isSupplied)) {
            boolean hasRoom = users.size() == 1 && size(users.iterator().next()) + task.machines() <= mostMachines;
            if (hasRoom || products.stream().allMatch(this::isMadeAnywhere)) {
                found = users;
            }
        }
        homes.put(id, found);
        found.forEach(home -> sizes.merge(home, task.machines(), Integer::sum));
        return found;
    }

    private int size(String home) {
        return sizes.getOrDefault(home, 0);
    }

    private static boolean isFurnace(RowTask task) {
        return task.machine().categories().contains("smelting");
    }

    /** One material goes in and one product comes out, so nothing is gained by making it in one place for everybody. */
    private boolean isMadeAnywhere(ItemNet net) {
        return net.producers.stream().map(whole::get).allMatch(t -> !isFurnace(t) && t.fluids().isEmpty() && t.inputs().size() == 1 && t.outputs().size() == 1);
    }

    private void joinPacks(List<String> packs) {
        List<String> factories = packs.stream().flatMap(p -> whole.values().stream().filter(t -> t.outputs().containsKey(p)).map(RowTask::nodeId))
                .filter(id -> homes.get(id).equals(Set.of(id))).distinct().collect(Collectors.toCollection(ArrayList::new));
        for (int i = 0; i < factories.size(); i++) {
            String kept = factories.get(i);
            for (String other : List.copyOf(factories.subList(i + 1, factories.size()))) {
                if (haveCommonParts(kept, other) && machinesIn(Set.of(kept, other)) <= MOST_SHARED) {
                    homes.replaceAll((id, places) -> places.stream().map(h -> h.equals(other) ? kept : h).collect(Collectors.toCollection(LinkedHashSet::new)));
                    factories.remove(other);
                }
            }
        }
    }

    private boolean haveCommonParts(String first, String second) {
        return homes.values().stream().anyMatch(places -> places.contains(first) && places.contains(second));
    }

    private double machinesIn(Set<String> factories) {
        return homes.entrySet().stream().mapToDouble(e -> factories.stream().filter(e.getValue()::contains).mapToDouble(h -> share(e.getKey(), h)).sum()
                * whole.get(e.getKey()).machines()).sum();
    }

    // --- parts of the plan -----------------------------------------------------------------------

    /** How much of the work of these machines is for one factory. */
    private double share(String id, String home) {
        if (homes.get(id).size() == 1) {
            return homes.get(id).contains(home) ? 1 : 0;
        }
        ItemNet net = wholeNets.stream().filter(n -> n.producers.contains(id)).findFirst().orElseThrow();
        double all = net.consumers.stream().mapToDouble(c -> PlanReader.rate(whole.get(c), net.item, false)).sum();
        return net.consumers.stream().mapToDouble(c -> PlanReader.rate(whole.get(c), net.item, false) * share(c, home)).sum() / all;
    }

    private void divide() {
        whole.forEach((id, task) -> {
            for (String home : homes.get(id)) {
                double machines = task.machines() * share(id, home);
                int placed = Math.max(1, (int) Math.ceil(machines - 1e-6));
                String name = name(id, home);
                tasks.put(name, homes.get(id).size() == 1 ? task : task.part(name, placed, task.utilization() * machines / placed));
                homeOf.put(name, home);
            }
        });
        for (ItemNet net : wholeNets) {
            Set<String> places = net.producers.stream().flatMap(p -> homes.get(p).stream()).collect(Collectors.toCollection(LinkedHashSet::new));
            boolean isDivided = net.producers.stream().anyMatch(p -> homes.get(p).size() > 1);
            for (Set<String> factories : isDivided ? places.stream().map(Set::of).toList() : List.of(homes.values().stream().flatMap(Set::stream).collect(Collectors.toSet()))) {
                ItemNet part = net.copy();
                keep(part.producers, factories);
                keep(part.consumers, factories);
                nets.add(part);
            }
        }
    }

    private void keep(Set<String> ends, Set<String> factories) {
        List<String> before = List.copyOf(ends);
        ends.clear();
        before.forEach(id -> homes.get(id).stream().filter(factories::contains).forEach(home -> ends.add(name(id, home))));
    }

    private String name(String id, String home) {
        return homes.get(id).size() == 1 ? id : id + "@" + home;
    }
}
