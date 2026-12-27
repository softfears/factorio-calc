package com.factorioplanner.factory;

import com.factorioplanner.calculation.CalculationResult.Amount;
import com.factorioplanner.calculation.CalculationResult.StepPower;
import com.factorioplanner.calculation.Process;
import com.factorioplanner.calculation.StepAssembler;
import com.factorioplanner.common.MessageNumbers;
import com.factorioplanner.factory.LayoutAnalysis.EdgeState;
import com.factorioplanner.factory.LayoutAnalysis.NodeState;
import com.factorioplanner.factory.LayoutAnalysis.Status;
import com.factorioplanner.factory.LayoutAnalysis.TargetState;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.item.Item;
import com.factorioplanner.logistics.Bottleneck;
import com.factorioplanner.logistics.Bottleneck.Severity;
import com.factorioplanner.logistics.Bottleneck.Type;
import com.factorioplanner.logistics.LogisticsCalculator;
import com.factorioplanner.planet.Planet;
import com.factorioplanner.power.Daylight;
import com.factorioplanner.power.PowerSource;
import com.factorioplanner.production.MachinePerformance;
import com.factorioplanner.production.PlanValidator;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.RecipeSelector;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** Checks whether a drawn factory delivers its targets and explains what stops it. */
public final class LayoutAnalyzer {

    private static final double FULL = 0.9999;
    private static final double NEGLIGIBLE = 1e-9;

    public LayoutAnalysis analyze(GameDataset dataset, ProductionPlan plan, FactoryLayout layout) {
        new PlanValidator(dataset).validate(plan);
        LayoutModel model = new LayoutModel(dataset, plan, layout);
        return new Report(dataset, plan, model, new LayoutFlowSolver(model).solve()).create();
    }

    /** Checks references and equipment without calculating flows. */
    public void validate(GameDataset dataset, ProductionPlan plan, FactoryLayout layout) {
        new LayoutModel(dataset, plan, layout);
    }

    private static final class Report {
        private final GameDataset dataset;
        private final Planet planet;
        private final RecipeSelector place;
        private final LayoutModel model;
        private final LayoutFlowSolver.Flows flows;
        private final StepAssembler assembler;
        private final List<Bottleneck> bottlenecks = new ArrayList<>();
        private boolean shortage;
        private double averageWatts;
        private double peakWatts;
        private double inserterWatts;
        private double generatedWatts;
        private int accumulators;
        private int machines;

        Report(GameDataset dataset, ProductionPlan plan, LayoutModel model, LayoutFlowSolver.Flows flows) {
            this.dataset = dataset;
            this.planet = dataset.planetOrHome(plan.planetId());
            this.place = new RecipeSelector(dataset, plan);
            this.model = model;
            this.flows = flows;
            this.assembler = new StepAssembler(dataset, new LogisticsCalculator(dataset, plan.logistics()));
        }

        LayoutAnalysis create() {
            List<TargetState> targets = targets();
            shortage = targets.stream().anyMatch(t -> t.delivered() < t.demanded() * FULL);
            List<NodeState> nodes = model.nodes.values().stream().map(this::node).toList();
            List<EdgeState> edges = model.connections.stream().map(this::edge).toList();
            bottlenecks.sort(Comparator.comparing(Bottleneck::severity).reversed());
            return new LayoutAnalysis(nodes, edges, targets, bottlenecks, model.violations, averageWatts, peakWatts, inserterWatts,
                    generatedWatts, accumulators, machines);
        }

        private List<TargetState> targets() {
            return model.nodes.values().stream().filter(n -> n.type() == NodeType.SINK && n.ratePerSecond() != null)
                    .map(n -> new TargetState(n.id(), n.itemId(), n.ratePerSecond(), received(n.id()))).toList();
        }

        private double received(String nodeId) {
            return model.connections.stream().filter(c -> c.edge().target().equals(nodeId))
                    .mapToDouble(c -> flows.flows().get(c.edge().id())).sum();
        }

        private double sent(String nodeId) {
            return model.connections.stream().filter(c -> c.edge().source().equals(nodeId))
                    .mapToDouble(c -> flows.flows().get(c.edge().id())).sum();
        }

