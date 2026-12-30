package com.factorioplanner.construction;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Divides a plan among city blocks. A block makes one product. Parts made of a single material, such as gears, are made in
 * every block that needs them. Machines that cannot do without each other share a block as well: those that supply each other
 * in a circle, and refineries with the machines that crack what they have too much of. Where there is room left, a block also
 * takes in the machines that work for it alone, which saves trains.
 */
final class CityWork {

    /** Machines of one block, or of one of several equal blocks. */
    record Part(List<RowTask> tasks, List<ItemNet> nets) {

        int brought() {
            return (int) nets.stream().filter(n -> n.isSupplied).count();
        }

        int taken() {
            return (int) nets.stream().filter(n -> n.isDelivered).count();
        }

        /** How much faster than planned all machines can work together, at most {@code most} times. */
        double pace(double most) {
            return Math.clamp(1 / tasks.stream().mapToDouble(RowTask::utilization).max().orElse(1), 1, most);
        }

        Part faster(double pace) {
            return new Part(tasks.stream().map(t -> t.part(t.nodeId(), t.machines(), t.utilization() * pace)).toList(), nets.stream().map(n -> n.faster(pace)).toList());
        }

        /** Tiles below the machines alone. */
        double area() {
            return tasks.stream().mapToDouble(t -> (double) t.machines() * t.width() * t.height()).sum();
        }
    }

    private static final double BALANCED = 1.0001;

    private final MiniFactories factories;
    private final Map<String, String> homeOf = new LinkedHashMap<>();

    /**
     * @param isCracking whether the machines only turn what is left of one fluid into another one
     * @param hasRoom    whether one block is enough for a part
     */
    CityWork(Collection<RowTask> tasks, List<ItemNet> nets, Predicate<RowTask> isCracking, Predicate<Part> hasRoom) {
        this.factories = MiniFactories.separate(tasks, nets);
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
        Map<Set<String>, Boolean> known = new HashMap<>();
        Predicate<Part> remembered = part -> known.computeIfAbsent(part.tasks().stream().map(RowTask::nodeId).collect(Collectors.toSet()), ids -> hasRoom.test(part));
        while (takeIn(remembered)) {
            // One supplier after the other moves in with its only user.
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

    private boolean takeIn(Predicate<Part> hasRoom) {
        for (ItemNet net : factories.nets) {
            Set<String> makers = net.producers.stream().map(homeOf::get).collect(Collectors.toSet());
            Set<String> users = net.consumers.stream().map(homeOf::get).collect(Collectors.toSet());
            if (net.isSupplied || net.isDelivered || makers.size() != 1 || users.size() != 1 || makers.equals(users)) {
                continue;
            }
            String maker = makers.iterator().next();
            String user = users.iterator().next();
            if (hasRoom.test(part(factories.tasks.values().stream().filter(t -> homeOf.get(t.nodeId()).equals(maker) || homeOf.get(t.nodeId()).equals(user)).toList()))) {
                merge(user, maker);
                return true;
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
