package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.blueprint.BlueprintExporter.Stock;
import com.factorioplanner.calculation.ProcessFactory;
import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.construction.Area;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.DesignedPace;
import com.factorioplanner.construction.FactoryBuilder.PoleChoice;
import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.factory.LayoutBalancer;
import com.factorioplanner.factory.LayoutCompleter;
import com.factorioplanner.factory.LayoutEdge;
import com.factorioplanner.factory.LayoutGenerator;
import com.factorioplanner.factory.LayoutGroup;
import com.factorioplanner.factory.LayoutNode;
import com.factorioplanner.factory.LayoutOptimizer;
import com.factorioplanner.factory.NodeType;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.BusDirection;
import com.factorioplanner.production.DefenceSettings;
import com.factorioplanner.production.LogisticsSettings;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.ProductionTarget;
import com.factorioplanner.production.RobotNetwork;
import com.factorioplanner.production.Smelting;
import com.factorioplanner.simulation.GameSimulation;
import com.factorioplanner.support.Plans;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.factorioplanner.blueprint.ExportedGames.game;
import static com.factorioplanner.support.Datasets.SPACE_AGE;
import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;

/** A line of building parts beside a factory that makes something else. */
class PartsLineTest {

    private static final List<String> PARTS = List.of("transport-belt", "underground-belt", "splitter", "pipe", "inserter");

    private static Plans science(GameDataset dataset) {
        return plan(dataset).machine("crafting", "assembling-machine-2").logistics(inserters("fast-inserter"));
    }

    private static LogisticsSettings inserters(String best) {
        return new LogisticsSettings(null, null, null, null, null, null, null, null, best);
    }

    private static Plans parts(Plans plan) {
        PARTS.forEach(p -> plan.nonstop(p, 1500));
        return plan;
    }

    private static FactoryLayout drawn(GameDataset dataset, ProductionPlan plan, LayoutArrangement arrangement) {
        return new LayoutGenerator().generate(dataset, plan, new ProductionCalculator(new DesignedPace()).calculate(dataset, plan), arrangement);
    }

    /** What the client draws: the factory, and the line below it as a group of its own. */
    private static FactoryLayout both(FactoryLayout factory, FactoryLayout line) {
        List<LayoutNode> nodes = new ArrayList<>(factory.nodes());
        line.nodes().forEach(n -> nodes.add(new LayoutNode("part-1/" + n.id(), n.type(), n.recipeId(), n.itemId(), n.machineCount(), n.setup(), n.ratePerSecond(), n.x(), n.y())));
        List<LayoutEdge> edges = new ArrayList<>(factory.edges());
        line.edges().forEach(e -> edges.add(new LayoutEdge("part-1/" + e.id(), "part-1/" + e.source(), "part-1/" + e.target(), e.itemId(), e.beltId(), e.lines())));
        List<LayoutGroup> groups = new ArrayList<>(factory.groups());
        groups.add(new LayoutGroup("group/parts-line-1", "Linia części", line.nodes().stream().map(n -> "part-1/" + n.id()).toList()));
        return new FactoryLayout(nodes, edges, groups);
    }

    private record Case(ProductionPlan plan, FactoryLayout layout, FactoryLayout factory, FactoryLayout line) {
    }

    private static Case create(GameDataset dataset, Plans factory, Plans line, FactoryStyle style) {
        ProductionPlan main = factory.build();
        FactoryLayout drawn = drawn(dataset, main, style == FactoryStyle.MAIN_BUS ? LayoutArrangement.MAIN_BUS : LayoutArrangement.CHAIN);
        ProductionPlan parts = line.build();
        FactoryLayout own = drawn(dataset, parts, LayoutArrangement.CHAIN);
        // The plan has one target for an item, also when both make it.
        Set<String> made = parts.targets().stream().map(ProductionTarget::itemId).collect(Collectors.toSet());
        List<ProductionTarget> targets = Stream.concat(main.targets().stream().filter(t -> !made.contains(t.itemId())), parts.targets().stream()).toList();
        return new Case(main.withTargets(targets), both(drawn, own), drawn, own);
    }

    private static ExportedBlueprint export(GameDataset dataset, ProductionPlan plan, FactoryLayout layout, FactoryPart part, FactoryStyle style) {
        return ExportedGames.exporter().export(dataset, plan, layout, "Test", PoleChoice.DEFAULT, part, style);
    }

