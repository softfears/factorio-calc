package com.factorioplanner.construction;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Divides a plan among city blocks. A block makes one product together with the parts that only it needs, as in
 * {@link MiniFactories}. Machines that cannot do without each other share a block as well: those that supply each other in a
 * circle, and refineries with the machines that crack what they have too much of.
 */
final class CityWork {

    /** Machines of one block, or of one of several equal blocks. */
    record Part(List<RowTask> tasks, List<ItemNet> nets) {

        int stations() {
            return (int) nets.stream().filter(n -> n.isSupplied || n.isDelivered).count();
        }
    }

    private static final double BALANCED = 1.0001;

    private final MiniFactories factories;
    private final Map<String, String> homeOf = new LinkedHashMap<>();

    /** @param isCracking whether the machines only turn what is left of one fluid into another one */
    CityWork(Collection<RowTask> tasks, List<ItemNet> nets, List<String> packs, Predicate<RowTask> isCracking) {
        this.factories = new MiniFactories(tasks, nets, packs);
        factories.tasks.keySet().forEach(id -> homeOf.put(id, factories.home(id)));
        for (ItemNet net : factories.nets) {
            if (net.belt == null) {
                net.consumers.stream().filter(c -> isCracking.test(factories.tasks.get(c)))
                        .forEach(c -> net.producers.forEach(p -> merge(p, c)));
            }
        }
        while (joinCircle()) {
            // Blocks that supply each other in a circle become one.
        }
    }

    private void merge(String first, String second) {
        String kept = homeOf.get(first);
        String merged = homeOf.get(second);
        homeOf.replaceAll((id, home) -> home.equals(merged) ? kept : home);
    }

    private boolean joinCircle() {
        Map<String, Set<String>> users = new LinkedHashMap<>();
        for (ItemNet net : factories.nets) {
            for (String producer : net.producers) {
                net.consumers.stream().map(homeOf::get).filter(h -> !h.equals(homeOf.get(producer)))
                        .forEach(h -> users.computeIfAbsent(homeOf.get(producer), k -> new HashSet<>()).add(h));
            }
        }
        for (String home : users.keySet()) {
            for (String user : users.get(home)) {
                Set<String> reached = new HashSet<>(Set.of(user));
                while (reached.addAll(reached.stream().flatMap(h -> users.getOrDefault(h, Set.of()).stream()).toList())) {
                    // Follows the items until nothing new comes up.
                }
                if (reached.contains(home)) {
                    merge(home, user);
                    return true;
                }
            }
        }
        return false;
    }

    /** One for each kind of block. */
    List<Part> parts() {
        return homeOf.values().stream().distinct().map(home -> part(factories.tasks.values().stream().filter(t -> homeOf.get(t.nodeId()).equals(home)).toList())).toList();
    }

    private Part part(List<RowTask> members) {
        Set<String> ids = members.stream().map(RowTask::nodeId).collect(Collectors.toSet());
        List<ItemNet> nets = new ArrayList<>();
        for (ItemNet net : factories.nets) {
            ItemNet local = new ItemNet(net.item);
            local.belt = net.belt;
            net.producers.stream().filter(ids::contains).forEach(local.producers::add);
            net.consumers.stream().filter(ids::contains).forEach(local.consumers::add);
            if (local.producers.isEmpty() && local.consumers.isEmpty()) {
                continue;
            }
            double made = rate(members, local, true);
            double used = rate(members, local, false);
            boolean isAlone = local.producers.size() == net.producers.size() && local.consumers.size() == net.consumers.size() && !net.isSupplied && !net.isDelivered;
            if (!isAlone) {
                local.isSupplied = local.producers.isEmpty() || used > made * BALANCED;
                local.isDelivered = local.consumers.isEmpty() || made > used * BALANCED;
                local.supply = Math.max(0, used - made);
                local.delivery = Math.max(0, made - used);
            }
            nets.add(local);
        }
        return new Part(members, nets);
    }

    private static double rate(List<RowTask> tasks, ItemNet net, boolean isOutput) {
        return tasks.stream().filter(t -> (isOutput ? net.producers : net.consumers).contains(t.nodeId())).mapToDouble(t -> PlanReader.rate(t, net.item, isOutput)).sum();
    }
}
