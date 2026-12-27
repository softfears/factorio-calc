package com.factorioplanner.calculation;

import com.factorioplanner.calculation.CalculationResult.Flow;
import com.factorioplanner.calculation.CalculationResult.ItemBalance;
import com.factorioplanner.calculation.CalculationResult.MachineSummary;
import com.factorioplanner.calculation.CalculationResult.Notice;
import com.factorioplanner.calculation.CalculationResult.Power;
import com.factorioplanner.calculation.CalculationResult.Step;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.LogisticsCalculator;
import com.factorioplanner.production.PlanValidator;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.ProductionTarget;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Entry point of the calculation engine: a plan goes in, a complete production chain comes out. */
public final class ProductionCalculator {

    private static final double NEGLIGIBLE = 1e-9;

    public CalculationResult calculate(GameDataset dataset, ProductionPlan plan) {
        new PlanValidator(dataset).validate(plan);
        RateSolver.Outcome outcome = new RateSolver(dataset, plan, new ProcessFactory(dataset, plan)).solve();
        return new Assembly(dataset, plan, outcome).result();
    }

    private static final class Assembly {
        private final GameDataset dataset;
        private final RateSolver.Outcome outcome;
        private final LogisticsCalculator logistics;
        private final List<Process> running;
        private final Map<String, Double> demand;

        Assembly(GameDataset dataset, ProductionPlan plan, RateSolver.Outcome outcome) {
            this.dataset = dataset;
            this.outcome = outcome;
            this.logistics = new LogisticsCalculator(dataset, plan.logistics());
            this.running = outcome.chain().processes().stream().filter(p -> crafts(p) > 0).toList();
            this.demand = plan.targets().stream()
                    .collect(Collectors.toMap(ProductionTarget::itemId, ProductionTarget::perSecond));
        }

        CalculationResult result() {
            StepAssembler assembler = new StepAssembler(dataset, logistics);
            List<Step> steps = running.stream().map(p -> assembler.assemble(p, crafts(p))).toList();
            List<ItemBalance> items = balances();
            List<Flow> flows = flows(items);
            double beaconWatts = running.stream().filter(p -> p.performance() != null)
                    .mapToDouble(p -> assembler.beaconWatts(p.performance(), builtFor(p, steps))).sum();
            List<Cycle> cycles = cycles();
            return new CalculationResult(dataset.id(), steps, items, flows, machines(steps), power(steps, beaconWatts),
                    new BottleneckAnalyzer(dataset).analyze(steps, items), cycles, notices(cycles, items));
        }

        private double crafts(Process process) {
            return outcome.rates().crafts().get(process.id());
        }

        private static int builtFor(Process process, List<Step> steps) {
            return steps.stream().filter(s -> s.recipeId().equals(process.id())).findFirst().orElseThrow().machinesBuilt();
        }

        private List<ItemBalance> balances() {
            Map<String, double[]> totals = new LinkedHashMap<>();
            demand.keySet().forEach(i -> totals.put(i, new double[2]));
            for (Process process : running) {
                process.production().forEach((i, a) -> totals.computeIfAbsent(i, k -> new double[2])[0] += a * crafts(process));
                process.consumption().forEach((i, a) -> totals.computeIfAbsent(i, k -> new double[2])[1] += a * crafts(process));
            }
            return totals.entrySet().stream().map(e -> balance(e.getKey(), e.getValue()[0], e.getValue()[1])).toList();
        }

        private ItemBalance balance(String item, double produced, double consumed) {
            double imported = outcome.rates().imports().getOrDefault(item, 0.0);
            double demanded = demand.getOrDefault(item, 0.0);
            double available = produced + imported;
            double surplus = available - consumed - demanded;
            boolean meaningful = surplus > NEGLIGIBLE * Math.max(1, available);
            return new ItemBalance(item, produced, consumed, imported, demanded, meaningful ? surplus : 0,
                    outcome.chain().raw().contains(item) || isExtracted(item),
                    logistics.transport(dataset.item(item), available));
        }

