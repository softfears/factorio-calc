package com.factorioplanner.construction;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.IntFunction;
import java.util.stream.Stream;

/** Divides the machines of a factory into blocks: as few as possible, but so that belts can feed all of them. */
final class BlockDivider {

    /** Part of an item's stream that may be lost because blocks do not divide evenly among belts. */
    private static final double ACCEPTED_SHORTAGE = 0.01;
    private static final int LARGEST_SPLIT = 6;
    /** Longer blocks would leave large factories without ways between them. */
    static final int WIDEST = 60;

    /** Machines that are divided into blocks together. */
    private static final class Group {
        final Set<String> nodes;
        /** Makes the blocks; empty when that number of blocks is not possible. */
        final IntFunction<Optional<List<Block>>> blocks;
        int count;

        Group(Set<String> nodes, IntFunction<Optional<List<Block>>> blocks, int count) {
            this.nodes = nodes;
            this.blocks = blocks;
            this.count = count;
        }
    }

    private final RowDesigner designer;
    private final Collection<RowTask> tasks;
    private final List<ItemNet> nets;
    private final Pole pole;
    private final Map<String, BlockDesign> designs = new HashMap<>();
    private final List<Group> groups = new ArrayList<>();
    /** Pumps between two pipes, with the fluid in them. */
    private final Map<RowTask, String> pumps = new LinkedHashMap<>();
    /** Items that inserters pass on without a belt. */
    private final Set<ItemNet> handedOver = new HashSet<>();

    /**
     * @param isDirectAllowed whether inserters may pass items straight from machine to machine
     * @param width           tiles that a row of machines may take even if the factory is small
     */
    BlockDivider(RowDesigner designer, Collection<RowTask> tasks, List<ItemNet> nets, Pole pole, boolean isDirectAllowed, int width) {
        this.designer = designer;
        this.pole = pole;
        this.tasks = tasks;
        this.nets = nets.stream().flatMap(this::crackLast).toList();
        divide(isDirectAllowed, width);
    }

    /** Machines that share oil with crackers get it through a pump, see {@link CrackingLast}. */
    private Stream<ItemNet> crackLast(ItemNet net) {
        List<String> first = tasks.stream().filter(t -> net.consumers.contains(t.nodeId()) && !designer.isCracking(t)).map(RowTask::nodeId).toList();
        if (net.belt != null || net.producers.isEmpty() || first.isEmpty() || first.size() == net.consumers.size()) {
            return Stream.of(net);
        }
        RowTask pump = new RowTask(BuildingSite.PUMP + pumps.size(), null, 1, 1, Map.of(), Map.of(), List.of(), Map.of());
        pumps.put(pump, net.item);
        ItemNet rest = net.copy();
        first.forEach(rest.consumers::remove);
        rest.consumers.add(pump.nodeId());
        ItemNet served = new ItemNet(net.item);
        served.producers.add(pump.nodeId());
        served.consumers.addAll(first);
        return Stream.of(rest, served);
    }

    int directTransfers() {
        return handedOver.size();
    }

    boolean handsOver() {
        return !handedOver.isEmpty();
    }

    /** Items that need belts. */
    Stream<ItemNet> solids() {
        return nets.stream().filter(n -> n.belt != null && !handedOver.contains(n));
    }

    Stream<ItemNet> fluids() {
        return nets.stream().filter(n -> n.belt == null);
    }

    /** Starts with the largest blocks that belts can serve, and splits the ones that belts cannot share out evenly. */
    private void divide(boolean isDirectAllowed, int width) {
        double area = tasks.stream().mapToDouble(t -> t.machines() * design(t).tilesPerMachine()).sum();
        int widest = Math.max(width, Math.min(WIDEST, (int) Math.sqrt(area * 1.5)));
        List<RowTask> open = new ArrayList<>(tasks);
        if (isDirectAllowed) {
            Map<String, RowTask> byId = new HashMap<>();
            tasks.forEach(t -> byId.put(t.nodeId(), t));
            List<DirectPairs.Pair<Transfer>> possible = solids().map(n -> transfer(n, byId, widest))
                    .flatMap(Optional::stream).sorted(Comparator.comparingDouble(t -> -t.value().rate())).toList();
            for (var pair : DirectPairs.select(possible)) {
                groups.add(pair.value().group());
                handedOver.add(pair.value().net());
                open.remove(byId.get(pair.maker()));
                open.remove(byId.get(pair.user()));
            }
        }
        for (RowTask task : open) {
            BlockDesign design = design(task);
            int largest = Math.max(1, Math.min(design.longestRow(), widest / task.width())) * design.rows().size();
            groups.add(new Group(Set.of(task.nodeId()), count -> count > task.machines() ? Optional.empty() : Optional.of(blocks(task, design, count)),
                    (task.machines() + largest - 1) / largest));
        }
        for (ItemNet net : solids().toList()) {
            groups.stream().filter(g -> g.nodes.stream().anyMatch(net.consumers::contains)).forEach(g -> split(g, net));
        }
    }

