package com.factorioplanner.factory;

import com.factorioplanner.calculation.CalculationResult;
import com.factorioplanner.calculation.CalculationResult.Flow;
import com.factorioplanner.calculation.CalculationResult.FlowRole;
import com.factorioplanner.calculation.CalculationResult.ItemBalance;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.ItemTransport;
import com.factorioplanner.logistics.LogisticsCalculator;
import com.factorioplanner.production.ProductionPlan;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Draws a calculated production chain as a factory. Positions are assigned by the client's auto-layout. */
public final class LayoutGenerator {

    public FactoryLayout generate(GameDataset dataset, ProductionPlan plan, CalculationResult result) {
        List<LayoutNode> nodes = new ArrayList<>();
        for (CalculationResult.Step step : result.steps()) {
            nodes.add(new LayoutNode(machineNode(step.recipeId()), NodeType.MACHINES, step.recipeId(), null,
                    step.machineId() == null ? null : step.machinesBuilt(), null, null, 0, 0));
        }
        for (ItemBalance item : result.items()) {
            if (item.imported() > 0) {
                nodes.add(new LayoutNode(sourceNode(item.itemId()), NodeType.SOURCE, null, item.itemId(), null, null, null, 0, 0));
            }
            if (item.demanded() > 0) {
                nodes.add(new LayoutNode(targetNode(item.itemId()), NodeType.SINK, null, item.itemId(), null, null, item.demanded(), 0, 0));
            }
            if (item.surplus() > 0) {
                nodes.add(new LayoutNode(surplusNode(item.itemId()), NodeType.SINK, null, item.itemId(), null, null, null, 0, 0));
            }
        }
        return new FactoryLayout(nodes, edges(dataset, plan, result));
    }

    private record Connection(String source, String target, String itemId) {
    }

    private static List<LayoutEdge> edges(GameDataset dataset, ProductionPlan plan, CalculationResult result) {
        Map<Connection, Double> streams = new LinkedHashMap<>();
        for (Flow flow : result.flows()) {
            String source = flow.sourceRecipeId() == null ? sourceNode(flow.itemId()) : machineNode(flow.sourceRecipeId());
            String target = flow.targetRecipeId() != null ? machineNode(flow.targetRecipeId())
                    : flow.role() == FlowRole.TARGET ? targetNode(flow.itemId()) : surplusNode(flow.itemId());
            if (!source.equals(target)) {
                streams.merge(new Connection(source, target, flow.itemId()), flow.perSecond(), Double::sum);
            }
        }
        LogisticsCalculator logistics = new LogisticsCalculator(dataset, plan.logistics());
        return streams.entrySet().stream().map(e -> {
            Connection c = e.getKey();
            ItemTransport transport = logistics.transport(dataset.item(c.itemId()), e.getValue());
            return new LayoutEdge(c.source() + ">" + c.target() + ">" + c.itemId(), c.source(), c.target(), c.itemId(),
                    transport.beltId(), Math.max(1, transport.built()));
        }).toList();
    }

    private static String machineNode(String recipeId) {
        return "recipe/" + recipeId;
    }

    private static String sourceNode(String itemId) {
        return "source/" + itemId;
    }

    private static String targetNode(String itemId) {
        return "target/" + itemId;
    }

    private static String surplusNode(String itemId) {
        return "surplus/" + itemId;
    }
}
