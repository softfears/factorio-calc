package com.factorioplanner.construction;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Decides what travels on the main bus and divides the machines into areas beside it. Machines that hand an item only
 * to each other share an area. The areas stand in the order in which materials move.
 */
final class BusModulePlanner {

    /** Larger areas of one recipe are hard to serve from one side. */
    private static final int MOST_MACHINES = 48;
    private static final double BALANCED = 1.0001;

    private final Map<String, RowTask> tasks = new LinkedHashMap<>();
    final List<ItemNet> nets = new ArrayList<>();
    private final Set<ItemNet> shared = new LinkedHashSet<>();

    BusModulePlanner(Collection<RowTask> tasks, List<ItemNet> nets) {
        this(tasks, nets, null);
    }

    /** For a bus that only carries what several factories need. */
    BusModulePlanner(MiniFactories factories) {
        this(factories.tasks.values(), factories.nets, factories);
    }

    private BusModulePlanner(Collection<RowTask> tasks, List<ItemNet> nets, MiniFactories factories) {
        tasks.forEach(t -> this.tasks.put(t.nodeId(), t));
        for (ItemNet net : nets) {
            ItemNet copy = copy(net);
            copy.supply = net.supply;
            copy.delivery = net.delivery;
            this.nets.add(copy);
            if (factories == null ? belongsOnBus(net) : !factories.isLocal(net)) {
                shared.add(copy);
            }
        }
        divideLargeAreas();
    }

    private void divideLargeAreas() {
        for (RowTask task : List.copyOf(tasks.values())) {
            if (nets.stream().filter(n -> !shared.contains(n)).noneMatch(n -> touches(n, task.nodeId()))) {
                divide(task, partsFor(task));
            }
        }
        divideLargeGroups();
    }

    /** Machines that hand items to each other are divided together when one belt of something is not enough for them. */
    private void divideLargeGroups() {
        Map<String, String> area = new HashMap<>();
        tasks.keySet().forEach(id -> area.put(id, id));
        List<ItemNet> own = nets.stream().filter(n -> !shared.contains(n)).toList();
        own.forEach(n -> mergeEnds(area, n));
        for (String name : List.copyOf(new LinkedHashSet<>(area.values()))) {
            List<RowTask> members = tasks.values().stream().filter(t -> name.equals(area.get(t.nodeId()))).toList();
            List<ItemNet> between = own.stream().filter(n -> members.stream().anyMatch(t -> touches(n, t.nodeId()))).toList();
            if (members.size() > 1 && between.stream().noneMatch(this::isCyclic)) {
                divideTogether(members, between, beltsFor(members));
            }
        }
    }

    /**
     * Belts of the item that these machines need most of. They often put their product on one side of a belt only,
     * which carries half as much.
     */
    private int beltsFor(List<RowTask> members) {
        double most = 1;
        for (ItemNet net : shared) {
            if (net.belt != null) {
                for (boolean isOutput : new boolean[]{false, true}) {
                    double rate = members.stream().filter(t -> (isOutput ? net.producers : net.consumers).contains(t.nodeId()))
                            .mapToDouble(t -> PlanReader.rate(t, net.item, isOutput)).sum();
                    most = Math.max(most, rate / (net.belt.itemsPerSecond() * TrackPlanner.USABLE_SHARE / (isOutput ? 2 : 1)));
                }
            }
        }
        return (int) Math.ceil(most - 1e-6);
    }

    /** Equal parts that all make their own items for each other. They need whole machines, so there may be a few more of them. */
    private void divideTogether(List<RowTask> members, List<ItemNet> between, int parts) {
        if (parts <= 1) {
            return;
        }
        Map<String, List<String>> names = new HashMap<>();
        for (RowTask task : members) {
            tasks.remove(task.nodeId());
            int machines = Math.ceilDiv(task.machines(), parts);
            for (int i = 1; i <= parts; i++) {
                String name = task.nodeId() + "#" + i;
                tasks.put(name, task.part(name, machines, task.utilization() * task.machines() / (machines * parts)));
                names.computeIfAbsent(task.nodeId(), k -> new ArrayList<>()).add(name);
            }
        }
        for (ItemNet net : between) {
            nets.remove(net);
            for (int i = 0; i < parts; i++) {
                ItemNet part = net.part(parts);
                for (Set<String> ends : List.of(part.producers, part.consumers)) {
                    List<String> before = List.copyOf(ends);
                    ends.clear();
                    for (String end : before) {
                        ends.add(names.get(end).get(i));
                    }
                }
                nets.add(part);
            }
        }
        for (ItemNet net : shared) {
            for (Set<String> ends : List.of(net.producers, net.consumers)) {
                for (String end : List.copyOf(ends)) {
                    if (names.containsKey(end)) {
                        ends.remove(end);
                        ends.addAll(names.get(end));
                    }
                }
            }
        }
    }

