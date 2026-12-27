package com.factorioplanner.factory;

import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.production.ProductionPlan;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Balancing around locked values and completing missing inputs, on hand-drawn factories. */
class LayoutBalancerTest {

    private static final NodeLock COUNT = new NodeLock(null, null);

    private final ProductionPlan plan = plan(VANILLA_2).withoutFuel().build();
    private final LayoutBalancer balancer = new LayoutBalancer();
    private final LayoutCompleter completer = new LayoutCompleter(new ProductionCalculator(), new LayoutGenerator(), balancer);
    private final List<LayoutNode> nodes = new ArrayList<>();
    private final List<LayoutEdge> edges = new ArrayList<>();

    private void machines(String id, String recipe, int count, NodeLock lock) {
        nodes.add(new LayoutNode(id, NodeType.MACHINES, recipe, null, count, null, null, null, null, lock, null, 0, 0));
    }

    private void end(String id, NodeType type, String item, Double rate, NodeLock lock) {
        nodes.add(new LayoutNode(id, type, null, item, null, null, rate, null, null, lock, null, 0, 0));
    }

    private void link(String source, String target, String item) {
        edges.add(new LayoutEdge(source + ">" + target + ">" + item, source, target, item, null, 1));
    }

    private FactoryLayout layout() {
        return new FactoryLayout(nodes, edges);
    }

    private static int count(FactoryLayout layout, String id) {
        return layout.nodes().stream().filter(n -> n.id().equals(id)).findFirst().orElseThrow().machineCount();
    }

    /** Three cable assemblers feed exactly two circuit assemblers. */
    private void circuits(int circuits, NodeLock circuitLock, int cables, NodeLock cableLock) {
        machines("circuit", "electronic-circuit", circuits, circuitLock);
        machines("cable", "copper-cable", cables, cableLock);
        link("cable", "circuit", "copper-cable");
    }

    @Test
    void suppliersFollowALockedProduct() {
        circuits(20, COUNT, 1, null);

        LayoutChange change = balancer.balance(VANILLA_2, plan, layout());

        assertThat(count(change.layout(), "circuit")).isEqualTo(20);
        assertThat(count(change.layout(), "cable")).isEqualTo(30);
        assertThat(change.layout().edges().getFirst().lines()).isGreaterThan(1);
        assertThat(change.conflicts()).isEmpty();
    }

    @Test
    void productsFollowALockedSupplier() {
        circuits(1, null, 30, COUNT);

        LayoutChange change = balancer.balance(VANILLA_2, plan, layout());

        assertThat(count(change.layout(), "circuit")).isEqualTo(20);
        assertThat(count(change.layout(), "cable")).isEqualTo(30);
        assertThat(change.conflicts()).isEmpty();
    }

    @Test
    void unlockedProductKeepsItsSizeWhenAnotherOneGrows() {
        machines("gear", "iron-gear-wheel", 1, null);
        machines("belt", "transport-belt", 10, COUNT);
        machines("inserter", "inserter", 7, null);
        link("gear", "belt", "iron-gear-wheel");
        link("gear", "inserter", "iron-gear-wheel");

        LayoutChange change = balancer.balance(VANILLA_2, plan, layout());

        assertThat(count(change.layout(), "inserter")).isEqualTo(7);
        // Belt and inserter take one gear every half a second of crafting, a gear takes the same time to make.
        assertThat(count(change.layout(), "gear")).isEqualTo(17);
    }

    @Test
    void repeatingChangesNothing() {
        machines("gear", "iron-gear-wheel", 1, null);
        machines("belt", "transport-belt", 3, null);
        machines("pipe-to-ground", "pipe", 5, null);
        link("gear", "belt", "iron-gear-wheel");

        FactoryLayout once = balancer.balance(VANILLA_2, plan, layout()).layout();

        assertThat(balancer.balance(VANILLA_2, plan, once).layout()).isEqualTo(once);
        assertThat(count(once, "gear")).isEqualTo(3);
        assertThat(count(once, "pipe-to-ground")).isEqualTo(5);
    }

    @Test
    void parallelSuppliersShareTheWork() {
        machines("gear-1", "iron-gear-wheel", 1, null);
        machines("gear-2", "iron-gear-wheel", 1, null);
        machines("belt", "transport-belt", 20, COUNT);
        link("gear-1", "belt", "iron-gear-wheel");
        link("gear-2", "belt", "iron-gear-wheel");

        FactoryLayout balanced = balancer.balance(VANILLA_2, plan, layout()).layout();

        assertThat(count(balanced, "gear-1")).isEqualTo(10);
        assertThat(count(balanced, "gear-2")).isEqualTo(10);
    }

    @Test
    void lockedStreamSetsTheNumberOfMachines() {
        machines("circuit", "electronic-circuit", 1, new NodeLock("electronic-circuit", 10.0));
        machines("cable", "copper-cable", 1, null);
        link("cable", "circuit", "copper-cable");

        FactoryLayout balanced = balancer.balance(VANILLA_2, plan, layout()).layout();

        // Cables for exactly 10 circuits per second, not for all the machines that round the number up.
        double exact = 10 / new LayoutAnalyzer().analyze(VANILLA_2, plan, layout()).nodes().getFirst().fullOutputs().getFirst().perSecond();
        assertThat(count(balanced, "circuit")).isEqualTo((int) Math.ceil(exact - 1e-6));
        assertThat(count(balanced, "cable")).isEqualTo((int) Math.ceil(exact * 1.5 - 1e-6));
        LayoutAnalysis.NodeState circuit = new LayoutAnalyzer().analyze(VANILLA_2, plan, balanced).nodes().getFirst();
        assertThat(circuit.fullOutputs().getFirst().perSecond()).isGreaterThanOrEqualTo(10 - 1e-9);
    }

