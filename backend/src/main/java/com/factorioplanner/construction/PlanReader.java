package com.factorioplanner.construction;

import com.factorioplanner.calculation.Process;
import com.factorioplanner.calculation.ProcessFactory;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.LayoutAnalysis;
import com.factorioplanner.factory.LayoutAnalysis.EdgeState;
import com.factorioplanner.factory.LayoutAnalysis.NodeState;
import com.factorioplanner.factory.LayoutEdge;
import com.factorioplanner.factory.LayoutNode;
import com.factorioplanner.factory.NodeType;
import com.factorioplanner.factory.SmeltingPart;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.logistics.LogisticsCalculator;
import com.factorioplanner.machine.MachineKind;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.Reinforcement;
import com.factorioplanner.recipe.Ingredient;
import com.factorioplanner.recipe.Recipe;
import com.factorioplanner.recipe.RecipeKind;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Reads from the plan which machines to lay out and which item streams connect them. */
final class PlanReader {

    /** Far below the tolerances of the balance on a bus, so that it never turns a surplus into a shortage. */
    private static final double LEAST_WORKLOAD = 1e-12;

    /** How many times more machines there may be because of slow belts and inserters. */
    private static final int MOST_GROWTH = 4;

    /** Machines beyond the planned work for a pack that is made straight from plates. */
    private static final double SPARE_FOR_SIMPLE_PACKS = 0.25;

    /** Part of the time that machines get a fluid which is cracked as well, measured in the game. */
    private static final double SHARE_BESIDE_CRACKING = 0.6;

    private final GameDataset dataset;
    private final LogisticsCalculator logistics;
    private final Map<String, LayoutNode> nodes;
    private final Map<String, NodeState> states;
    private final Map<String, EdgeState> flows;
    private final List<LayoutEdge> edges;
    private final Set<String> nonstopParts;
    private final Reinforcement reinforcement;
    private final boolean separateDistrict;

    final Map<String, RowTask> tasks = new LinkedHashMap<>();
    final List<ConstructedFactory.Omission> omissions = new ArrayList<>();
    final List<ItemNet> nets = new ArrayList<>();
    /** They stand below the factory, so for the machines their packs leave the blueprint. */
    private final Laboratories laboratories;

    /** @param turns see {@link Laboratories} */
    PlanReader(GameDataset dataset, ProductionPlan plan, FactoryLayout layout, LayoutAnalysis analysis, FactoryPart part, int turns) {
        this(dataset, plan, layout, analysis, part, turns, id -> true);
    }

    /** Other districts are outside this reader; their actual flows become boundary ports. */
    PlanReader(GameDataset dataset, ProductionPlan plan, FactoryLayout layout, LayoutAnalysis analysis, FactoryPart part, int turns,
               Predicate<String> belongs) {
        this.dataset = dataset;
        this.reinforcement = plan.reinforcement() == null ? Reinforcement.NONE : plan.reinforcement();
        this.logistics = new LogisticsCalculator(dataset, plan.logistics());
        this.nodes = layout.nodes().stream().collect(Collectors.toMap(LayoutNode::id, Function.identity(), (a, b) -> a, LinkedHashMap::new));
        this.separateDistrict = layout.nodes().stream().anyMatch(n -> n.type() == NodeType.MACHINES && !belongs.test(n.id()));
        this.nonstopParts = layout.nonstopPartsLine();
        this.states = analysis.nodes().stream().collect(Collectors.toMap(NodeState::id, Function.identity()));
        this.flows = analysis.edges().stream().collect(Collectors.toMap(EdgeState::id, Function.identity()));
        // An edge without a state is not a real connection.
        this.edges = layout.edges().stream().filter(e -> flows.containsKey(e.id())).toList();
        Set<String> smelting = part == FactoryPart.ALL ? Set.of() : new SmeltingPart(dataset).nodesOf(layout.nodes(), edges);
        readTasks(new ProcessFactory(dataset, plan), id -> belongs.test(id) && (part == FactoryPart.ALL || smelting.contains(id) == (part == FactoryPart.SMELTING)));
        readNets();
        addSpareMachines();
        addMachinesBesideCracking();
        this.laboratories = readLaboratories(plan, part, turns, belongs);
    }

