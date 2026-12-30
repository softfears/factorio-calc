package com.factorioplanner.factory;

import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.factory.LayoutAnalysis.NodeState;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.PowerSettings;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.support.Plans;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static com.factorioplanner.support.Datasets.SPACE_AGE;
import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;

/** After optimising, no machine waits for an ingredient even when all of them work without a break, or four times as much as they have to. */
class LayoutOptimizerTest {

    private static final NodeLock COUNT = new NodeLock(null, null);

    private final ProductionCalculator calculator = new ProductionCalculator();
    private final LayoutGenerator generator = new LayoutGenerator();
    private final LayoutBalancer balancer = new LayoutBalancer();
    private final LayoutOptimizer optimizer =
            new LayoutOptimizer(balancer, new LayoutCompleter(calculator, generator, balancer));

    private static LayoutNode machines(String id, String recipe, int count, NodeLock lock) {
        return new LayoutNode(id, NodeType.MACHINES, recipe, null, count, null, null, null, null, lock, null, 0, 0);
    }

    private static LayoutNode end(String id, NodeType type, String item, Double rate) {
        return new LayoutNode(id, type, null, item, null, null, rate, 0, 0);
    }

    private static LayoutEdge link(String source, String target, String item) {
        return new LayoutEdge(source + ">" + target + ">" + item, source, target, item, null, 1);
    }

    private static int count(FactoryLayout layout, String id) {
        return layout.nodes().stream().filter(n -> n.id().equals(id)).findFirst().orElseThrow().machineCount();
    }

    private static LayoutAnalysis analyze(GameDataset dataset, ProductionPlan plan, FactoryLayout layout) {
        return new LayoutAnalyzer().analyze(dataset, plan, layout);
    }

    /**
     * Items that placed machines use faster than placed machines make them, unless they are delivered as well. Machines that
     * work less than a quarter of the time are not expected to use more than four times as much as now.
     */
    private static Set<String> shortages(LayoutAnalysis analysis, FactoryLayout layout) {
        Map<String, Double> made = new HashMap<>();
        Map<String, Double> used = new HashMap<>();
        for (NodeState state : analysis.nodes()) {
            if (state.machineId() != null) {
                state.fullOutputs().forEach(a -> made.merge(a.itemId(), a.perSecond(), Double::sum));
                state.fullInputs().forEach(a -> used.merge(a.itemId(), a.perSecond() * Math.min(1, 4 * state.utilization()), Double::sum));
            }
        }
        Set<String> shortages = new HashSet<>();
        used.forEach((item, amount) -> {
            boolean isDelivered = layout.nodes().stream().anyMatch(n -> n.type() == NodeType.SOURCE && n.itemId().equals(item));
            if (made.containsKey(item) && !isDelivered && made.get(item) < amount * (1 - 1e-3)) {
                shortages.add(item);
            }
        });
        return shortages;
    }

    @ParameterizedTest
    @CsvSource({
            "nauvis, , automation-science-pack logistic-science-pack",
            "nauvis, steam, automation-science-pack logistic-science-pack military-science-pack chemical-science-pack production-science-pack utility-science-pack",
            "nauvis, nuclear, chemical-science-pack",
            "nauvis, solar, utility-science-pack",
            "vulcanus, , metallurgic-science-pack",
            "fulgora, lightning-collector, electromagnetic-science-pack",
            "gleba, heating-tower, agricultural-science-pack",
            "aquilo, fusion, cryogenic-science-pack",
            "shattered-planet, , promethium-science-pack"})
    void everyMachineOfAGeneratedFactoryCanWorkWithoutABreak(String planet, String power, String packs) {
        Plans goals = plan(SPACE_AGE).on(planet);
        Stream.of(packs.split(" ")).forEach(pack -> goals.perMinute(pack, 45));
        ProductionPlan plan = (power == null ? goals : goals.poweredBy(PowerSettings.of(power))).build();
        for (LayoutArrangement arrangement : LayoutArrangement.values()) {
            FactoryLayout drawn = generator.generate(SPACE_AGE, plan, calculator.calculate(SPACE_AGE, plan), arrangement);

            LayoutChange change = optimizer.optimize(SPACE_AGE, plan, drawn);
            LayoutAnalysis analysis = analyze(SPACE_AGE, plan, change.layout());

            assertThat(shortages(analysis, change.layout())).as(arrangement.name()).isEmpty();
            assertThat(change.conflicts()).isEmpty();
            assertThat(change.addedNodeIds()).isEmpty();
            assertThat(analysis.targets()).allSatisfy(t -> assertThat(t.delivered()).isGreaterThan(t.demanded() * 0.999));
            assertThat(optimizer.optimize(SPACE_AGE, plan, change.layout()).layout()).isEqualTo(change.layout());
            if (power != null) {
                assertThat(analysis.generatedWatts()).isGreaterThan(analysis.peakElectricWatts() * 0.999);
            }
        }
    }