    /** Crafts of all machines with the recipe compared with what they could do without a break. */
    private static double busy(GameDataset dataset, ProductionPlan plan, FactoryLayout line, Map<String, Double> crafts, String recipe) {
        ProcessFactory processes = new ProcessFactory(dataset, plan);
        double possible = line.nodes().stream().filter(n -> n.type() == NodeType.MACHINES && recipe.equals(n.recipeId()))
                .mapToDouble(n -> n.machineCount() * processes.create(dataset.recipe(recipe), n.setup(), 0).performance().craftsPerSecond()).sum();
        return crafts.getOrDefault(recipe, 0.0) / possible;
    }

    private static Plans twoPacks(GameDataset dataset) {
        return science(dataset).perMinute("automation-science-pack", 30).perMinute("logistic-science-pack", 30);
    }

    @ParameterizedTest
    @EnumSource(FactoryStyle.class)
    void partsAreMadeWithoutABreakBesideTheFactory(FactoryStyle style) {
        Case c = create(VANILLA_2, twoPacks(VANILLA_2), parts(science(VANILLA_2)), style);
        ExportedBlueprint exported = export(VANILLA_2, c.plan(), c.layout(), FactoryPart.ALL, style);

        assertThat(exported.warnings()).isEmpty();
        assertThat(exported.stocks()).extracting(Stock::itemId).containsAll(PARTS);
        assertThat(exported.ports()).filteredOn(p -> !p.isInput()).extracting(Port::itemId).containsOnly("automation-science-pack", "logistic-science-pack");
        GameSimulation game = game(VANILLA_2, c.plan(), exported);
        game.emptyChests();
        Map<String, Double> made = game.run(1500, 300);
        assertThat(made.get("automation-science-pack")).isGreaterThan(0.49);
        assertThat(made.get("logistic-science-pack")).isGreaterThan(0.49);
        for (String part : PARTS) {
            assertThat(busy(VANILLA_2, c.plan(), c.line(), game.crafts(300), part)).as(part).isGreaterThan(0.95);
        }
    }

    /** Nobody takes anything out of the chests, and the factory does not notice. */
    @Test
    void fullChestsDoNotStopTheFactory() {
        Case c = create(VANILLA_2, twoPacks(VANILLA_2), science(VANILLA_2).nonstop("transport-belt", 100).nonstop("pipe", 100), FactoryStyle.COMPACT);
        ExportedBlueprint exported = export(VANILLA_2, c.plan(), c.layout(), FactoryPart.ALL, FactoryStyle.COMPACT);

        GameSimulation game = game(VANILLA_2, c.plan(), exported);
        Map<String, Double> made = game.run(1500, 300);
        assertThat(made.get("automation-science-pack")).isGreaterThan(0.49);
        assertThat(made.get("logistic-science-pack")).isGreaterThan(0.49);
        assertThat(game.crafts(300).getOrDefault("pipe", 0.0)).isZero();
    }

    /** A factory can deliver belts that the line makes as well. Chests stand only at the line. */
    @Test
    void theFactoryKeepsItsOwnBelts() {
        Case c = create(VANILLA_2, twoPacks(VANILLA_2).perMinute("transport-belt", 30), science(VANILLA_2).nonstop("transport-belt", 200), FactoryStyle.COMPACT);
        ExportedBlueprint exported = export(VANILLA_2, c.plan(), c.layout(), FactoryPart.ALL, FactoryStyle.COMPACT);

        assertThat(exported.ports()).filteredOn(p -> !p.isInput()).extracting(Port::itemId).contains("transport-belt");
        assertThat(exported.stocks()).extracting(Stock::itemId).containsOnly("transport-belt");
    }

    @ParameterizedTest
    @EnumSource(Smelting.class)
    void theLineHasItsOwnFurnacesWhateverTheFactoryHas(Smelting smelting) {
        Case c = create(VANILLA_2, twoPacks(VANILLA_2).smelting(smelting), parts(science(VANILLA_2)), FactoryStyle.MAIN_BUS);

        ExportedBlueprint exported = export(VANILLA_2, c.plan(), c.layout(), FactoryPart.WITHOUT_SMELTING, FactoryStyle.MAIN_BUS);
        assertThat(exported.stocks()).extracting(Stock::itemId).containsAll(PARTS);
        assertThat(exported.ports()).filteredOn(Port::isInput).extracting(Port::itemId).contains("iron-ore");
        game(VANILLA_2, c.plan(), exported);

        ExportedBlueprint furnaces = export(VANILLA_2, c.plan(), c.layout(), FactoryPart.SMELTING, FactoryStyle.MAIN_BUS);
        assertThat(furnaces.stocks()).isEmpty();
        assertThat(furnaces.warnings()).noneMatch(w -> w.contains("Linii części"));
    }