    @Test
    void lockedDeliveryIsUsedUpByEveryone() {
        end("ore", NodeType.SOURCE, "iron-ore", 30.0, COUNT);
        machines("plate", "iron-plate", 1, null);
        machines("gear", "iron-gear-wheel", 1, null);
        machines("pipe", "pipe", 1, null);
        link("ore", "plate", "iron-ore");
        link("plate", "gear", "iron-plate");
        link("plate", "pipe", "iron-plate");

        LayoutChange change = balancer.balance(VANILLA_2, plan, layout());
        LayoutAnalysis analysis = new LayoutAnalyzer().analyze(VANILLA_2, plan, change.layout());

        assertThat(change.conflicts()).isEmpty();
        assertThat(count(change.layout(), "gear")).isEqualTo(count(change.layout(), "pipe")).isGreaterThan(5);
        assertThat(analysis.nodes().get(1).fullOutputs().getFirst().perSecond()).isGreaterThanOrEqualTo(30 - 1e-6);
    }

    @Test
    void contradictoryLocksAreReportedAndKept() {
        circuits(20, COUNT, 3, COUNT);

        LayoutChange change = balancer.balance(VANILLA_2, plan, layout());

        assertThat(count(change.layout(), "circuit")).isEqualTo(20);
        assertThat(count(change.layout(), "cable")).isEqualTo(3);
        assertThat(change.conflicts()).isNotEmpty();
    }

    @Test
    void limitedDeliveryMakesATargetUnreachable() {
        end("ore", NodeType.SOURCE, "iron-ore", 1.0, null);
        machines("plate", "iron-plate", 1, null);
        end("target", NodeType.SINK, "iron-plate", 2.0, null);
        link("ore", "plate", "iron-ore");
        link("plate", "target", "iron-plate");

        assertThat(balancer.balance(VANILLA_2, plan, layout()).conflicts()).singleElement()
                .satisfies(c -> assertThat(c.path()).isEqualTo("target"));
    }

    @Test
    void completionBuildsTheChainDownToRawMaterials() {
        end("target", NodeType.SINK, "electronic-circuit", 2.0, null);

        LayoutChange change = completer.complete(VANILLA_2, plan, layout(), Set.of(), true);
        LayoutAnalysis analysis = new LayoutAnalyzer().analyze(VANILLA_2, plan, change.layout());

        assertThat(change.addedNodeIds()).hasSize(change.layout().nodes().size() - 1);
        assertThat(analysis.targets().getFirst().delivered()).isCloseTo(2, within(1e-6));
        assertThat(analysis.violations()).isEmpty();
        assertThat(analysis.bottlenecks()).isEmpty();
    }

    @Test
    void completionReusesAndEnlargesExistingProduction() {
        end("ore", NodeType.SOURCE, "iron-ore", null, null);
        machines("plate", "iron-plate", 1, null);
        link("ore", "plate", "iron-ore");
        machines("pipe", "pipe", 1, null);
        link("plate", "pipe", "iron-plate");
        end("gears", NodeType.SINK, "iron-gear-wheel", 5.0, null);

        LayoutChange reused = completer.complete(VANILLA_2, plan, layout(), Set.of("gears"), true);
        LayoutChange separate = completer.complete(VANILLA_2, plan, layout(), Set.of("gears"), false);

        assertThat(reused.addedNodeIds()).containsExactly("chain-1/recipe/iron-gear-wheel");
        assertThat(count(reused.layout(), "plate")).isGreaterThan(10);
        assertThat(count(reused.layout(), "pipe")).isEqualTo(1);
        assertThat(separate.addedNodeIds()).contains("chain-1/recipe/iron-plate");
        assertThat(count(separate.layout(), "plate")).isEqualTo(1);
    }

    @Test
    void completionSuppliesOneItemToSeveralElements() {
        machines("belt", "transport-belt", 4, null);
        machines("inserter", "inserter", 2, null);

        FactoryLayout completed = completer.complete(VANILLA_2, plan, layout(), Set.of(), false).layout();

        assertThat(completed.edges()).filteredOn(e -> e.itemId().equals("iron-gear-wheel"))
                .extracting(LayoutEdge::target).containsExactlyInAnyOrder("belt", "inserter");
    }

    @Test
    void balancedChainOfAComplexProductStillReachesItsTarget() {
        ProductionPlan science = plan(VANILLA_2).perMinute("chemical-science-pack", 60).build();
        FactoryLayout drawn = new LayoutGenerator().generate(VANILLA_2, science, new ProductionCalculator().calculate(VANILLA_2, science));
        FactoryLayout shrunk = new FactoryLayout(drawn.nodes().stream()
                .map(n -> n.machineCount() == null ? n : n.withMachineCount(1)).toList(), drawn.edges());

        LayoutChange change = balancer.balance(VANILLA_2, science, shrunk);
        LayoutAnalysis analysis = new LayoutAnalyzer().analyze(VANILLA_2, science, change.layout());

        assertThat(change.conflicts()).isEmpty();
        assertThat(analysis.targets().getFirst().delivered()).isCloseTo(1, within(1e-6));
    }
}