    /** One assembling machine makes fuel for fifty reactors. Kept busy, it alone took 129 centrifuges and 430 drills. */
    @ParameterizedTest
    @CsvSource({"nuclear, 60, automation-science-pack", ", 1, tank", ", 5, assembling-machine-3"})
    void barelyUsedMachinesAreNotKeptBusy(String power, double perMinute, String item) {
        Plans goal = plan(SPACE_AGE).on("nauvis").perMinute(item, perMinute);
        ProductionPlan plan = (power == null ? goal : goal.poweredBy(PowerSettings.of(power))).build();
        FactoryLayout smallest = balancer.balance(SPACE_AGE, plan, generator.generate(SPACE_AGE, plan, calculator.calculate(SPACE_AGE, plan))).layout();

        FactoryLayout optimized = optimizer.optimize(SPACE_AGE, plan, smallest).layout();

        assertThat(analyze(SPACE_AGE, plan, optimized).targets()).allSatisfy(t -> assertThat(t.delivered()).isGreaterThan(t.demanded() * 0.999));
        smallest.nodes().stream().filter(n -> n.machineCount() != null).forEach(n ->
                assertThat(count(optimized, n.id())).as(n.id()).isLessThanOrEqualTo(4 * n.machineCount() + 1));
    }

    @Test
    void roundedUpUsersGetMoreSuppliersAndBelts() {
        ProductionPlan plan = plan(VANILLA_2).withoutFuel().build();
        // Balancing takes 15 cable assemblers for the 10 circuit assemblers and leaves it at that.
        FactoryLayout drawn = new FactoryLayout(
                List.of(machines("cable", "copper-cable", 1, null), machines("circuit", "electronic-circuit", 11, null),
                        end("copper", NodeType.SOURCE, "copper-plate", null), end("iron", NodeType.SOURCE, "iron-plate", null)),
                List.of(link("cable", "circuit", "copper-cable"), link("copper", "cable", "copper-plate"),
                        link("iron", "circuit", "iron-plate")));

        FactoryLayout optimized = optimizer.optimize(VANILLA_2, plan, drawn).layout();

        assertThat(count(optimized, "circuit")).isEqualTo(11);
        assertThat(count(optimized, "cable")).isEqualTo(17);
        assertThat(optimized.edges().getFirst().lines()).isGreaterThan(1);
    }

    @Test
    void missingIngredientsAreBuiltToo() {
        ProductionPlan plan = plan(VANILLA_2).withoutFuel().build();
        FactoryLayout drawn = new FactoryLayout(List.of(machines("circuit", "electronic-circuit", 4, COUNT)), List.of());

        LayoutChange change = optimizer.optimize(VANILLA_2, plan, drawn);
        LayoutAnalysis analysis = analyze(VANILLA_2, plan, change.layout());

        assertThat(change.addedNodeIds()).hasSize(change.layout().nodes().size() - 1);
        assertThat(count(change.layout(), "circuit")).isEqualTo(4);
        assertThat(shortages(analysis, change.layout())).isEmpty();
        assertThat(analysis.nodes().getFirst().utilization()).isGreaterThan(0.999);
    }