    /** Spare assemblers must not take shared gears and plates away from other products. */
    private void addSpareMachines() {
        // Keep the planned rate. Round the reserve up even for a single assembler.
        tasks.replaceAll((id, task) -> switch (task.process().recipe().id()) {
            case "automation-science-pack" -> task.reinforced(0.50);
            case "logistic-science-pack" -> task.reinforced(0.25);
            default -> isProduct(id) ? task : task.withSpare();
        });
        reservePackInputs();
    }

    /** Follow the two pack recipes upstream in production order reversed. Only their share of a shared belt grows. */
    private void reservePackInputs() {
        Map<String, Double> extra = new HashMap<>();
        for (RowTask task : tasks.values()) {
            String recipe = task.process().recipe().id();
            if (recipe.equals("automation-science-pack") || recipe.equals("logistic-science-pack")) {
                // At very low SPM two rounded-up assemblers can consume many times the target.
                extra.put(task.nodeId(), Math.min(1, 1 / task.utilization() - 1));
            }
        }
        if (extra.isEmpty()) {
            return;
        }
        for (String item : List.of("inserter", "transport-belt", "iron-gear-wheel", "electronic-circuit", "copper-cable", "iron-plate", "copper-plate")) {
            for (ItemNet net : nets) {
                if (!net.item.equals(item)) {
                    continue;
                }
                double more = net.consumers.stream().mapToDouble(id -> rate(tasks.get(id), item, false) * extra.getOrDefault(id, 0.0)).sum();
                double made = net.producers.stream().mapToDouble(id -> rate(tasks.get(id), item, true)).sum() + net.supply;
                if (more <= 0 || made <= 0) {
                    continue;
                }
                double share = more / made;
                net.reserve = Math.max(net.reserve, 1 + share);
                for (String id : net.producers) {
                    RowTask producer = tasks.get(id);
                    if (producer.outputs().size() == 1 && producer.fluids().isEmpty()) {
                        tasks.put(id, producer.withSpare(share));
                        extra.put(id, share);
                    }
                }
            }
        }
    }

    /**
     * A science pack made straight from plates costs next to nothing, and with spare machines the laboratories catch up after a
     * shortage. Only for a main bus, which gets furnaces for them as well: in a compact factory they would take the iron of the
     * other packs.
     */
    void addSpareForSimplePacks() {
        Set<String> packs = dataset.content().recipes().stream().filter(r -> r.kind() == RecipeKind.RESEARCH).flatMap(r -> r.ingredients().stream())
                .map(Ingredient::item).collect(Collectors.toSet());
        Set<String> simple = tasks.values().stream().filter(t -> t.outputs().keySet().stream().anyMatch(packs::contains) && isMadeFromPlates(t))
                .map(RowTask::nodeId).collect(Collectors.toSet());
        tasks.replaceAll((id, task) -> simple.contains(id) ? task.withSpare(SPARE_FOR_SIMPLE_PACKS) : task);
    }

    /** Whether everything that it takes is a plate or made of nothing but plates. */
    private boolean isMadeFromPlates(RowTask task) {
        return task.fluids().isEmpty() && makers(task).allMatch(part -> isPlate(part) || part.fluids().isEmpty() && makers(part).allMatch(PlanReader::isPlate));
    }

    private Stream<RowTask> makers(RowTask task) {
        return nets.stream().filter(n -> n.consumers.contains(task.nodeId())).flatMap(n -> n.producers.stream()).map(tasks::get);
    }

    private static boolean isPlate(RowTask task) {
        return task.machine().categories().contains("smelting");
    }

    private boolean isProduct(String id) {
        return nets.stream().anyMatch(n -> n.isDelivered && n.producers.contains(id));
    }

    /**
     * Cracking takes a fluid as fast as it comes, and others on the same pipe, such as the machines for lubricant, get only a share.
     * Their products then run short, fewer others use oil, the refineries stop and there is even less for them.
     */
    private void addMachinesBesideCracking() {
        for (ItemNet net : nets) {
            // Water from outside is enough for all.
            if (net.belt != null || net.isSupplied || net.consumers.stream().noneMatch(this::isCracking)) {
                continue;
            }
            for (String id : net.consumers) {
                RowTask task = tasks.get(id);
                double working = task.machines() * task.utilization();
                int machines = (int) Math.ceil(working / SHARE_BESIDE_CRACKING - 1e-6);
                if (!isCracking(id) && !isProduct(id) && machines > task.machines()) {
                    tasks.put(id, task.part(id, machines, working / machines));
                }
            }
        }
    }

