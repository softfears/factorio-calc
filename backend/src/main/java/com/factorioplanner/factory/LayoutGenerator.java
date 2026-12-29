package com.factorioplanner.factory;

import com.factorioplanner.calculation.CalculationResult;
import com.factorioplanner.calculation.CalculationResult.Flow;
import com.factorioplanner.calculation.CalculationResult.FlowRole;
import com.factorioplanner.calculation.CalculationResult.ItemBalance;
import com.factorioplanner.calculation.CalculationResult.Step;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.ItemTransport;
import com.factorioplanner.logistics.LogisticsCalculator;
import com.factorioplanner.power.PowerSource;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.SetupResolver;
import com.factorioplanner.production.Smelting;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Draws a calculated production chain as a factory. Positions are assigned by the client's auto-layout. */
public final class LayoutGenerator {

    /** The element that stands for the power used by the whole factory. */
    static final String POWER_DEMAND = targetNode(PowerSource.ELECTRICITY);

    /** The client keeps the elements of this group together when it arranges the diagram. */
    static final String SMELTING_GROUP = "group/smelting";
    /** The same for furnaces that feed the factory from beside it. The client shows them. */
    static final String SMELTING_CENTRE = "group/smelting-centre";

    public FactoryLayout generate(GameDataset dataset, ProductionPlan plan, CalculationResult result) {
        return generate(dataset, plan, result, LayoutArrangement.CHAIN);
    }

    public FactoryLayout generate(
            GameDataset dataset, ProductionPlan plan, CalculationResult result, LayoutArrangement arrangement) {
        LogisticsCalculator logistics = new LogisticsCalculator(dataset, plan.logistics());
        List<LayoutNode> nodes = nodes(dataset, plan, result);
        List<ItemStream> streams = streams(result);
        if (arrangement == LayoutArrangement.MAIN_BUS) {
            MainBusRouter router = new MainBusRouter(dataset, logistics, result, nodes, streams);
            router.route();
            nodes = router.nodes();
            streams = router.streams();
        }
        List<LayoutEdge> edges = streams.stream().map(s -> edge(s, dataset, logistics)).toList();
        return new FactoryLayout(nodes, edges, plan.smelting() == Smelting.INCLUDED ? List.of() : smeltingGroup(dataset, plan.smelting(), nodes, edges));
    }

    private static List<LayoutGroup> smeltingGroup(GameDataset dataset, Smelting smelting, List<LayoutNode> nodes, List<LayoutEdge> edges) {
        Set<String> members = new SmeltingPart(dataset).nodesOf(nodes, edges);
        return members.isEmpty() ? List.of() : List.of(new LayoutGroup(smelting.isCentre() ? SMELTING_CENTRE : SMELTING_GROUP,
                smelting.isCentre() ? "Centrum przepalania" : "Przepalanie",
                nodes.stream().map(LayoutNode::id).filter(members::contains).toList()));
    }

    private static List<LayoutNode> nodes(GameDataset dataset, ProductionPlan plan, CalculationResult result) {
        SetupResolver setups = new SetupResolver(dataset, plan);
        List<LayoutNode> nodes = new ArrayList<>();
        for (Step step : result.steps()) {
            nodes.add(new LayoutNode(machineNode(step.recipeId()), NodeType.MACHINES, step.recipeId(), null,
                    step.machineId() == null ? null : step.machinesBuilt(), chosenEquipment(dataset, plan, setups, step), null, 0, 0));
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
        return nodes;
    }

    /**
     * Modules chosen by the program are written into the element. They fit the amounts of this drawing, and another
     * factory that is added later may need others. The same goes for a machine that suits a line of parts better.
     */
    private static MachineSetup chosenEquipment(GameDataset dataset, ProductionPlan plan, SetupResolver setups, Step step) {
        if (step.machineId() != null && !step.machineId().equals(setups.resolve(dataset.recipe(step.recipeId())).machineId())) {
            return new MachineSetup(step.machineId(), null, null, null);
        }
        if (plan.modules() == null || step.machineId() == null || dataset.machine(step.machineId()).moduleSlots() == 0
                || setups.hasChosenModules(dataset.recipe(step.recipeId()))) {
            return null;
        }
        MachineSetup own = plan.recipeSetups().getOrDefault(step.recipeId(), MachineSetup.EMPTY);
        return new MachineSetup(own.machineId(), own.qualityId(), step.setup().modules(), own.beacons());
    }

    private record Connection(String source, String target, String itemId) {
    }

    private static List<ItemStream> streams(CalculationResult result) {
        Map<Connection, Double> streams = new LinkedHashMap<>();
        for (Flow flow : result.flows()) {
            String source = flow.sourceRecipeId() == null ? sourceNode(flow.itemId()) : machineNode(flow.sourceRecipeId());
            String target = flow.targetRecipeId() != null ? machineNode(flow.targetRecipeId())
                    : flow.role() == FlowRole.TARGET ? targetNode(flow.itemId()) : surplusNode(flow.itemId());
            if (!source.equals(target)) {
                streams.merge(new Connection(source, target, flow.itemId()), flow.perSecond(), Double::sum);
            }
        }
        return streams.entrySet().stream()
                .map(e -> new ItemStream(e.getKey().source(), e.getKey().target(), e.getKey().itemId(), e.getValue())).toList();
    }

    private static LayoutEdge edge(ItemStream stream, GameDataset dataset, LogisticsCalculator logistics) {
        ItemTransport transport = logistics.transport(dataset.item(stream.itemId()), stream.perSecond());
        return new LayoutEdge(stream.source() + ">" + stream.target() + ">" + stream.itemId(), stream.source(),
                stream.target(), stream.itemId(), transport.beltId(), Math.max(1, transport.built()));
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