        private NodeState node(LayoutNode node) {
            return switch (node.type()) {
                case MACHINES -> machines(node, model.processes.get(node.id()));
                case SOURCE -> source(node);
                case SINK -> sink(node);
                case BUS -> bus(node);
            };
        }

        private NodeState source(LayoutNode node) {
            double sent = sent(node.id());
            double utilization = node.ratePerSecond() == null ? 0 : sent / node.ratePerSecond();
            Status status = sent < NEGLIGIBLE ? Status.IDLE : utilization > FULL && shortage ? Status.BOTTLENECK : Status.OK;
            if (status == Status.BOTTLENECK) {
                report(Type.SUPPLY, Severity.CRITICAL, node.id(), 1,
                        dataset.item(node.itemId()).name() + ": dostawa jest w pełni wykorzystana, a cele nie są osiągnięte.");
            }
            return new NodeState(node.id(), status, 0, utilization, null, 0, 0, List.of(),
                    List.of(new Amount(node.itemId(), sent)), List.of(), full(node), 0, 0, null);
        }

        private NodeState sink(LayoutNode node) {
            double received = received(node.id());
            double share = node.ratePerSecond() == null ? (received > 0 ? 1 : 0) : received / node.ratePerSecond();
            Status status = received < NEGLIGIBLE ? Status.IDLE : share < FULL ? Status.STARVED : Status.OK;
            if (node.ratePerSecond() != null && share < FULL) {
                report(Type.SUPPLY, Severity.CRITICAL, node.id(), share, 
                        dataset.item(node.itemId()).name() + ": cel jest osiągnięty w " + MessageNumbers.percent(share) + ".");
            }
            return new NodeState(node.id(), status, 0, share, null, 0, 0,
                    List.of(new Amount(node.itemId(), received)), List.of(), full(node), List.of(), 0, 0, null);
        }

        private NodeState bus(LayoutNode node) {
            double flow = received(node.id());
            double utilization = flow / model.busCapacities.get(node.id());
            Item item = dataset.item(node.itemId());
            Status status = flow < NEGLIGIBLE ? Status.IDLE : utilization > FULL && shortage ? Status.BOTTLENECK : Status.OK;
            if (!model.hasIncoming(node.id(), item.id())) {
                status = Status.STARVED;
                report(Type.SUPPLY, Severity.CRITICAL, node.id(), 0, item.name() + ": nic nie zasila tej linii magistrali.");
            } else if (!model.hasOutgoing(node.id(), item.id())) {
                status = Status.BLOCKED;
                report(Type.BLOCKED_OUTPUT, Severity.WARNING, node.id(), 0, item.name() + ": nikt nie pobiera z tej linii magistrali.");
            } else if (status == Status.BOTTLENECK) {
                report(item.isFluid() ? Type.PIPE : Type.BELT, Severity.CRITICAL, node.id(), utilization, item.name()
                        + ": linia magistrali jest pełna. Dodaj równoległą linię" + (item.isFluid() ? "." : " lub użyj szybszej taśmy."));
            }
            List<Amount> flows = List.of(new Amount(item.id(), flow));
            return new NodeState(node.id(), status, 0, utilization, null, 0, 0, flows, flows, List.of(), List.of(), 0, 0, null);
        }

        private NodeState machines(LayoutNode node, Process process) {
            double crafts = flows.crafts().get(node.id());
            double capacity = model.capacity(node.id());
            double utilization = capacity > 0 && Double.isFinite(capacity) ? crafts / capacity : 0;
            double full = Double.isFinite(capacity) ? capacity : crafts;
            MachinePerformance performance = process.performance();
            double working = 0;
            double watts = 0;
            if (performance != null) {
                int built = node.machineCount() == null ? 0 : node.machineCount();
                working = crafts / performance.craftsPerSecond();
                StepPower power = assembler.power(process, working, built);
                watts = power.averageElectricWatts();
                averageWatts += power.averageWithInserters();
                peakWatts += power.peakWithInserters();
                inserterWatts += power.peakInserterWatts();
                machines += built;
            }
            double generated = Math.max(0, process.net(PowerSource.ELECTRICITY)) * full * PowerSource.WATTS_PER_UNIT;
            int stored = Daylight.accumulators(process.recipe().kind(), planet, generated, dataset.content().accumulator());
            generatedWatts += generated;
            accumulators += stored;
            return new NodeState(node.id(), status(node, process, crafts, utilization), working, utilization,
                    performance == null ? null : performance.machine().id(),
                    performance == null ? 0 : performance.speed(), performance == null ? 0 : performance.productivity(),
                    amounts(process, crafts, -1), amounts(process, crafts, 1),
                    amounts(process, full, -1), amounts(process, full, 1), watts, stored,
                    performance == null ? null : performance.setup());
        }