    private boolean isCracking(String id) {
        return dataset.content().defaults().conversionRecipes().contains(tasks.get(id).process().recipe().id());
    }

    /**
     * Inserters and belts cannot always keep up with a fast machine. Then more machines share the work. A few recipes, such as
     * the nuclear reactor, take hundreds of items at once. Machines for them would fill the whole map with belts, so they stay
     * as planned and the factory warns that they are slower. Machines of a line of parts were planned for slow inserters, and one
     * more of them would only make all of them stand still.
     */
    void addMachines(RowDesigner designer) {
        tasks.replaceAll((id, task) -> {
            double share = designer.largestShare(task) * (nets.stream().anyMatch(n -> n.isNonstop(id)) ? DesignedPace.FASTEST_INSERTERS : 1);
            int machines = (int) Math.ceil(task.machines() * task.utilization() / share - 1e-6);
            return machines <= task.machines() || machines > task.machines() * MOST_GROWTH ? task : task.part(id, machines, task.utilization() * task.machines() / machines);
        });
    }

    /**
     * Plates go into everything. Until the long belts of a main bus are full, every machine works without a break and takes
     * more of them than planned, so the last ones on the way would get nothing. Furnaces therefore feed all machines at
     * full speed.
     */
    void addFurnaces() {
        while (hasAddedFurnaces()) {
            // Steel needs iron, so more furnaces for one can mean more for the other.
        }
    }

    private boolean hasAddedFurnaces() {
        boolean isChanged = false;
        for (RowTask task : List.copyOf(tasks.values())) {
            if (!task.machine().categories().contains("smelting")) {
                continue;
            }
            for (ItemNet net : nets) {
                double planned = net.producers.contains(task.nodeId()) ? rate(task, net.item, true) : 0;
                if (planned == 0 || net.isSupplied) {
                    continue;
                }
                double taken = net.consumers.stream().map(tasks::get).filter(Objects::nonNull).mapToDouble(t -> t.peakRate(net.item, false)).sum() + net.delivery;
                double made = net.producers.stream().map(tasks::get).filter(Objects::nonNull).mapToDouble(t -> rate(t, net.item, true)).sum();
                int machines = (int) Math.ceil(taken * planned / made / task.fullRate(net.item, true) - 1e-6);
                if (machines > task.machines()) {
                    tasks.put(task.nodeId(), task.part(task.nodeId(), machines, task.utilization() * task.machines() / machines));
                    isChanged = true;
                    break;
                }
            }
        }
        return isChanged;
    }

    BuildTask task() {
        return new BuildTask(tasks, nets, laboratories, omissions, 1);
    }

    private Laboratories readLaboratories(ProductionPlan plan, FactoryPart part, int turns, Predicate<String> belongs) {
        if (part == FactoryPart.SMELTING) {
            return Laboratories.NONE;
        }
        ProcessFactory processes = new ProcessFactory(dataset, plan);
        List<RowTask> found = new ArrayList<>();
        for (LayoutNode node : nodes.values()) {
            int count = node.machineCount() == null ? 0 : node.machineCount();
            if (!belongs.test(node.id()) || !isLaboratory(node) || count == 0) {
                continue;
            }
            Process process = processes.create(dataset.recipe(node.recipeId()), node.setup(), 0);
            if (process.performance() != null) {
                found.add(RowTask.create(node.id(), process, count, workload(node.id()), dataset));
            }
        }
        if (Laboratories.packs(dataset, found, nets).size() > Laboratories.MOST_PACKS) {
            found.forEach(t -> omissions.add(new ConstructedFactory.Omission(t.nodeId(), t.machine().id(), t.process().recipe().id(), t.machines(),
                    ConstructedFactory.Reason.TOO_MANY_ITEMS)));
            return Laboratories.NONE;
        }
        return Laboratories.create(dataset, found, nets, logistics.defaultBelt(), plan.laboratoryPlace(), plan.laboratoryScheme(), turns);
    }