    @Test
    void lockedSupplierStaysAndIsNamed() {
        ProductionPlan plan = plan(VANILLA_2).withoutFuel().build();
        FactoryLayout drawn = new FactoryLayout(
                List.of(machines("cable", "copper-cable", 1, COUNT), machines("circuit", "electronic-circuit", 1, null),
                        end("copper", NodeType.SOURCE, "copper-plate", null), end("iron", NodeType.SOURCE, "iron-plate", null)),
                List.of(link("cable", "circuit", "copper-cable"), link("copper", "cable", "copper-plate"),
                        link("iron", "circuit", "iron-plate")));

        LayoutChange change = optimizer.optimize(VANILLA_2, plan, drawn);

        assertThat(count(change.layout(), "cable")).isEqualTo(1);
        assertThat(change.conflicts()).singleElement().satisfies(c -> {
            assertThat(c.path()).isEqualTo("circuit");
            assertThat(c.message()).contains("Copper cable");
        });
    }

    /** Pulling down what already stands in the game would be work for nothing. */
    @Test
    void builtMachinesAreNotTakenAway() {
        ProductionPlan plan = plan(SPACE_AGE).on("nauvis").perMinute("automation-science-pack", 45).build();
        FactoryLayout generated = generator.generate(SPACE_AGE, plan, calculator.calculate(SPACE_AGE, plan));
        String packs = "recipe/automation-science-pack";
        int needed = count(generated, packs);

        for (Integer built : new Integer[] {null, needed + 3, needed + 20}) {
            FactoryLayout drawn = new FactoryLayout(generated.nodes().stream().map(n -> !n.id().equals(packs) ? n
                    : new LayoutNode(n.id(), n.type(), n.recipeId(), null, needed + 7, n.setup(), null, null, null, null, built, 0, 0)).toList(), generated.edges());

            FactoryLayout after = optimizer.optimize(SPACE_AGE, plan, drawn).layout();

            assertThat(count(after, packs)).isEqualTo(built == null ? needed : Math.min(built, needed + 7));
            assertThat(optimizer.optimize(SPACE_AGE, plan, after).layout()).isEqualTo(after);
        }
    }

    /** The balance serves some targets first when there is not enough for all. The others must not end up with less than before. */
    @Test
    void lockedSupplierCostsNoTargetWhatItHad() {
        ProductionPlan plan = plan(SPACE_AGE).on("nauvis").perMinute("chemical-science-pack", 60).perMinute("production-science-pack", 60)
                .perMinute("utility-science-pack", 60).build();
        FactoryLayout generated = generator.generate(SPACE_AGE, plan, calculator.calculate(SPACE_AGE, plan));
        FactoryLayout drawn = new FactoryLayout(generated.nodes().stream().map(n -> !n.id().equals("recipe/advanced-circuit") ? n
                : machines(n.id(), n.recipeId(), n.machineCount() / 3, COUNT)).toList(), generated.edges());

        LayoutChange change = optimizer.optimize(SPACE_AGE, plan, drawn);

        Map<String, Double> before = new HashMap<>();
        analyze(SPACE_AGE, plan, drawn).targets().forEach(t -> before.put(t.nodeId(), t.delivered()));
        assertThat(change.conflicts()).isNotEmpty();
        assertThat(analyze(SPACE_AGE, plan, change.layout()).targets()).hasSize(3)
                .allSatisfy(t -> assertThat(t.delivered()).as(t.itemId()).isGreaterThan(before.get(t.nodeId()) * 0.999));
    }

    /** Every machine has its ingredients here, and still nothing comes out. */
    @Test
    void byProductWithoutAnyUserIsNamed() {
        ProductionPlan plan = plan(SPACE_AGE).on("nauvis").perMinute("chemical-science-pack", 60).build();
        FactoryLayout generated = generator.generate(SPACE_AGE, plan, calculator.calculate(SPACE_AGE, plan));
        String cracking = "recipe/heavy-oil-cracking";
        FactoryLayout drawn = new FactoryLayout(generated.nodes().stream().filter(n -> !n.id().equals(cracking)).toList(),
                generated.edges().stream().filter(e -> !e.source().equals(cracking) && !e.target().equals(cracking)).toList());
        assertThat(drawn.nodes()).hasSize(generated.nodes().size() - 1);

        assertThat(optimizer.optimize(SPACE_AGE, plan, drawn).conflicts()).first()
                .satisfies(c -> assertThat(c.message()).contains("Heavy oil").contains("kraking"));
    }

