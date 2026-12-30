package com.factorioplanner.factory;

import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.common.Violation;
import com.factorioplanner.factory.LayoutAnalysis.NodeState;
import com.factorioplanner.factory.LayoutAnalysis.Status;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.item.Item;
import com.factorioplanner.logistics.Bottleneck;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.production.ModuleSelection;
import com.factorioplanner.production.ProductionPlan;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import static com.factorioplanner.support.Datasets.SPACE_AGE;
import static com.factorioplanner.support.Datasets.VANILLA_1;
import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class LayoutAnalyzerTest {

    private static final String CIRCUITS = "recipe/electronic-circuit";
    private static final String CABLES = "recipe/copper-cable";

    private final ProductionPlan plan = plan(VANILLA_2).perMinute("electronic-circuit", 60).build();
    private final FactoryLayout generated = generate(VANILLA_2, plan);

    private static FactoryLayout generate(GameDataset dataset, ProductionPlan plan) {
        return new LayoutGenerator().generate(dataset, plan, new ProductionCalculator().calculate(dataset, plan));
    }

    private LayoutAnalysis analyze(FactoryLayout layout) {
        return new LayoutAnalyzer().analyze(VANILLA_2, plan, layout);
    }

    private static NodeState node(LayoutAnalysis analysis, String id) {
        return analysis.nodes().stream().filter(n -> n.id().equals(id)).findFirst().orElseThrow();
    }

    private FactoryLayout changeNode(String id, UnaryOperator<LayoutNode> change) {
        return new FactoryLayout(generated.nodes().stream().map(n -> n.id().equals(id) ? change.apply(n) : n).toList(), generated.edges());
    }

    private FactoryLayout withoutEdges(Predicate<LayoutEdge> removed) {
        return new FactoryLayout(generated.nodes(), generated.edges().stream().filter(removed.negate()).toList());
    }

    private static LayoutNode withCount(LayoutNode n, int count) {
        return new LayoutNode(n.id(), n.type(), n.recipeId(), n.itemId(), count, n.setup(), n.ratePerSecond(), n.x(), n.y());
    }

    @Test
    void generatedFactoryReachesItsTarget() {
        LayoutAnalysis analysis = analyze(generated);

        assertThat(analysis.targets()).singleElement().satisfies(t -> assertThat(t.delivered()).isCloseTo(1, within(1e-6)));
        assertThat(analysis.bottlenecks()).isEmpty();
        assertThat(analysis.violations()).isEmpty();
        assertThat(node(analysis, "recipe/iron-plate").utilization()).isCloseTo(0.8, within(1e-6));
    }

    /** Drawings do not name the machine, so four modules drawn for a biochamber must not land in an assembling machine. */
    @Test
    void olderDrawingWithABiochamberOnNauvisStillWorks() {
        ProductionPlan seeds = plan(SPACE_AGE).on("nauvis").perMinute("tree-seed", 60).build();
        FactoryLayout drawn = generate(SPACE_AGE, seeds);
        MachineSetup modules = new MachineSetup(null, null, List.of(new ModuleSelection("speed-module", null, 4)), null);
        FactoryLayout older = new FactoryLayout(drawn.nodes().stream().map(n -> "tree-seed".equals(n.recipeId())
                ? new LayoutNode(n.id(), n.type(), n.recipeId(), n.itemId(), 1, modules, n.ratePerSecond(), n.x(), n.y()) : n).toList(), drawn.edges());
        assertThat(node(new LayoutAnalyzer().analyze(SPACE_AGE, seeds, older), "recipe/tree-seed").machineId()).isEqualTo("biochamber");
    }

    @Test
    void missingMachinesLimitTheWholeFactory() {
        // 3 of the 4.8 furnaces needed
        LayoutAnalysis analysis = analyze(changeNode("recipe/copper-plate", n -> withCount(n, 3)));

        assertThat(analysis.targets().getFirst().delivered()).isCloseTo(3 / 4.8, within(1e-6));
        assertThat(node(analysis, "recipe/copper-plate").status()).isEqualTo(Status.BOTTLENECK);
        assertThat(node(analysis, "recipe/iron-plate").status()).isEqualTo(Status.OK);
        assertThat(analysis.bottlenecks()).anyMatch(b -> b.type() == Bottleneck.Type.MACHINE && b.elementId().equals("recipe/copper-plate"));
    }

    @Test
    void missingConnectionStarvesTheConsumer() {
        LayoutAnalysis analysis = analyze(withoutEdges(e -> e.source().equals(CABLES)));

        assertThat(node(analysis, CIRCUITS).status()).isEqualTo(Status.STARVED);
        assertThat(node(analysis, CABLES).status()).isEqualTo(Status.OK);
        assertThat(analysis.targets().getFirst().delivered()).isZero();
    }

    @Test
    void openEndWorksAtFullSpeed() {
        FactoryLayout open = withoutEdges(e -> e.source().equals(CIRCUITS));
        LayoutAnalysis analysis = analyze(open);

        assertThat(node(analysis, CIRCUITS).status()).isEqualTo(Status.OK);
        assertThat(node(analysis, CIRCUITS).utilization()).isGreaterThan(0.5);
        assertThat(analysis.bottlenecks()).anyMatch(b -> b.type() == Bottleneck.Type.BLOCKED_OUTPUT
                && b.severity() == Bottleneck.Severity.INFO && b.elementId().equals(CIRCUITS));
    }

    @Test
    void openEndGetsOnlyWhatTheTargetsLeave() {
        LayoutNode extra = new LayoutNode("extra", NodeType.MACHINES, "copper-cable", null, 50, null, null, 0, 0);
        FactoryLayout shared = new FactoryLayout(Stream.concat(changeNode("recipe/mine:copper-ore", n -> withCount(n, 5)).nodes().stream(),
                Stream.of(extra)).toList(),
                Stream.concat(generated.edges().stream(),
                        Stream.of(new LayoutEdge("branch", "recipe/copper-plate", "extra", "copper-plate", null, 5))).toList());
        LayoutAnalysis analysis = analyze(shared);

        assertThat(analysis.targets().getFirst().delivered()).isCloseTo(1, within(1e-4));
        assertThat(node(analysis, "extra").utilization()).isGreaterThan(0).isLessThan(0.5);
    }

    @Test
    void connectionAgainstTheRecipeIsRejectedAndCarriesNothing() {
        LayoutEdge wrong = new LayoutEdge("wrong", "recipe/iron-plate", CABLES, "iron-plate", null, 1);
        LayoutAnalysis analysis = analyze(new FactoryLayout(generated.nodes(),
                Stream.concat(generated.edges().stream(), Stream.of(wrong)).toList()));

        assertThat(analysis.violations()).extracting(Violation::path).containsExactly("wrong");
        assertThat(analysis.edges()).extracting(LayoutAnalysis.EdgeState::id).doesNotContain("wrong");
        assertThat(analysis.targets().getFirst().delivered()).isCloseTo(1, within(1e-6));
    }

    @Test
    void fullBeltIsABottleneck() {
        ProductionPlan large = plan(VANILLA_2).perSecond("iron-plate", 30).build();
        FactoryLayout layout = generate(VANILLA_2, large);
        FactoryLayout oneLine = new FactoryLayout(layout.nodes(), layout.edges().stream()
                .map(e -> new LayoutEdge(e.id(), e.source(), e.target(), e.itemId(), e.beltId(), 1)).toList());

        LayoutAnalysis analysis = new LayoutAnalyzer().analyze(VANILLA_2, large, oneLine);

        assertThat(analysis.targets().getFirst().delivered()).isCloseTo(15, within(1e-6));
        assertThat(analysis.bottlenecks()).extracting(Bottleneck::type).contains(Bottleneck.Type.BELT);
    }

    @Test
    void byProductWithoutOutletStopsTheRefinery() {
        ProductionPlan oil = plan(VANILLA_2).perSecond("petroleum-gas", 55).conversion().build();
        FactoryLayout layout = generate(VANILLA_2, oil);
        assertThat(new LayoutAnalyzer().analyze(VANILLA_2, oil, layout).targets().getFirst().delivered()).isCloseTo(55, within(1e-6));

        FactoryLayout blocked = new FactoryLayout(layout.nodes(),
                layout.edges().stream().filter(e -> !e.itemId().equals("heavy-oil")).toList());
        LayoutAnalysis analysis = new LayoutAnalyzer().analyze(VANILLA_2, oil, blocked);

        assertThat(analysis.targets().getFirst().delivered()).isZero();
        assertThat(node(analysis, "recipe/advanced-oil-processing").status()).isEqualTo(Status.BLOCKED);
    }

    @Test
    void shortageIsSharedFairlyBetweenTargets() {
        ProductionPlan two = plan(VANILLA_2).perSecond("iron-gear-wheel", 1).perSecond("iron-stick", 10).imported("iron-plate").build();
        FactoryLayout layout = generate(VANILLA_2, two);
        // both need 7 plates per second, only 3.5 arrive
        FactoryLayout limited = new FactoryLayout(layout.nodes().stream().map(n -> n.type() != NodeType.SOURCE ? n
                : new LayoutNode(n.id(), n.type(), null, n.itemId(), null, null, 3.5, 0, 0)).toList(), layout.edges());

        assertThat(new LayoutAnalyzer().analyze(VANILLA_2, two, limited).targets())
                .allSatisfy(t -> assertThat(t.delivered() / t.demanded()).isCloseTo(0.5, within(1e-6)));
    }

    @Test
    void equipmentOfANodeOverridesThePlan() {
        LayoutAnalysis analysis = analyze(changeNode(CIRCUITS, n -> new LayoutNode(n.id(), n.type(), n.recipeId(), null, 1,
                new MachineSetup("assembling-machine-3", null, null, null), null, 0, 0)));

        assertThat(node(analysis, CIRCUITS).machineId()).isEqualTo("assembling-machine-3");
        assertThat(node(analysis, CIRCUITS).utilization()).isCloseTo(0.4, within(1e-6));
    }

    @Test
    void analysisTellsWhichEquipmentApplies() {
        var setup = node(analyze(generated), CIRCUITS).setup();

        assertThat(setup.machineId()).isEqualTo("assembling-machine-2");
        assertThat(setup.modules()).isEmpty();
        assertThat(node(analyze(generated), "target/electronic-circuit").setup()).isNull();
    }

    @Test
    void unknownRecipeIsAnError() {
        assertThatThrownBy(() -> analyze(changeNode(CIRCUITS, n ->
                new LayoutNode(n.id(), n.type(), "nothing", null, 1, null, null, 0, 0)))).isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void emptyLayoutIsValid() {
        assertThat(analyze(new FactoryLayout(List.of(), List.of())).machines()).isZero();
    }

    static Stream<GameDataset> datasets() {
        return Stream.of(SPACE_AGE, VANILLA_2, VANILLA_1);
    }

    /** Two independent models, the planner and the flow simulation, must agree on every product. */
    @ParameterizedTest
    @MethodSource("datasets")
    void everyGeneratedFactoryWorks(GameDataset dataset) {
        for (Item item : dataset.content().items()) {
            ProductionPlan single = plan(dataset).perMinute(item.id(), 10).build();
            LayoutAnalysis analysis = new LayoutAnalyzer().analyze(dataset, single, generate(dataset, single));
            assertThat(analysis.violations()).as(item.id()).isEmpty();
            assertThat(analysis.targets()).as(item.id())
                    .allSatisfy(t -> assertThat(t.delivered() / t.demanded()).isCloseTo(1, within(1e-5)));
        }
    }
}