    @Test
    void standsInsideTheDefenceBesideAHorizontalBus() {
        Plans factory = twoPacks(SPACE_AGE).on("nauvis").robots(RobotNetwork.WORKSHOP).defendedBy(new DefenceSettings(List.of("stone-wall", "gun-turret"), null, null))
                .logistics(new LogisticsSettings(null, null, null, null, null, null, null, BusDirection.HORIZONTAL, "fast-inserter"));
        Case c = create(SPACE_AGE, factory, parts(science(SPACE_AGE).on("nauvis")), FactoryStyle.MAIN_BUS);
        ExportedBlueprint exported = export(SPACE_AGE, c.plan(), c.layout(), FactoryPart.ALL, FactoryStyle.MAIN_BUS);

        Area inside = exported.defence().factory();
        assertThat(exported.stocks()).extracting(Stock::itemId).containsAll(PARTS);
        assertThat(exported.stocks()).allMatch(s -> s.x() >= inside.x() && s.x() < inside.x() + inside.width() && s.y() >= inside.y() && s.y() < inside.y() + inside.height());
        game(SPACE_AGE, c.plan(), exported);
    }

    @Test
    void aFactoryOfSeveralCopiesHasNoLine() {
        Case c = create(VANILLA_2, science(VANILLA_2).perMinute("automation-science-pack", 6000), parts(science(VANILLA_2)), FactoryStyle.MAIN_BUS);
        ExportedBlueprint exported = export(VANILLA_2, c.plan(), c.layout(), FactoryPart.ALL, FactoryStyle.MAIN_BUS);

        assertThat(exported.copies()).isGreaterThan(1);
        assertThat(exported.stocks()).isEmpty();
        assertThat(exported.warnings()).anyMatch(w -> w.contains("Linii części nie ma w tym blueprincie"));

        // The player picks the line in the dialog, which then sends nothing else.
        FactoryLayout alone = new FactoryLayout(c.layout().nodes().stream().filter(n -> n.id().startsWith("part-1/")).toList(),
                c.layout().edges().stream().filter(e -> e.id().startsWith("part-1/")).toList(), c.layout().groups().stream().filter(g -> g.id().startsWith("group/parts-line")).toList());
        ExportedBlueprint line = export(VANILLA_2, c.plan(), alone, FactoryPart.ALL, FactoryStyle.COMPACT);
        assertThat(line.copies()).isEqualTo(1);
        assertThat(line.stocks()).extracting(Stock::itemId).containsAll(PARTS);
    }

    @Test
    void optimizingTheDrawingKeepsTheLineSupplied() {
        Case c = create(VANILLA_2, twoPacks(VANILLA_2), parts(science(VANILLA_2)), FactoryStyle.COMPACT);
        LayoutBalancer balancer = new LayoutBalancer();
        LayoutCompleter completer = new LayoutCompleter(new ProductionCalculator(new DesignedPace()), new LayoutGenerator(), balancer);
        FactoryLayout optimized = new LayoutOptimizer(balancer, completer).optimize(VANILLA_2, c.plan(), c.layout()).layout();

        Map<String, Integer> before = machines(c.layout());
        Map<String, Integer> after = machines(optimized);
        // It may add furnaces and drills, but takes nothing away.
        assertThat(before).allSatisfy((id, count) -> assertThat(after.get(id)).as(id).isGreaterThanOrEqualTo(count));
        PARTS.forEach(p -> assertThat(after).as(p).containsEntry("part-1/recipe/" + p, before.get("part-1/recipe/" + p)));
        assertThat(optimized.groups()).isEqualTo(c.layout().groups());
    }

    private static Map<String, Integer> machines(FactoryLayout layout) {
        return layout.nodes().stream().filter(n -> n.id().startsWith("part-1/") && n.type() == NodeType.MACHINES).collect(Collectors.toMap(LayoutNode::id, LayoutNode::machineCount));
    }
}