    private static ItemNet copy(ItemNet net) {
        ItemNet copy = new ItemNet(net.item);
        copy.producers.addAll(net.producers);
        copy.consumers.addAll(net.consumers);
        copy.belt = net.belt;
        copy.isSupplied = net.isSupplied;
        copy.isDelivered = net.isDelivered;
        copy.isOre = net.isOre;
        copy.beltsAtEnd = net.beltsAtEnd;
        return copy;
    }

    private static boolean touches(ItemNet net, String nodeId) {
        return net.producers.contains(nodeId) || net.consumers.contains(nodeId);
    }

    boolean isShared(ItemNet net) {
        return shared.contains(net);
    }

    private boolean belongsOnBus(ItemNet net) {
        return net.isOnBus || net.isSupplied || net.isDelivered || net.consumers.size() > 1
                || net.producers.stream().anyMatch(this::isFurnace) && !net.consumers.stream().allMatch(this::isFurnace);
    }

    private boolean isFurnace(String nodeId) {
        return tasks.get(nodeId).machine().categories().contains("smelting");
    }

    /** So many that each part gets every item through one junction, which takes from both sides of a belt. */
    private int partsFor(RowTask task) {
        double parts = (double) task.machines() / MOST_MACHINES;
        for (boolean isOutput : new boolean[]{false, true}) {
            for (String item : (isOutput ? task.outputs() : task.inputs()).keySet()) {
                boolean isOre = !isOutput && nets.stream().anyMatch(n -> n.isOre && n.item.equals(item) && n.consumers.contains(task.nodeId()));
                parts = Math.max(parts, task.peakRate(item, isOutput) / (task.belts().get(item).itemsPerSecond() * (isOre ? ItemNet.ORE_SHARE : BusBuilder.JUNCTION_SHARE)));
            }
        }
        return Math.min(task.machines(), (int) Math.ceil(parts - 1e-6));
    }

    private void divide(RowTask task, int parts) {
        if (parts <= 1) {
            return;
        }
        Map<String, RowTask> before = new LinkedHashMap<>(tasks);
        tasks.clear();
        List<String> names = new ArrayList<>();
        for (RowTask t : before.values()) {
            if (t != task) {
                tasks.put(t.nodeId(), t);
                continue;
            }
            int left = task.machines();
            for (int open = parts; open > 0; open--) {
                int machines = Math.ceilDiv(left, open);
                String name = task.nodeId() + "#" + open;
                tasks.put(name, task.part(name, machines, task.utilization()));
                names.add(name);
                left -= machines;
            }
        }
        for (ItemNet net : nets) {
            for (Set<String> ends : List.of(net.producers, net.consumers)) {
                if (ends.remove(task.nodeId())) {
                    ends.addAll(names);
                }
            }
        }
    }

    /** Makes an area that could not be connected easier: smaller, or with one item more on the bus. @return whether that is possible */
    boolean simplify(BusModule module) {
        if (module.tasks.size() == 1) {
            RowTask task = module.tasks.getFirst();
            if (task.machines() == 1) {
                return false;
            }
            divide(task, 2);
            return true;
        }
        return nets.stream().filter(n -> !shared.contains(n) && module.touches(n) && !isCyclic(n))
                .max(Comparator.comparingDouble(n -> n.consumers.stream().mapToDouble(c -> PlanReader.rate(tasks.get(c), n.item, false)).sum()))
                .map(n -> {
                    shared.add(n);
                    divideLargeAreas();
                    return true;
                }).orElse(false);
    }

    /** Whether the machines at both ends would share an area anyway, because they need each other. */
    private boolean isCyclic(ItemNet net) {
        Set<String> reached = new HashSet<>(net.consumers);
        while (reached.addAll(nets.stream().filter(n -> n.producers.stream().anyMatch(reached::contains)).flatMap(n -> n.consumers.stream()).toList())) {
            // Follows the items until nothing new comes up.
        }
        return net.producers.stream().anyMatch(reached::contains);
    }

    // --- areas -----------------------------------------------------------------------------------

