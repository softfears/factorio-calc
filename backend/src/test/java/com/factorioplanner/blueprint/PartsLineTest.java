package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.blueprint.BlueprintExporter.Stock;
import com.factorioplanner.calculation.ProcessFactory;
import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.construction.Area;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.ConstructedFactory.Edge;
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
import com.factorioplanner.production.LaboratoryPlace;
import com.factorioplanner.production.LogisticsSettings;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.PowerSettings;
import com.factorioplanner.production.ProductionTarget;
import com.factorioplanner.production.RobotNetwork;
import com.factorioplanner.production.Smelting;
import com.factorioplanner.simulation.GameSimulation;
import com.factorioplanner.support.Plans;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.Arrays;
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
        return create(dataset, factory, List.of(line), style);
    }

    /** @param sections of the line, each with furnaces of its own */
    private static Case create(GameDataset dataset, Plans factory, List<Plans> sections, FactoryStyle style) {
        ProductionPlan main = factory.build();
        FactoryLayout drawn = drawn(dataset, main, style == FactoryStyle.MAIN_BUS ? LayoutArrangement.MAIN_BUS : LayoutArrangement.CHAIN);
        List<ProductionTarget> parts = new ArrayList<>();
        List<LayoutNode> nodes = new ArrayList<>();
        List<LayoutEdge> edges = new ArrayList<>();
        for (int i = 0; i < sections.size(); i++) {
            ProductionPlan plan = sections.get(i).build();
            FactoryLayout own = drawn(dataset, plan, LayoutArrangement.CHAIN);
            String prefix = i == 0 ? "" : "section-" + i + "/";
            parts.addAll(plan.targets());
            own.nodes().forEach(n -> nodes.add(new LayoutNode(prefix + n.id(), n.type(), n.recipeId(), n.itemId(), n.machineCount(), n.setup(), n.ratePerSecond(), n.x(), n.y())));
            own.edges().forEach(e -> edges.add(new LayoutEdge(prefix + e.id(), prefix + e.source(), prefix + e.target(), e.itemId(), e.beltId(), e.lines())));
        }
        FactoryLayout own = new FactoryLayout(nodes, edges, List.of());
        // The plan has one target for an item, also when both make it.
        Set<String> made = parts.stream().map(ProductionTarget::itemId).collect(Collectors.toSet());
        List<ProductionTarget> targets = Stream.concat(main.targets().stream().filter(t -> !made.contains(t.itemId())), parts.stream()).toList();
        return new Case(main.withTargets(targets), both(drawn, own), drawn, own);
    }

    private static List<Plans> sections(GameDataset dataset, String[]... kinds) {
        return Arrays.stream(kinds).map(kind -> {
            Plans plan = science(dataset);
            Arrays.stream(kind).forEach(p -> plan.nonstop(p, 1500));
            return plan;
        }).toList();
    }

    private static List<Plans> smallSections() {
        return sections(VANILLA_2, new String[]{"transport-belt"}, new String[]{"pipe"}, new String[]{"inserter", "burner-inserter"});
    }

    private static FactoryLayout alone(FactoryLayout layout) {
        return new FactoryLayout(layout.nodes().stream().filter(n -> n.id().startsWith("part-1/")).toList(),
                layout.edges().stream().filter(e -> e.id().startsWith("part-1/")).toList(), layout.groups().stream().filter(g -> g.id().startsWith("group/parts-line")).toList());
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

    /** Every kind of parts has a place of its own, and yet it is one block. */
    @Test
    void sectionsFormOneBlockAndAllOfThemWork() {
        Case c = create(VANILLA_2, twoPacks(VANILLA_2), smallSections(), FactoryStyle.COMPACT);
        ExportedBlueprint exported = export(VANILLA_2, c.plan(), alone(c.layout()), FactoryPart.ALL, FactoryStyle.COMPACT);

        assertThat(exported.copies()).isEqualTo(1);
        assertThat(exported.warnings()).isEmpty();
        assertThat(exported.ports()).allMatch(Port::isInput);
        assertThat(exported.stocks()).extracting(Stock::itemId).containsOnly("transport-belt", "pipe", "inserter", "burner-inserter");
        GameSimulation game = game(VANILLA_2, c.plan(), exported);
        game.emptyChests();
        game.run(1200, 300);
        for (String part : List.of("transport-belt", "pipe", "inserter")) {
            assertThat(busy(VANILLA_2, c.plan(), c.line(), game.crafts(300), part)).as(part).isGreaterThan(0.95);
        }
    }

    @ParameterizedTest
    @CsvSource({"LEFT, VERTICAL, COMPACT", "RIGHT, VERTICAL, COMPACT", "TOP, VERTICAL, COMPACT", "BOTTOM, VERTICAL, COMPACT", "LEFT, HORIZONTAL, MAIN_BUS",
            "RIGHT, HORIZONTAL, MAIN_BUS", "TOP, HORIZONTAL, MAIN_BUS", "BOTTOM, HORIZONTAL, MAIN_BUS", "BOTTOM, VERTICAL, MAIN_BUS"})
    void standsAtTheChosenSide(LaboratoryPlace.Side side, BusDirection direction, FactoryStyle style) {
        Plans factory = twoPacks(VANILLA_2).logistics(new LogisticsSettings(null, null, null, null, null, null, null, direction, "fast-inserter")).lineAt(side);
        Case c = create(VANILLA_2, factory, smallSections(), style);
        ExportedBlueprint exported = export(VANILLA_2, c.plan(), c.layout(), FactoryPart.ALL, style);

        Set<String> groups = exported.content().machines().stream().filter(m -> m.recipeId() != null && m.recipeId().endsWith("science-pack"))
                .map(BlueprintContent.MachineGroup::id).collect(Collectors.toSet());
        List<BlueprintContent.DrawnEntity> packs = exported.content().drawing().stream().filter(e -> groups.contains(e.groupId())).toList();
        assertThat(packs).isNotEmpty();
        assertThat(exported.stocks()).isNotEmpty().allSatisfy(chest -> assertThat(packs).allMatch(pack -> switch (side) {
            case LEFT -> chest.x() < pack.x();
            case RIGHT -> chest.x() > pack.x();
            case TOP -> chest.y() < pack.y();
            case BOTTOM -> chest.y() > pack.y();
        }));
        if (direction == BusDirection.HORIZONTAL) {
            assertThat(exported.ports()).filteredOn(Port::isInput).isNotEmpty().allMatch(p -> p.edge() == Edge.WEST);
        }
        GameSimulation game = game(VANILLA_2, c.plan(), exported);
        assertThat(game.brokenConnections()).isEmpty();
    }

    @Test
    void manyPartsFormALandscapeBlockBelowAHorizontalBus() {
        List<String> kinds = List.of("transport-belt", "underground-belt", "splitter", "fast-transport-belt",
                "fast-underground-belt", "fast-splitter", "pipe", "pipe-to-ground", "inserter", "fast-inserter",
                "long-handed-inserter", "assembling-machine-1", "assembling-machine-2", "medium-electric-pole",
                "big-electric-pole", "electric-furnace");
        List<Plans> sections = kinds.stream().map(p -> science(VANILLA_2).nonstop(p, 1500)).toList();
        Plans factory = twoPacks(VANILLA_2).logistics(new LogisticsSettings(null, null, null, null, null, null, null,
                BusDirection.HORIZONTAL, "fast-inserter")).lineAt(LaboratoryPlace.Side.BOTTOM);
        Case c = create(VANILLA_2, factory, sections, FactoryStyle.MAIN_BUS);
        ExportedBlueprint standalone = export(VANILLA_2, c.plan(), alone(c.layout()), FactoryPart.ALL, FactoryStyle.MAIN_BUS);
        assertThat(standalone.stocks()).extracting(Stock::itemId).containsAll(kinds);
        assertThat(standalone.content().width()).as("parts line width").isGreaterThanOrEqualTo((int) (1.2 * standalone.content().height()));
        assertThat(standalone.ports()).allMatch(p -> p.isInput() && p.edge() == Edge.WEST);

        ExportedBlueprint exported = export(VANILLA_2, c.plan(), c.layout(), FactoryPart.ALL, FactoryStyle.MAIN_BUS);
        assertThat(exported.stocks()).extracting(Stock::itemId).containsAll(kinds);
        assertThat(exported.ports()).filteredOn(Port::isInput).allMatch(p -> p.edge() == Edge.WEST);
        int width = exported.stocks().stream().mapToInt(Stock::x).max().orElseThrow() - exported.stocks().stream().mapToInt(Stock::x).min().orElseThrow();
        int height = exported.stocks().stream().mapToInt(Stock::y).max().orElseThrow() - exported.stocks().stream().mapToInt(Stock::y).min().orElseThrow();
        assertThat(width).as("parts storage spread horizontally").isGreaterThan(height);
        GameSimulation game = game(VANILLA_2, c.plan(), exported);
        game.emptyChests();
        Map<String, Double> made = game.run(2400, 300);
        assertThat(made.get("automation-science-pack")).isGreaterThan(0.49);
        assertThat(game.idleMachines()).isEmpty();
        for (String part : kinds) {
            assertThat(busy(VANILLA_2, c.plan(), c.line(), game.crafts(300), part)).as(part).isGreaterThan(0.5);
        }
    }

    @Test
    void allSectionsReceiveMaterialsFromTheWestByDefault() {
        Plans factory = twoPacks(VANILLA_2).logistics(new LogisticsSettings(null, null, null, null, null, null, null, BusDirection.HORIZONTAL, "fast-inserter"));
        Case c = create(VANILLA_2, factory, smallSections(), FactoryStyle.MAIN_BUS);
        ExportedBlueprint exported = export(VANILLA_2, c.plan(), c.layout(), FactoryPart.ALL, FactoryStyle.MAIN_BUS);
        assertThat(exported.ports()).filteredOn(Port::isInput).isNotEmpty().allMatch(p -> p.edge() == Edge.WEST);
        GameSimulation game = game(VANILLA_2, c.plan(), exported);
        game.emptyChests();
        var made = game.run(1200, 300);
        assertThat(made.get("automation-science-pack")).isGreaterThan(0.49);
        for (String part : List.of("transport-belt", "pipe", "inserter")) {
            assertThat(busy(VANILLA_2, c.plan(), c.line(), game.crafts(300), part)).as(part).isGreaterThan(0.95);
        }
        var standalone = export(VANILLA_2, c.plan(), alone(c.layout()), FactoryPart.ALL, FactoryStyle.MAIN_BUS);
        assertThat(standalone.ports()).filteredOn(Port::isInput).isNotEmpty().allMatch(p -> p.edge() == Edge.WEST);
    }

    @Test
    void partsScienceAndNuclearDistrictShareTheWestFacingIntakes() {
        Plans factory = twoPacks(VANILLA_2).poweredBy(new PowerSettings("nuclear", null, true, 800.0, true, true))
                .logistics(new LogisticsSettings(null, null, null, null, null, null, null, BusDirection.HORIZONTAL, "fast-inserter"));
        Case c = create(VANILLA_2, factory, smallSections(), FactoryStyle.MAIN_BUS);
        var exported = ExportedGames.exporter().export(VANILLA_2, c.plan(), c.layout(), "Integrated", PoleChoice.DEFAULT,
                FactoryPart.ALL, FactoryStyle.MAIN_BUS, true);
        assertThat(exported.stocks()).extracting(Stock::itemId).contains("transport-belt", "pipe", "inserter", "burner-inserter");
        assertThat(exported.content().drawing()).filteredOn(e -> e.name().equals("nuclear-reactor")).hasSize(8);
        assertThat(exported.ports()).filteredOn(Port::isInput).allMatch(p -> p.edge() == Edge.WEST);
        assertThat(exported.ports()).noneMatch(p -> p.itemId().equals("uranium-fuel-cell") || p.itemId().equals("depleted-uranium-fuel-cell"));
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
        assertThat(exported.ports()).filteredOn(Port::isInput).isNotEmpty().allMatch(p -> p.edge() == Edge.WEST);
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
        FactoryLayout alone = alone(c.layout());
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

    /** Missing plates come from new furnaces of the line, although the bus has the same plates. */
    @ParameterizedTest
    @EnumSource(LayoutArrangement.class)
    void theLineNeverTakesPlatesOfTheFactory(LayoutArrangement arrangement) {
        Case c = create(VANILLA_2, twoPacks(VANILLA_2), science(VANILLA_2).nonstop("pipe", 100),
                arrangement == LayoutArrangement.MAIN_BUS ? FactoryStyle.MAIN_BUS : FactoryStyle.COMPACT);
        FactoryLayout broken = new FactoryLayout(c.layout().nodes().stream().filter(n -> !n.id().equals("part-1/recipe/iron-plate")).toList(),
                c.layout().edges().stream().filter(e -> !e.source().equals("part-1/recipe/iron-plate") && !e.target().equals("part-1/recipe/iron-plate")).toList(),
                c.layout().groups());
        assertThat(broken.nodes()).hasSizeLessThan(c.layout().nodes().size());
        FactoryLayout repaired = new LayoutCompleter(new ProductionCalculator(new DesignedPace()), new LayoutGenerator(), new LayoutBalancer())
                .complete(VANILLA_2, c.plan(), broken, Set.of(), true).layout();

        assertThat(repaired.partsLine()).doesNotContainAnyElementsOf(c.factory().nodes().stream().map(LayoutNode::id).toList());
        assertThat(repaired.nodes()).filteredOn(n -> repaired.partsLine().contains(n.id())).extracting(LayoutNode::recipeId).contains("iron-plate");
    }

    /** A factory of parts for a given stock is a block of its own too, also when the main factory has all its furnaces at one side. */
    @Test
    void aStockOfPartsHasItsOwnFurnacesBesideABusWithACentre() {
        Plans parts = science(VANILLA_2).stocked("transport-belt", 60, 200).stocked("pipe", 60, 200);
        Case c = create(VANILLA_2, twoPacks(VANILLA_2).smelting(Smelting.CENTRE_WEST).lineAt(LaboratoryPlace.Side.RIGHT), parts, FactoryStyle.MAIN_BUS);
        List<LayoutGroup> groups = c.layout().groups().stream().map(g -> new LayoutGroup(g.id().replace("parts-line-", "parts-line-stock-"), g.name(), g.nodeIds())).toList();
        FactoryLayout layout = new FactoryLayout(c.layout().nodes(), c.layout().edges(), groups);
        assertThat(layout.partsLine()).isNotEmpty();
        assertThat(layout.nonstopPartsLine()).isEmpty();

        ExportedBlueprint exported = export(VANILLA_2, c.plan(), layout, FactoryPart.WITHOUT_SMELTING, FactoryStyle.MAIN_BUS);
        assertThat(exported.ports()).filteredOn(Port::isInput).extracting(Port::itemId).contains("iron-ore", "iron-plate");
        GameSimulation game = game(VANILLA_2, c.plan(), export(VANILLA_2, c.plan(), layout, FactoryPart.ALL, FactoryStyle.MAIN_BUS));
        game.emptyChests();
        game.run(1500, 300);
        assertThat(game.crafts(300).getOrDefault("pipe", 0.0)).isGreaterThan(0.95);
    }

    private static Map<String, Integer> machines(FactoryLayout layout) {
        return layout.nodes().stream().filter(n -> n.id().startsWith("part-1/") && n.type() == NodeType.MACHINES).collect(Collectors.toMap(LayoutNode::id, LayoutNode::machineCount));
    }
}