    /** The second factory was drawn separately and got a prefix when it was added next to the first. */
    @Test
    void plantsOfTwoFactoriesShareTheDemand() {
        ProductionPlan plan = plan(SPACE_AGE).on("nauvis").perMinute("automation-science-pack", 45)
                .poweredBy(PowerSettings.of("steam")).build();
        FactoryLayout one = generator.generate(SPACE_AGE, plan, calculator.calculate(SPACE_AGE, plan));
        List<LayoutNode> nodes = new ArrayList<>(one.nodes());
        List<LayoutEdge> edges = new ArrayList<>(one.edges());
        one.nodes().forEach(n -> nodes.add(n.withId("part-1/" + n.id())));
        one.edges().forEach(e -> edges.add(new LayoutEdge("part-1/" + e.id(), "part-1/" + e.source(), "part-1/" + e.target(),
                e.itemId(), e.beltId(), e.lines())));

        FactoryLayout both = optimizer.optimize(SPACE_AGE, plan, new FactoryLayout(nodes, edges)).layout();
        LayoutAnalysis analysis = analyze(SPACE_AGE, plan, both);

        List<Double> demands = both.nodes().stream().filter(n -> n.id().endsWith(LayoutGenerator.POWER_DEMAND)).map(LayoutNode::ratePerSecond).toList();
        assertThat(demands).hasSize(2);
        assertThat(demands.stream().mapToDouble(Double::doubleValue).sum() * 1e6).isBetween(
                analysis.peakElectricWatts() * 0.999, analysis.peakElectricWatts() * 1.001);
        assertThat(count(both, "part-1/recipe/automation-science-pack")).isEqualTo(count(both, "recipe/automation-science-pack"));
    }

    /** The smallest factory may let machines wait, but it still delivers every target, also after optimising. */
    @ParameterizedTest
    @CsvSource({
            "nauvis, , 45, automation-science-pack logistic-science-pack military-science-pack chemical-science-pack production-science-pack utility-science-pack",
            "nauvis, steam, 700, logistic-science-pack chemical-science-pack",
            "vulcanus, , 200, metallurgic-science-pack",
            "fulgora, lightning-collector, 90, electromagnetic-science-pack",
            "gleba, heating-tower, 90, agricultural-science-pack",
            "aquilo, fusion, 45, cryogenic-science-pack"})
    void smallestFactoryStillReachesItsTargets(String planet, String power, double perMinute, String packs) {
        Plans goals = plan(SPACE_AGE).on(planet);
        Stream.of(packs.split(" ")).forEach(pack -> goals.perMinute(pack, perMinute));
        ProductionPlan plan = (power == null ? goals : goals.poweredBy(PowerSettings.of(power))).build();
        for (LayoutArrangement arrangement : LayoutArrangement.values()) {
            FactoryLayout drawn = generator.generate(SPACE_AGE, plan, calculator.calculate(SPACE_AGE, plan), arrangement);
            FactoryLayout optimized = optimizer.optimize(SPACE_AGE, plan, drawn).layout();
            for (FactoryLayout before : List.of(drawn, optimized)) {
                LayoutAnalysis analysis = analyze(SPACE_AGE, plan, balancer.balance(SPACE_AGE, plan, before).layout());
                assertThat(analysis.targets()).as(arrangement.name())
                        .allSatisfy(t -> assertThat(t.delivered()).isGreaterThan(t.demanded() * 0.9999));
                assertThat(analysis.bottlenecks()).as(arrangement.name()).isEmpty();
            }
        }
    }

    /** In one sum with the way that everything has to go, making nothing was cheaper for such a large factory. */
    @ParameterizedTest
    @CsvSource({"200, true", "200, false", "400, true"})
    void largeFactoryWithoutTargetsKeepsItsSize(double perMinute, boolean isWithoutElement) {
        FactoryLayout drawn = withoutTargets(plan(SPACE_AGE).on("nauvis"), perMinute, isWithoutElement, "automation-science-pack", "logistic-science-pack",
                "military-science-pack", "chemical-science-pack", "production-science-pack", "utility-science-pack");
        ProductionPlan plan = plan(SPACE_AGE).on("nauvis").build();

        for (FactoryLayout after : List.of(balancer.balance(SPACE_AGE, plan, drawn).layout(), optimizer.optimize(SPACE_AGE, plan, drawn).layout())) {
            drawn.nodes().stream().filter(n -> n.id().endsWith("science-pack") && n.type() == NodeType.MACHINES)
                    .forEach(n -> assertThat(count(after, n.id())).as(n.id()).isEqualTo(n.machineCount()));
        }
    }

