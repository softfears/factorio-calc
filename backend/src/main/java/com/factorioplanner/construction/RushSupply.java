package com.factorioplanner.construction;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * More machines for what others on a main bus use. Until its long belts are full, which takes hours, every machine works
 * without a break. Because machines come whole, together they take more than planned, and those last on the way get too
 * little. So the makers feed all their users at full speed: furnaces always, because plates go into everything, and
 * others up to {@link #MOST_ABOVE_PLAN}.
 */
final class RushSupply {

    /** A single machine that hardly works would otherwise ask for many times what the plan needs. */
    private static final double MOST_ABOVE_PLAN = 0.15;

    private final BuildTask planned;
    private final Map<String, RowTask> tasks;

    /** @param planned one of the equal factories, because dividing the plan rounds machines up once more */
    RushSupply(BuildTask planned) {
        this.planned = planned;
        this.tasks = new LinkedHashMap<>(planned.tasks());
        boolean isChanged = true;
        while (isChanged) {
            // More machines need more themselves.
            isChanged = false;
            for (String id : planned.tasks().keySet()) {
                isChanged |= hasGrown(id);
            }
        }
    }

    BuildTask task() {
        return new BuildTask(tasks, planned.nets(), planned.laboratories(), planned.omissions(), planned.copies());
    }

    private boolean hasGrown(String id) {
        RowTask task = tasks.get(id);
        int machines = task.machines();
        for (ItemNet net : planned.nets()) {
            if (net.producers.contains(id) && !net.isSupplied) {
                machines = Math.max(machines, needed(task, net));
            }
        }
        if (machines == task.machines()) {
            return false;
        }
        tasks.put(id, task.part(id, machines, task.utilization() * task.machines() / machines));
        return true;
    }

    private int needed(RowTask task, ItemNet net) {
        boolean isFurnace = task.machine().categories().contains("smelting");
        double own = PlanReader.rate(task, net.item, true);
        // More of a finished product, or of the second one of a recipe, would only be in the way. What is left of oil gets cracked.
        if (own == 0 || !isFurnace && (net.isDelivered || net.belt != null && task.process().production().size() > 1)) {
            return 0;
        }
        double taken = tasksOf(net.consumers).stream().mapToDouble(t -> atFullSpeed(t, net.item, false)).sum() + net.delivery;
        double made = tasksOf(net.producers).stream().mapToDouble(t -> PlanReader.rate(t, net.item, true)).sum();
        double most = isFurnace ? Double.MAX_VALUE : 1 + MOST_ABOVE_PLAN;
        return (int) Math.ceil(Math.min(taken / made, most) * own * task.machines() / atFullSpeed(task, net.item, true) - 1e-6);
    }

    /** Of all machines together, for fluids as well. */
    private static double atFullSpeed(RowTask task, String item, boolean isOutput) {
        return PlanReader.rate(task, item, isOutput) / task.utilization();
    }

    private List<RowTask> tasksOf(Collection<String> ids) {
        return ids.stream().map(tasks::get).filter(Objects::nonNull).toList();
    }
}
