package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintContent.MachineGroup;
import com.factorioplanner.calculation.Process;
import com.factorioplanner.calculation.ProcessFactory;
import com.factorioplanner.common.WholeUnits;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.LayoutAnalysis.TargetState;
import com.factorioplanner.factory.LayoutAnalyzer;
import com.factorioplanner.factory.LayoutEdge;
import com.factorioplanner.factory.LayoutNode;
import com.factorioplanner.factory.NodeType;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.LogisticsCalculator;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.recipe.Recipe;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Turns the machines of a blueprint into elements of the plan. Connections follow from the recipes: whatever one group
 * makes and another needs is connected. The belts drawn in the blueprint are not traced.
 */
final class BlueprintLayoutBuilder {

    private record Group(String nodeId, Process process, int machines) {

        /** Units per second at full speed; negative when consumed. */
        double fullRate(String item) {
            return process.net(item) * process.performance().craftsPerSecond() * machines;
        }
    }

    private final GameDataset dataset;
    private final ProductionPlan plan;
    private final LogisticsCalculator logistics;
    private final LayoutAnalyzer analyzer;
    private final String beltId;
    private final List<Group> groups = new ArrayList<>();
    private final List<LayoutNode> nodes = new ArrayList<>();
    private final List<LayoutEdge> edges = new ArrayList<>();
    private final Set<String> warnings = new LinkedHashSet<>();

    BlueprintLayoutBuilder(GameDataset dataset, ProductionPlan plan, LayoutAnalyzer analyzer, String beltId) {
        this.dataset = dataset;
        this.plan = plan;
        this.logistics = new LogisticsCalculator(dataset, plan.logistics());
        this.analyzer = analyzer;
        this.beltId = beltId;
    }

    void addMachines(MachineGroup group, Recipe recipe) {
        var setup = BlueprintReader.allowedSetup(dataset, recipe, group.setup(), warnings);
        String id = "blueprint/" + group.id();
        nodes.add(new LayoutNode(id, NodeType.MACHINES, recipe.id(), null, group.count(), setup, null, 0, 0));
        groups.add(new Group(id, new ProcessFactory(dataset, plan).create(recipe, setup), group.count()));
    }

    Set<String> warnings() {
        return warnings;
    }

    FactoryLayout build() {
        Set<String> items = groups.stream().flatMap(g -> g.process().items().stream())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        for (String item : items) {
            connect(item);
        }
        return withReachableTargets(new FactoryLayout(nodes, edges));
    }

    private void connect(String item) {
        List<Group> producers = groups.stream().filter(g -> g.process().net(item) > 0).toList();
        List<Group> consumers = groups.stream().filter(g -> g.process().net(item) < 0).toList();
        if (producers.isEmpty() && !consumers.isEmpty()) {
            String source = "blueprint/source/" + item;
            nodes.add(new LayoutNode(source, NodeType.SOURCE, null, item, null, null, null, 0, 0));
            consumers.forEach(c -> addEdge(source, c.nodeId(), item, -c.fullRate(item)));
        } else if (consumers.isEmpty() && !producers.isEmpty()) {
            String sink = "blueprint/target/" + item;
            double most = producers.stream().mapToDouble(p -> p.fullRate(item)).sum();
            nodes.add(new LayoutNode(sink, NodeType.SINK, null, item, null, null, most, 0, 0));
            producers.forEach(p -> addEdge(p.nodeId(), sink, item, p.fullRate(item)));
        } else {
            producers.forEach(p -> consumers.forEach(c ->
                    addEdge(p.nodeId(), c.nodeId(), item, Math.min(p.fullRate(item), -c.fullRate(item)))));
        }
    }

    private void addEdge(String source, String target, String item, double perSecond) {
        boolean fluid = dataset.item(item).isFluid();
        double capacity = fluid ? logistics.pipelineCapacity()
                : logistics.beltCapacity(beltId == null ? logistics.defaultBelt() : dataset.belt(beltId));
        edges.add(new LayoutEdge(source + ">" + target + ">" + item, source, target, item, fluid ? null : beltId,
                Math.max(1, WholeUnits.toBuild(perSecond / capacity))));
    }

    /** Asks for as much as the blueprint can really make, so that a sound blueprint does not look like a shortage. */
    private FactoryLayout withReachableTargets(FactoryLayout layout) {
        Map<String, Double> delivered = new LinkedHashMap<>();
        for (TargetState target : analyzer.analyze(dataset, plan, layout).targets()) {
            delivered.put(target.nodeId(), target.delivered());
        }
        return new FactoryLayout(layout.nodes().stream().map(node -> {
            Double rate = delivered.get(node.id());
            return rate == null ? node : new LayoutNode(node.id(), node.type(), null, node.itemId(), null, null,
                    rate > 0 ? rate : null, 0, 0);
        }).toList(), layout.edges());
    }
}
