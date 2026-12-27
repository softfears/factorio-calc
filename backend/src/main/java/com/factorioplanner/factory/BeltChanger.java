package com.factorioplanner.factory;

import com.factorioplanner.factory.FullLoadSolver.FullLoad;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.logistics.LogisticsCalculator;
import com.factorioplanner.production.PlanValidator;
import com.factorioplanner.production.ProductionPlan;

import java.util.HashMap;
import java.util.Map;
import java.util.function.ToDoubleFunction;

/**
 * Moves everything drawn to one belt tier and counts the parallel belts anew, so that they carry as much as before.
 * Machines, pipes and belts that already have the tier stay as they are.
 */
public final class BeltChanger {

    /** @param plan the plan before the change, because belts without a tier of their own have that of the plan */
    public FactoryLayout change(GameDataset dataset, ProductionPlan plan, FactoryLayout layout, String beltId) {
        new PlanValidator(dataset).validate(plan);
        Belt belt = dataset.belt(beltId);
        LogisticsCalculator logistics = new LogisticsCalculator(dataset, plan.logistics());
        double capacity = logistics.beltCapacity(belt);
        LayoutModel model = new LayoutModel(dataset, plan, layout);
        Map<String, Integer> lines = lines(model, capacity);
        String planBelt = logistics.defaultBelt().id();
        return new FactoryLayout(
                layout.nodes().stream().map(n -> {
                    if (n.type() != NodeType.BUS || !dataset.item(n.itemId()).isSolid()) {
                        return n;
                    }
                    LayoutNode changed = n.withBelt(beltId);
                    return isSame(n.beltId(), planBelt, beltId) ? changed : changed.withLines(lines.get(n.id()));
                }).toList(),
                layout.edges().stream().map(e -> {
                    // A connection that matches no dependency carries nothing, but may even name an unknown item.
                    if (!lines.containsKey(e.id()) || !dataset.item(e.itemId()).isSolid()) {
                        return e;
                    }
                    LayoutEdge changed = e.withBelt(beltId);
                    return isSame(e.beltId(), planBelt, beltId) ? changed : changed.withLines(lines.get(e.id()));
                }).toList(),
                layout.groups());
    }

    private static boolean isSame(String own, String planBelt, String beltId) {
        return beltId.equals(own == null ? planBelt : own);
    }

    /** Belts of the given capacity by bus and connection. */
    private static Map<String, Integer> lines(LayoutModel model, double capacity) {
        Map<String, Double> flows = new LayoutFlowSolver(model).solve().flows();
        FullLoad full = new FullLoadSolver(model).solve();
        Map<String, Integer> lines = new HashMap<>();
        model.connections.forEach(c -> lines.put(c.edge().id(),
                needed(id -> id.get(c.edge().id()), flows, full.flows(), c.capacity(), capacity)));
        model.busCapacities.forEach((bus, before) -> lines.put(bus, needed(
                all -> model.connections.stream().filter(c -> c.edge().source().equals(bus)).mapToDouble(c -> all.get(c.edge().id())).sum(),
                flows, full.flows(), before, capacity)));
        return lines;
    }

    /** What flows now or with all machines working, but never more than the old belts could carry. */
    private static int needed(ToDoubleFunction<Map<String, Double>> stream, Map<String, Double> now, Map<String, Double> full,
                              double before, double capacity) {
        double wanted = Math.max(stream.applyAsDouble(now), stream.applyAsDouble(full));
        return LayoutBalancer.atLeastOne(Math.min(wanted, before) / capacity);
    }
}