        private boolean isExtracted(String item) {
            return running.stream().anyMatch(p -> p.recipe().kind().isExtraction() && p.outputs().containsKey(item));
        }

        private List<Flow> flows(List<ItemBalance> items) {
            FlowAllocator allocator = new FlowAllocator(running, outcome.rates().crafts());
            return items.stream()
                    .flatMap(i -> allocator.allocate(i.itemId(), i.imported(), i.demanded(), i.surplus()).stream()).toList();
        }

        private static List<MachineSummary> machines(List<Step> steps) {
            Map<String, List<Step>> byMachine = steps.stream().filter(s -> s.machineId() != null)
                    .collect(Collectors.groupingBy(Step::machineId, LinkedHashMap::new, Collectors.toList()));
            return byMachine.entrySet().stream().map(e -> new MachineSummary(
                    e.getKey(),
                    e.getValue().stream().mapToDouble(Step::machinesRequired).sum(),
                    e.getValue().stream().mapToInt(Step::machinesBuilt).sum(),
                    e.getValue().stream().mapToDouble(s -> s.power().averageElectricWatts()).sum(),
                    e.getValue().stream().mapToDouble(s -> s.power().peakElectricWatts()).sum(),
                    e.getValue().stream().mapToDouble(s -> s.power().fuelWatts()).sum())).toList();
        }

        private static Power power(List<Step> steps, double beaconWatts) {
            return new Power(
                    steps.stream().mapToDouble(s -> s.power().averageElectricWatts()).sum(),
                    steps.stream().mapToDouble(s -> s.power().peakElectricWatts()).sum(),
                    beaconWatts,
                    steps.stream().mapToDouble(s -> s.power().fuelWatts()).sum(),
                    steps.stream().mapToDouble(s -> s.power().heatWatts()).sum());
        }

        private List<Cycle> cycles() {
            List<Cycle> cycles = new ArrayList<>();
            outcome.brokenLoops().forEach(b -> cycles.add(cycle(b.loop(), b.importedItem())));
            CycleDetector.find(running).forEach(loop -> cycles.add(cycle(loop, null)));
            return cycles;
        }

        private static Cycle cycle(CycleDetector.Loop loop, String importedItem) {
            return new Cycle(loop.processes().stream().map(Process::id).toList(), List.copyOf(loop.items()),
                    importedItem == null, importedItem);
        }

        private List<Notice> notices(List<Cycle> cycles, List<ItemBalance> items) {
            List<Notice> notices = new ArrayList<>();
            for (Cycle cycle : cycles) {
                String recipes = names(cycle.recipeIds().stream().map(id -> dataset.recipe(id).name()).toList());
                notices.add(cycle.sustainable()
                        ? new Notice("CYCLE_SUSTAINABLE", "Receptury zależą od siebie nawzajem (" + recipes
                                + "). Pętla utrzymuje się sama, ale na start potrzebuje zapasu: "
                                + names(cycle.itemIds().stream().map(id -> dataset.item(id).name()).toList()) + ".")
                        : new Notice("CYCLE_UNSUSTAINABLE", "Wykryto cykliczną zależność, która zużywa więcej, niż wytwarza ("
                                + recipes + "). Obliczenia zakładają dostawę z zewnątrz: "
                                + dataset.item(cycle.importedItem()).name() + ". Zmień recepturę, aby usunąć cykl."));
            }
            items.stream().filter(i -> i.surplus() > 0).forEach(i -> notices.add(new Notice("SURPLUS",
                    "Produkt uboczny bez odbiorcy: " + dataset.item(i.itemId()).name()
                            + ". Bez odbioru zablokuje produkcję.")));
            return notices;
        }

        private static String names(List<String> names) {
            int shown = 6;
            String text = String.join(", ", names.subList(0, Math.min(shown, names.size())));
            return names.size() > shown ? text + " i " + (names.size() - shown) + " innych" : text;
        }
    }
}