    private boolean isLaboratory(LayoutNode node) {
        return node.type() == NodeType.MACHINES && dataset.recipe(node.recipeId()).kind() == RecipeKind.RESEARCH;
    }

    private void readTasks(ProcessFactory processes, Predicate<String> isIncluded) {
        for (LayoutNode node : nodes.values()) {
            if (node.type() != NodeType.MACHINES || isLaboratory(node) || !isIncluded.test(node.id())) {
                continue;
            }
            int count = node.machineCount() == null ? 0 : node.machineCount();
            Recipe recipe = dataset.recipe(node.recipeId());
            Process process = processes.create(recipe, node.setup(), 0);
            if (process.performance() == null || count == 0) {
                continue;
            }
            ConstructedFactory.Reason reason = reasonToOmit(process);
            if (reason == null) {
                RowTask task = RowTask.create(node.id(), process, count, workload(node.id()), dataset);
                if (RowDesigner.isPossible(task)) {
                    tasks.put(node.id(), task);
                    continue;
                }
                reason = ConstructedFactory.Reason.TOO_MANY_ITEMS;
            }
            omissions.add(new ConstructedFactory.Omission(node.id(), process.performance().machine().id(), recipe.id(), count, reason));
        }
    }

    /**
     * Share of time the machines are planned to work. Those that stand still although their product is in use only make
     * traces of it. Others that stand still wait for a connection the player has not drawn yet, and get all they can take.
     */
    private double workload(String nodeId) {
        double utilization = states.get(nodeId).utilization();
        if (utilization == 0) {
            List<LayoutEdge> uses = edges.stream().filter(e -> e.source().equals(nodeId)).toList();
            if (uses.isEmpty() || uses.stream().anyMatch(e -> states.get(e.target()).utilization() == 0)) {
                return 1;
            }
        }
        return Math.clamp(utilization, LEAST_WORKLOAD, 1);
    }

    private static ConstructedFactory.Reason reasonToOmit(Process process) {
        return switch (process.recipe().kind()) {
            case CRAFTING -> process.performance().machine().kind() == MachineKind.CRAFTING ? null : ConstructedFactory.Reason.TOO_MANY_ITEMS;
            case MINING, PUMPING, GROWING -> ConstructedFactory.Reason.NEEDS_PLACE;
            case RECYCLING -> ConstructedFactory.Reason.NEEDS_SORTING;
            case ROCKET_LAUNCH -> ConstructedFactory.Reason.ROCKET;
            default -> ConstructedFactory.Reason.POWER_PLANT;
        };
    }

    // --- streams ---------------------------------------------------------------------------------

    private void readNets() {
        Map<String, ItemNet> byEnd = new HashMap<>();
        for (RowTask task : tasks.values()) {
            for (boolean isOutput : new boolean[]{false, true}) {
                for (String item : items(task, isOutput)) {
                    ItemNet net = new ItemNet(item);
                    (isOutput ? net.producers : net.consumers).add(task.nodeId());
                    byEnd.put(end(task.nodeId(), item, isOutput), net);
                }
            }
        }
        // A recipe that returns part of its ingredients feeds itself.
        for (RowTask task : tasks.values()) {
            items(task, true).stream().filter(items(task, false)::contains)
                    .forEach(i -> join(byEnd, end(task.nodeId(), i, true), end(task.nodeId(), i, false)));
        }
        // What passes between two elements outside never enters the blueprint.
        List<LayoutEdge> own = edges.stream().filter(e -> !isOutside(e.source()) || !isOutside(e.target())).toList();
        for (LayoutEdge edge : own) {
            String from = end(edge.source(), edge.itemId(), true);
            String to = end(edge.target(), edge.itemId(), false);
            byEnd.computeIfAbsent(from, k -> new ItemNet(edge.itemId()));
            byEnd.computeIfAbsent(to, k -> new ItemNet(edge.itemId()));
            join(byEnd, from, to);
        }
        for (LayoutEdge edge : own) {
            ItemNet net = byEnd.get(end(edge.source(), edge.itemId(), true));
            double flow = flows.get(edge.id()).perSecond();
            net.isOnBus |= nodes.get(edge.source()).type() == NodeType.BUS || nodes.get(edge.target()).type() == NodeType.BUS;
            if (isOutside(edge.source())) {
                net.isSupplied = true;
            }
            if (isOutside(edge.target())) {
                net.isDelivered = true;
                net.isNonstop |= nonstopParts.contains(edge.source());
                net.delivery += flow;
            }
            if (dataset.item(net.item).isSolid()) {
                net.belt = faster(net.belt, edge.beltId() == null ? logistics.defaultBelt() : dataset.belt(edge.beltId()));
            }
        }
        byEnd.values().stream().distinct().filter(n -> !n.producers.isEmpty() || !n.consumers.isEmpty())
                .filter(n -> !dataset.item(n.item).isEnergy()).forEach(this::complete);
    }