    /** Suppliers come before the areas that need them. */
    List<BusModule> modules() {
        Map<String, String> area = new HashMap<>();
        tasks.keySet().forEach(id -> area.put(id, id));
        for (ItemNet net : nets) {
            if (!shared.contains(net)) {
                mergeEnds(area, net);
            }
        }
        while (joinCycle(area)) {
            // Areas that supply each other in a circle become one.
        }
        Map<String, Set<String>> suppliers = suppliers(area);
        Set<String> order = new LinkedHashSet<>();
        Set<String> supplying = suppliers.values().stream().flatMap(Set::stream).collect(Collectors.toSet());
        List<String> areas = tasks.keySet().stream().map(area::get).distinct().toList();
        // Furnaces stand at the head of the bus.
        tasks.keySet().stream().filter(this::isFurnace).map(area::get).forEach(a -> visit(a, suppliers, order));
        areas.stream().filter(a -> !supplying.contains(a)).forEach(a -> visit(a, suppliers, order));
        return order.stream().map(a -> module(tasks.values().stream().filter(t -> area.get(t.nodeId()).equals(a)).toList())).toList();
    }

    private static void mergeEnds(Map<String, String> area, ItemNet net) {
        List<String> ends = new ArrayList<>(net.producers);
        ends.addAll(net.consumers);
        ends.forEach(e -> merge(area, ends.getFirst(), e));
    }

    private static void merge(Map<String, String> area, String first, String second) {
        String kept = area.get(first);
        String merged = area.get(second);
        area.replaceAll((id, a) -> a.equals(merged) ? kept : a);
    }

    private Map<String, Set<String>> suppliers(Map<String, String> area) {
        Map<String, Set<String>> suppliers = new HashMap<>();
        for (ItemNet net : nets) {
            // An area that makes enough of an item for itself does not depend on others that make it.
            Map<String, Double> surplus = new LinkedHashMap<>();
            net.producers.forEach(p -> surplus.merge(area.get(p), PlanReader.rate(tasks.get(p), net.item, true) * BALANCED, Double::sum));
            net.consumers.forEach(c -> surplus.merge(area.get(c), -PlanReader.rate(tasks.get(c), net.item, false), Double::sum));
            surplus.forEach((consumer, missing) -> {
                if (missing < 0) {
                    surplus.forEach((producer, spare) -> {
                        if (spare > 0) {
                            suppliers.computeIfAbsent(consumer, k -> new LinkedHashSet<>()).add(producer);
                        }
                    });
                }
            });
        }
        return suppliers;
    }

    private boolean joinCycle(Map<String, String> area) {
        Map<String, Set<String>> suppliers = suppliers(area);
        for (String start : suppliers.keySet().stream().sorted().toList()) {
            for (String supplier : suppliers.get(start)) {
                if (depends(supplier, start, suppliers, new HashSet<>())) {
                    merge(area, start, supplier);
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean depends(String area, String wanted, Map<String, Set<String>> suppliers, Set<String> seen) {
        return area.equals(wanted) || seen.add(area) && suppliers.getOrDefault(area, Set.of()).stream().anyMatch(s -> depends(s, wanted, suppliers, seen));
    }

    private static void visit(String area, Map<String, Set<String>> suppliers, Set<String> order) {
        if (!order.contains(area)) {
            suppliers.getOrDefault(area, Set.of()).forEach(s -> visit(s, suppliers, order));
            order.add(area);
        }
    }

    private BusModule module(List<RowTask> members) {
        List<ItemNet> own = new ArrayList<>();
        for (ItemNet net : nets) {
            ItemNet local = new ItemNet(net.item);
            local.belt = net.belt;
            double made = 0;
            double used = 0;
            for (RowTask task : members) {
                if (net.producers.contains(task.nodeId())) {
                    local.producers.add(task.nodeId());
                    made += PlanReader.rate(task, net.item, true);
                }
                if (net.consumers.contains(task.nodeId())) {
                    local.consumers.add(task.nodeId());
                    used += PlanReader.rate(task, net.item, false);
                }
            }
            if (local.producers.isEmpty() && local.consumers.isEmpty()) {
                continue;
            }
            if (shared.contains(net)) {
                local.isSupplied = local.producers.isEmpty() || used > made * BALANCED;
                local.isDelivered = local.consumers.isEmpty() || made > used * BALANCED;
                local.supply = Math.max(0, used - made);
                local.delivery = Math.max(0, made - used);
            }
            own.add(local);
        }
        return new BusModule(members, own);
    }
}
