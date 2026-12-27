package com.factorioplanner.construction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Splits elements into rows and orders the rows so that materials move from north to south. */
final class RowPlanner {

    private static final int WIDEST_ROW = 60;

    private final Map<String, RowTask> tasks;
    private final Map<String, Set<String>> suppliers = new HashMap<>();
    private final Set<String> visited = new HashSet<>();
    private final List<String> order = new ArrayList<>();

    RowPlanner(Map<String, RowTask> tasks, List<ItemNet> nets) {
        this.tasks = tasks;
        for (ItemNet net : nets) {
            for (String consumer : net.consumers) {
                suppliers.computeIfAbsent(consumer, k -> new LinkedHashSet<>()).addAll(net.producers);
            }
        }
        Set<String> supplying = new HashSet<>();
        suppliers.forEach((consumer, producers) -> producers.stream().filter(p -> !p.equals(consumer)).forEach(supplying::add));
        tasks.keySet().stream().filter(id -> !supplying.contains(id)).forEach(this::visit);
        tasks.keySet().forEach(this::visit);
    }

    /** Suppliers first, right before the element that needs them. */
    private void visit(String nodeId) {
        if (visited.add(nodeId)) {
            suppliers.getOrDefault(nodeId, Set.of()).forEach(this::visit);
            order.add(nodeId);
        }
    }

    List<MachineRow> rows(RowDesigner designer) {
        List<MachineRow> rows = new ArrayList<>();
        for (String id : order) {
            RowTask task = tasks.get(id);
            int left = task.machines();
            int largest = designer.largestRow(task, WIDEST_ROW);
            for (int parts = (left + largest - 1) / largest; parts > 0; parts--) {
                int machines = (left + parts - 1) / parts;
                rows.add(new MachineRow(task, machines));
                left -= machines;
            }
        }
        return rows;
    }
}
