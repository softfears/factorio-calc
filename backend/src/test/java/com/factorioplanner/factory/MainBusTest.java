package com.factorioplanner.factory;

import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.factory.LayoutAnalysis.NodeState;
import com.factorioplanner.factory.LayoutAnalysis.Status;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.item.Item;
import com.factorioplanner.logistics.Bottleneck;
import com.factorioplanner.production.ProductionPlan;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.factorioplanner.support.Datasets.SPACE_AGE;
import static com.factorioplanner.support.Datasets.VANILLA_1;
import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class MainBusTest {

    private final ProductionPlan science = plan(VANILLA_2).perMinute("automation-science-pack", 60)
            .perMinute("logistic-science-pack", 60).perMinute("chemical-science-pack", 60).build();
    private final FactoryLayout bus = generate(VANILLA_2, science);

    private static FactoryLayout generate(GameDataset dataset, ProductionPlan plan) {
        return new LayoutGenerator().generate(dataset, plan, new ProductionCalculator().calculate(dataset, plan), LayoutArrangement.MAIN_BUS);
    }

    private static Set<String> itemsOnBus(FactoryLayout layout) {
        return layout.nodes().stream().filter(n -> n.type() == NodeType.BUS).map(LayoutNode::itemId).collect(Collectors.toSet());
    }

    private static NodeState node(LayoutAnalysis analysis, String id) {
        return analysis.nodes().stream().filter(n -> n.id().equals(id)).findFirst().orElseThrow();
    }

    private LayoutAnalysis analyzeWith(String id, UnaryOperator<LayoutNode> change) {
        return new LayoutAnalyzer().analyze(VANILLA_2, science, new FactoryLayout(
                bus.nodes().stream().map(n -> n.id().equals(id) ? change.apply(n) : n).toList(), bus.edges()));
    }

    @Test
    void busCarriesPlatesAndSharedIntermediates() {
        assertThat(itemsOnBus(bus)).contains("iron-plate", "copper-plate", "iron-gear-wheel", "electronic-circuit", "plastic-bar", "sulfur");
        assertThat(itemsOnBus(bus)).doesNotContain("iron-ore", "copper-ore", "copper-cable", "petroleum-gas", "crude-oil", "engine-unit");
    }

    @Test
    void cableIsMadeNextToEveryConsumer() {
        List<LayoutNode> cables = bus.nodes().stream().filter(n -> "copper-cable".equals(n.recipeId())).toList();

        assertThat(cables).hasSize(2);
        assertThat(cables).allSatisfy(c -> assertThat(bus.edges().stream().filter(e -> e.source().equals(c.id()))).hasSize(1));
    }

    @Test
    void furnacesGetOreAndFuelBeforeTheBus() {
        assertThat(itemsOnBus(bus)).contains("coal");
        assertThat(bus.edges().stream().filter(e -> e.target().equals("recipe/iron-plate")).map(LayoutEdge::source))
                .containsExactlyInAnyOrder("recipe/mine:iron-ore", "recipe/mine:coal");
    }

    @Test
    void steelIsSmeltedBeforeTheBus() {
        assertThat(itemsOnBus(bus)).contains("steel-plate");
        assertThat(bus.edges().stream().filter(e -> e.target().equals("recipe/steel-plate")).map(LayoutEdge::source))
                .containsExactlyInAnyOrder("recipe/iron-plate", "recipe/mine:coal");
    }

    @Test
    void platesUseOnlyTheBusAfterSmelting() {
        assertThat(bus.edges().stream().filter(e -> e.itemId().equals("iron-plate") && !e.target().equals("recipe/steel-plate")))
                .allMatch(e -> e.source().equals("bus/iron-plate") || e.target().equals("bus/iron-plate"));
    }

    @Test
    void allUsersOfALaneShareItsCapacity() {
        ProductionPlan large = plan(VANILLA_2).perSecond("iron-gear-wheel", 10).perSecond("pipe", 10).build();
        FactoryLayout layout = generate(VANILLA_2, large);
        LayoutNode lane = layout.nodes().stream().filter(n -> n.type() == NodeType.BUS).findFirst().orElseThrow();
        assertThat(lane.lines()).isEqualTo(2);

        // 30 plates per second are needed, one belt brings 15
        FactoryLayout narrow = new FactoryLayout(layout.nodes().stream()
                .map(n -> n == lane ? LayoutNode.bus(n.id(), n.itemId(), n.beltId(), 1) : n).toList(), layout.edges());
        LayoutAnalysis analysis = new LayoutAnalyzer().analyze(VANILLA_2, large, narrow);

        assertThat(analysis.targets()).allSatisfy(t -> assertThat(t.delivered() / t.demanded()).isCloseTo(0.5, within(1e-6)));
        assertThat(node(analysis, lane.id()).status()).isEqualTo(Status.BOTTLENECK);
        assertThat(analysis.bottlenecks()).anyMatch(b -> b.type() == Bottleneck.Type.BELT && b.elementId().equals(lane.id()));
    }

    @Test
    void laneWithoutSupplyIsReported() {
        FactoryLayout cut = new FactoryLayout(bus.nodes(), bus.edges().stream().filter(e -> !e.target().equals("bus/iron-plate")).toList());

        LayoutAnalysis analysis = new LayoutAnalyzer().analyze(VANILLA_2, science, cut);

        assertThat(node(analysis, "bus/iron-plate").status()).isEqualTo(Status.STARVED);
    }

    @Test
    void fasterBeltsWidenTheBus() {
        LayoutAnalysis analysis = analyzeWith("bus/iron-plate",
                n -> LayoutNode.bus(n.id(), n.itemId(), "express-transport-belt", n.lines()));
        LayoutAnalysis original = analyzeWith("", n -> n);

        assertThat(node(analysis, "bus/iron-plate").utilization())
                .isCloseTo(node(original, "bus/iron-plate").utilization() / 3, within(1e-6));
    }

    static Stream<GameDataset> datasets() {
        return Stream.of(SPACE_AGE, VANILLA_2, VANILLA_1);
    }

    /** Rerouting must never cost production, whatever the product. */
    @ParameterizedTest
    @MethodSource("datasets")
    void everyFactoryWithABusWorks(GameDataset dataset) {
        for (Item item : dataset.content().items()) {
            ProductionPlan single = plan(dataset).perMinute(item.id(), 10).build();
            LayoutAnalysis analysis = new LayoutAnalyzer().analyze(dataset, single, generate(dataset, single));
            assertThat(analysis.violations()).as(item.id()).isEmpty();
            assertThat(analysis.targets()).as(item.id())
                    .allSatisfy(t -> assertThat(t.delivered() / t.demanded()).isCloseTo(1, within(1e-5)));
        }
    }
}