        private Status status(LayoutNode node, Process process, double crafts, double utilization) {
            String name = process.recipe().name();
            if (!place.worksHere(process.recipe())
                    || process.performance() != null && !place.worksHere(process.performance().machine())) {
                report(Type.MACHINE, Severity.CRITICAL, node.id(), 0, name + ": to nie działa tutaj (" + planet.name() + ").");
            }
            List<String> unsupplied = process.items().stream()
                    .filter(i -> process.net(i) < 0 && !model.hasIncoming(node.id(), i)).toList();
            List<String> blocked = process.items().stream()
                    .filter(i -> process.net(i) > 0 && !model.hasOutgoing(node.id(), i)).toList();
            if (!unsupplied.isEmpty()) {
                report(Type.SUPPLY, Severity.CRITICAL, node.id(), 0, name + ": brak dostawy (" + names(unsupplied) + ").");
                return Status.STARVED;
            }
            if (model.isOpenEnd(node.id())) {
                report(Type.BLOCKED_OUTPUT, Severity.INFO, node.id(), 0,
                        name + ": produkt nie ma odbiorcy na schemacie. W grze odbieraj go na bieżąco, bo maszyny staną.");
                return crafts < NEGLIGIBLE ? Status.IDLE : Status.OK;
            }
            if (!blocked.isEmpty()) {
                report(Type.BLOCKED_OUTPUT, Severity.CRITICAL, node.id(), 0,
                        name + ": produkt nie ma odbiorcy i zatrzyma maszyny (" + names(blocked) + ").");
                return Status.BLOCKED;
            }
            if (shortage && utilization > FULL) {
                report(Type.MACHINE, Severity.CRITICAL, node.id(), utilization,
                        name + ": wszystkie maszyny pracują bez przerwy, a cele nie są osiągnięte. Dodaj maszyny.");
                return Status.BOTTLENECK;
            }
            return crafts < NEGLIGIBLE ? Status.IDLE : Status.OK;
        }

        private EdgeState edge(LayoutModel.Connection connection) {
            LayoutEdge edge = connection.edge();
            double flow = flows.flows().get(edge.id());
            double utilization = flow / connection.capacity();
            Status status = flow < NEGLIGIBLE ? Status.IDLE : utilization > FULL && shortage ? Status.BOTTLENECK : Status.OK;
            if (status == Status.BOTTLENECK) {
                boolean fluid = dataset.item(edge.itemId()).isFluid();
                report(fluid ? Type.PIPE : Type.BELT, Severity.CRITICAL, edge.id(), utilization,
                        dataset.item(edge.itemId()).name() + ": połączenie jest pełne. Dodaj linię"
                                + (fluid ? "." : " lub użyj szybszej taśmy."));
            }
            return new EdgeState(edge.id(), flow, connection.capacity(), utilization, status);
        }

        private void report(Type type, Severity severity, String id, double load, String message) {
            bottlenecks.add(new Bottleneck(type, severity, id, load, message));
        }

        private String names(List<String> items) {
            return String.join(", ", items.stream().map(i -> dataset.item(i).name()).toList());
        }

        /** A limit or demand set by hand; nothing without one. */
        private static List<Amount> full(LayoutNode node) {
            return node.ratePerSecond() == null ? List.of() : List.of(new Amount(node.itemId(), node.ratePerSecond()));
        }

        private static List<Amount> amounts(Process process, double crafts, int sign) {
            Stream<String> items = process.items().stream().filter(i -> process.net(i) * sign > 0);
            return items.map(i -> new Amount(i, process.net(i) * sign * crafts)).toList();
        }
    }
}