    private static List<String> items(RowTask task, boolean isOutput) {
        List<String> items = new ArrayList<>((isOutput ? task.outputs() : task.inputs()).keySet());
        task.fluids().stream().filter(f -> f.isOutput() == isOutput).forEach(f -> items.add(f.item()));
        return items;
    }

    /** All users of a bus are one stream, so both of its ends are the same. */
    private String end(String nodeId, String item, boolean isOutput) {
        boolean isBus = nodes.get(nodeId).type() == NodeType.BUS;
        return nodeId + "\n" + item + "\n" + (isBus || isOutput);
    }

    private static void join(Map<String, ItemNet> byEnd, String first, String second) {
        ItemNet kept = byEnd.get(first);
        ItemNet merged = byEnd.get(second);
        if (kept != merged) {
            kept.producers.addAll(merged.producers);
            kept.consumers.addAll(merged.consumers);
            byEnd.replaceAll((end, net) -> net == merged ? kept : net);
        }
    }

    private boolean isOutside(String nodeId) {
        return !tasks.containsKey(nodeId) && nodes.get(nodeId).type() != NodeType.BUS;
    }

    private void complete(ItemNet net) {
        net.reserve = 1 + reinforcement.ofBelts(net.item);
        if (dataset.item(net.item).isSolid() && net.belt == null) {
            net.belt = logistics.defaultBelt();
        }
        double made = net.producers.stream().mapToDouble(p -> rate(tasks.get(p), net.item, true)).sum();
        double used = net.consumers.stream().mapToDouble(c -> rate(tasks.get(c), net.item, false)).sum();
        // A shared bus has through-traffic between machines outside this district.
        // Keep only the district's own surplus or deficit, not everybody else's demand.
        if (separateDistrict && net.isOnBus && net.isSupplied && net.isDelivered) {
            net.delivery = Math.min(net.delivery, Math.max(0, made - used));
            net.isDelivered = net.delivery > 1e-9;
        }
        net.isSupplied |= net.producers.isEmpty();
        net.isOre = net.isSupplied && !net.consumers.isEmpty() && (isMined(net.item)
                || net.consumers.stream().allMatch(c -> tasks.get(c).machine().categories().contains("smelting")));
        net.supply = net.isSupplied ? Math.max(0, used + net.delivery - made) : 0;
        // Whatever nobody uses has to leave, or it would stop the machines.
        if (net.consumers.isEmpty() || !net.isSupplied && made > used * 1.0001) {
            net.isDelivered = true;
        }
        if (net.isDelivered && net.delivery == 0) {
            net.delivery = Math.max(0, made - used);
        }
        for (String id : net.producers) {
            tasks.get(id).belts().put(net.item, net.belt);
        }
        for (String id : net.consumers) {
            tasks.get(id).belts().put(net.item, net.belt);
        }
        nets.add(net);
    }

    private boolean isMined(String item) {
        return dataset.item(item).isSolid() && dataset.recipes().stream()
                .anyMatch(r -> r.kind() == RecipeKind.MINING && r.products().stream().anyMatch(p -> p.item().equals(item)));
    }

    /** Planned units per second of all machines of the element. */
    static double rate(RowTask task, String item, boolean isOutput) {
        Process process = task.process();
        return (isOutput ? process.production() : process.consumption()).getOrDefault(item, 0.0)
                * process.performance().craftsPerSecond() * task.utilization() * task.machines();
    }

    private static Belt faster(Belt first, Belt second) {
        return first == null || second.itemsPerSecond() > first.itemsPerSecond() ? second : first;
    }
}
