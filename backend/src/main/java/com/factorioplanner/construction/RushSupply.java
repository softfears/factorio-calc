package com.factorioplanner.construction;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * More machines for what others use, above all on a main bus. Until its long belts are full, which takes hours, every machine works
 * without a break. Because machines come whole, together they take more than planned, and those last on the way get too
 * little. So the makers feed all their users at full speed, up to {@link #MOST_ABOVE_PLAN}. Furnaces have more already,
 * see {@link PlanReader#addFurnaces}.
 */
final class RushSupply {

    /** A single machine that hardly works would otherwise ask for many times what the plan needs. */
    private static final double MOST_ABOVE_PLAN = 0.15;

    /** So few machines work for belts that are full after minutes. */
    private static final int FEW_MACHINES = 10;

    private final List<ItemNet> nets;
    private final Map<String, RowTask> tasks;
    private final double fed;
    private final Predicate<RowTask> canGrow;

    /**
     * @param planned one of the equal factories, because dividing the plan rounds machines up once more
     * @param fed     share of the full speed of the users that has to be enough
     */
    private RushSupply(Map<String, RowTask> planned, List<ItemNet> nets, double fed, Predicate<RowTask> canGrow) {
        this.nets = nets;
        this.tasks = new LinkedHashMap<>(planned);
        this.fed = fed;
        this.canGrow = canGrow;
        boolean isChanged = true;
        while (isChanged) {
            // More machines need more themselves.
            isChanged = false;
            for (String id : planned.keySet()) {
                isChanged |= hasGrown(id);
            }
        }
    }

    static BuildTask onBus(BuildTask planned) {
        return new BuildTask(new RushSupply(planned.tasks(), planned.nets(), 1, t -> true).tasks, planned.nets(), planned.laboratories(), planned.omissions(), planned.copies());
    }

    /**
     * For a compact factory made of equal parts. Its belts are short, so the spare machines are enough unless rounding up
     * in each part has given the users much more, and only for products that many machines make. Plates and oil never ran short.
     */
    static List<RowTask> inParts(List<RowTask> parts, List<ItemNet> nets) {
        Map<String, RowTask> planned = new LinkedHashMap<>();
        parts.forEach(t -> planned.put(t.nodeId(), t));
        return List.copyOf(new RushSupply(planned, nets, 1 / (1 + RowTask.SPARE),
                t -> t.fluids().isEmpty() && !t.machine().categories().contains("smelting") && t.machines() >= FEW_MACHINES).tasks.values());
    }

    private boolean hasGrown(String id) {
        RowTask task = tasks.get(id);
        if (!canGrow.test(task)) {
            return false;
        }
        int machines = task.machines();
        for (ItemNet net : nets) {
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
        double own = PlanReader.rate(task, net.item, true);
        // More of a finished product, or of the second one of a recipe, would only be in the way. What is left of oil gets cracked.
        if (own == 0 || net.isDelivered || net.belt != null && task.process().production().size() > 1) {
            return 0;
        }
        double taken = tasksOf(net.consumers).stream().mapToDouble(t -> atFullSpeed(t, net.item, false)).sum();
        double made = tasksOf(net.producers).stream().mapToDouble(t -> PlanReader.rate(t, net.item, true)).sum();
        double working = task.machines() * task.utilization();
        int needed = (int) Math.ceil(taken * fed / made * working - 1e-6);
        int most = (int) Math.ceil(working * (1 + MOST_ABOVE_PLAN) - 1e-6);
        // Where a few refineries or crackers are enough, even one oversized user such as a sulfur plant takes a large part of the gas.
        return Math.min(needed, net.belt == null ? Math.max(most, (int) Math.ceil(working - 1e-6) + 1) : most);
    }

    /** Of all machines together, for fluids as well. */
    private static double atFullSpeed(RowTask task, String item, boolean isOutput) {
        return PlanReader.rate(task, item, isOutput) / task.utilization();
    }

    private List<RowTask> tasksOf(Collection<String> ids) {
        return ids.stream().map(tasks::get).filter(Objects::nonNull).toList();
    }
}