    private record Transfer(ItemNet net, Group group, double rate) {
    }

    /** Only geometrically feasible pairs with enough inserter and belt capacity compete. */
    private Optional<DirectPairs.Pair<Transfer>> transfer(ItemNet net, Map<String, RowTask> byId, int widest) {
        if (net.isSupplied || net.isDelivered || net.producers.size() != 1 || net.consumers.size() != 1) {
            return Optional.empty();
        }
        RowTask maker = byId.get(net.producers.iterator().next());
        RowTask user = byId.get(net.consumers.iterator().next());
        if (maker == null || user == null || maker == user || maker.outputs().size() != 1 || !maker.fluids().isEmpty() || !user.fluids().isEmpty()) {
            return Optional.empty();
        }
        DirectDesigner direct = new DirectDesigner(designer, pole, maker, user, net.item);
        var count = direct.fewestBlocks(widest);
        if (count.isEmpty()) return Optional.empty();
        Group group = new Group(Set.of(maker.nodeId(), user.nodeId()), c -> direct.blocks(c, widest), count.getAsInt());
        return Optional.of(new DirectPairs.Pair<>(maker.nodeId(), user.nodeId(),
                new Transfer(net, group, user.machines() * user.plannedRate(net.item, false))));
    }

    private void split(Group group, ItemNet net) {
        double least = shortage(net);
        int fewest = group.count;
        int best = fewest;
        for (int more = fewest + 1; more <= fewest + LARGEST_SPLIT && least > ACCEPTED_SHORTAGE; more++) {
            if (group.blocks.apply(more).isPresent()) {
                group.count = more;
                double shortage = shortage(net);
                if (shortage < least - ACCEPTED_SHORTAGE) {
                    least = shortage;
                    best = more;
                }
            }
        }
        group.count = best;
    }

    /** Part of the demand for an item that its belts cannot meet. */
    private double shortage(ItemNet net) {
        List<BeltLine> lines = BeltLinePlanner.plan(net, blocks(groups.stream()
                .filter(g -> g.nodes.stream().anyMatch(n -> net.producers.contains(n) || net.consumers.contains(n)))));
        return BeltLinePlanner.shortage(lines) / Math.max(1e-9, lines.stream().mapToDouble(l -> l.demand).sum());
    }

    /** Makes the blocks anew, each time without a place. */
    List<Block> blocks() {
        return Stream.concat(blocks(groups.stream()).stream(), pumps.entrySet().stream().map(p -> Block.pump(p.getKey(), p.getValue(), pole))).toList();
    }

    private static List<Block> blocks(Stream<Group> groups) {
        return groups.flatMap(g -> g.blocks.apply(g.count).orElseThrow().stream()).toList();
    }

    private List<Block> blocks(RowTask task, BlockDesign design, int count) {
        List<Block> blocks = new ArrayList<>();
        int left = task.machines();
        for (int open = count; open > 0; open--) {
            int machines = (left + open - 1) / open;
            blocks.add(Block.of(design, machines, pole));
            left -= machines;
        }
        return blocks;
    }

    private BlockDesign design(RowTask task) {
        return designs.computeIfAbsent(task.nodeId(), n -> findDesign(task));
    }

    private BlockDesign findDesign(RowTask task) {
        List<BlockDesign> possible = designer.compactDesigns(task).stream().filter(d -> d.rows().size() == 1 || task.machines() > 1).toList();
        return possible.stream().filter(d -> d.longestRow() > 0).findFirst().orElse(possible.getFirst());
    }
}