    /** One small supplier next to the others must not pull the whole factory down to its size. */
    @Test
    void smallSupplierGrowsInsteadOfItsUsersShrinking() {
        FactoryLayout generated = withoutTargets(plan(VANILLA_2), 100, false, "chemical-science-pack");
        FactoryLayout drawn = new FactoryLayout(generated.nodes().stream()
                .map(n -> n.id().equals("recipe/advanced-oil-processing") ? n.withMachineCount(1) : n).toList(), generated.edges());

        FactoryLayout after = balancer.balance(VANILLA_2, plan(VANILLA_2).build(), drawn).layout();

        assertThat(count(after, "recipe/chemical-science-pack")).isEqualTo(count(drawn, "recipe/chemical-science-pack"));
        assertThat(count(after, "recipe/advanced-oil-processing")).isGreaterThan(1);
    }

    /** Oil that nobody cracks stops the refineries, so with too little cracking even enough refineries are not enough. */
    @ParameterizedTest
    @CsvSource({"nauvis, 45, utility-science-pack", "nauvis, 100, production-science-pack", "nauvis, 75, chemical-science-pack",
            "vulcanus, 224, metallurgic-science-pack"})
    void finalProductsCanWorkWithoutABreak(String planet, double perMinute, String pack) {
        ProductionPlan plan = plan(SPACE_AGE).on(planet).perMinute(pack, perMinute).build();
        FactoryLayout drawn = generator.generate(SPACE_AGE, plan, calculator.calculate(SPACE_AGE, plan));

        FactoryLayout optimized = optimizer.optimize(SPACE_AGE, plan, drawn).layout();
        // Without the target the packs are the open end of the drawing and take all they can get.
        FactoryLayout open = new FactoryLayout(optimized.nodes().stream().filter(n -> !n.id().equals("target/" + pack)).toList(),
                optimized.edges().stream().filter(e -> !e.target().equals("target/" + pack)).toList());

        assertThat(analyze(SPACE_AGE, plan, open).nodes()).filteredOn(n -> n.id().equals("recipe/" + pack))
                .singleElement().satisfies(n -> assertThat(n.utilization()).isGreaterThan(0.999));
    }

    @Test
    void lockedCrackingIsNamed() {
        ProductionPlan plan = plan(VANILLA_2).perMinute("chemical-science-pack", 100).build();
        FactoryLayout generated = generator.generate(VANILLA_2, plan, calculator.calculate(VANILLA_2, plan));
        FactoryLayout drawn = new FactoryLayout(generated.nodes().stream().map(n -> n.id().equals("recipe/light-oil-cracking")
                ? machines(n.id(), n.recipeId(), 1, COUNT) : n).toList(), generated.edges());

        assertThat(optimizer.optimize(VANILLA_2, plan, drawn).conflicts()).isNotEmpty();
    }

    private FactoryLayout withoutTargets(Plans goals, double perMinute, boolean isWithoutElement, String... packs) {
        Stream.of(packs).forEach(pack -> goals.perMinute(pack, perMinute));
        ProductionPlan plan = goals.build();
        GameDataset dataset = plan.datasetId().equals(SPACE_AGE.id()) ? SPACE_AGE : VANILLA_2;
        FactoryLayout drawn = generator.generate(dataset, plan, calculator.calculate(dataset, plan));
        Set<String> targets = new HashSet<>();
        drawn.nodes().stream().filter(n -> n.type() == NodeType.SINK && n.ratePerSecond() != null).forEach(n -> targets.add(n.id()));
        return isWithoutElement
                ? new FactoryLayout(drawn.nodes().stream().filter(n -> !targets.contains(n.id())).toList(),
                        drawn.edges().stream().filter(e -> !targets.contains(e.target())).toList())
                : new FactoryLayout(drawn.nodes().stream().map(n -> targets.contains(n.id()) ? end(n.id(), n.type(), n.itemId(), null) : n).toList(), drawn.edges());
    }
}
