package com.factorioplanner.construction;

import com.factorioplanner.production.Compactness;
import com.factorioplanner.production.BusSide;
import com.factorioplanner.production.LogisticsSettings;
import com.factorioplanner.production.PackBlockStyle;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/** Designs the areas of a factory with a main bus, arranges them along it in several ways and keeps the smallest factory in which no area starves. */
final class BusDesigner {

    private static final int FAILURES_ACCEPTED = 40;
    private static final int MARGIN = 30;
    /** Arrangements for each depth. */
    private static final int ATTEMPTS = 8;
    /** With areas next to the bus only, which usually turns out the smallest once free space is gone. */
    private static final int MOST_ATTEMPTS = 24;
    /** Tiles that a row of machines may take even in a small area. */
    private static final int AREA_ROW = 12;
    /** How much larger than the smallest factory one may be in which no area starves while the others fill their belts. */
    private static final double ROOM_FOR_FAIRNESS = 1.1;
    /** Smaller differences between the shortages of two arrangements do not count. */
    private static final double SHORTAGE_STEP = 0.05;

    private final RowDesigner designer;
    private final Pole pole;
    private final int pipeReach;
    private final BusSide side;
    private final Compactness compactness;
    /** {@code null} without packs. */
    private final PackBlock packBlock;
    /** {@code null} when nothing but packs is made. */
    private final BusModulePlanner planner;
    private final List<ItemNet> nets;
    private final UnaryOperator<CompactBuilder.Result> press;
    /** The areas are whole factories that make packs, not single steps. */
    private final boolean hasFactories;

    /**
     * @param packs science packs, in the order in which they stand at the end of the bus
     * @param press takes free space out of a factory
     */
    BusDesigner(RowDesigner designer, Collection<RowTask> tasks, List<ItemNet> nets, List<String> packs, Pole pole, int pipeReach, LogisticsSettings choices,
                UnaryOperator<CompactBuilder.Result> press) {
        this.press = press;
        this.compactness = choices.compactness();
        this.designer = designer;
        this.nets = nets;
        this.pole = pole;
        this.pipeReach = pipeReach;
        this.side = choices.busSide();
        this.hasFactories = choices.packBlockStyle() == PackBlockStyle.FACTORIES
                && tasks.stream().anyMatch(t -> t.outputs().keySet().stream().anyMatch(packs::contains));
        if (hasFactories) {
            this.packBlock = null;
            this.planner = new BusModulePlanner(new MiniFactories(tasks, nets, packs));
            return;
        }
        List<RowTask> packMakers = tasks.stream().filter(t -> PackBlock.belongs(t, nets, packs)).toList();
        List<RowTask> others = tasks.stream().filter(t -> !packMakers.contains(t)).toList();
        this.packBlock = packMakers.isEmpty() ? null : new PackBlock(designer, packMakers, others.isEmpty() ? nets : atEndOfBus(packMakers), packs, pole, pipeReach,
                choices.packBlockStyle(), compactness);
        this.planner = others.isEmpty() ? null : new BusModulePlanner(others, packBlock == null ? nets : alongBus(packMakers));
    }

    // --- streams on both sides of the end of the bus ---------------------------------------------

    private static double needed(ItemNet net, List<RowTask> packMakers) {
        return packMakers.stream().filter(t -> net.consumers.contains(t.nodeId())).mapToDouble(t -> PlanReader.rate(t, net.item, false)).sum();
    }

    /** What packs are made of leaves the bus at its end, as if it were a product. */
    private List<ItemNet> alongBus(List<RowTask> packMakers) {
        Set<String> makers = packMakers.stream().map(RowTask::nodeId).collect(Collectors.toSet());
        Map<String, Integer> belts = packBlock.beltsNeeded();
        List<ItemNet> along = new ArrayList<>();
        for (ItemNet net : nets) {
            if (net.producers.stream().anyMatch(makers::contains)) {
                continue;
            }
            ItemNet left = net.copy();
            if (left.consumers.removeAll(makers)) {
                left.delivery += needed(net, packMakers);
                left.isDelivered = true;
            }
            left.beltsAtEnd = left.isDelivered ? belts.getOrDefault(net.item, 0) : 0;
            along.add(left);
        }
        return along;
    }

    /** What comes out of the bus: ingredients of packs, and products that only pass the block. */
    private List<ItemNet> atEndOfBus(List<RowTask> packMakers) {
        List<ItemNet> end = new ArrayList<>();
        Set<String> makers = packMakers.stream().map(RowTask::nodeId).collect(Collectors.toSet());
        for (ItemNet net : nets) {
            double needed = needed(net, packMakers);
            boolean isMade = packMakers.stream().anyMatch(t -> net.producers.contains(t.nodeId()));
            if (needed == 0 && !net.isDelivered) {
                continue;
            }
            ItemNet local = net.copy();
            local.consumers.retainAll(makers);
            local.isSupplied = !isMade;
            local.supply = isMade ? 0 : needed + net.delivery;
            end.add(local);
        }
        return end;
    }

    // --- layout ----------------------------------------------------------------------------------

    /** @return {@code null} when some area cannot be connected */
    CompactBuilder.Result build() {
        if (planner == null) {
            return packBlock.build(List.of(), side);
        }
        CompactBuilder.Result bus = bus();
        if (bus == null || packBlock == null) {
            return bus;
        }
        CompactBuilder.Result block = packBlock.build(bus.ports().stream().filter(p -> !p.isInput()).toList(), side);
        return block == null ? null : join(bus, block);
    }

    /** Sets the block for packs down right below the last belts of the bus. */
    private CompactBuilder.Result join(CompactBuilder.Result bus, CompactBuilder.Result block) {
        BuildingSite site = bus.site();
        int below = site.entities().stream().mapToInt(e -> e.top() + e.height()).max().orElse(0);
        block.site().entities().forEach(e -> site.add(e.moved(0, below)));
        List<ConstructedFactory.Port> ports = new ArrayList<>(bus.ports().stream().filter(ConstructedFactory.Port::isInput).toList());
        block.ports().stream().filter(p -> !p.isInput())
                .forEach(p -> ports.add(new ConstructedFactory.Port(p.itemId(), false, p.perSecond(), p.x(), p.y() + below, p.edge())));
        List<BuildWarnings.Station> stations = Stream.concat(bus.stations().stream(), block.stations().stream()).toList();
        Set<ItemNet> scarce = new HashSet<>(bus.scarce());
        block.scarce().forEach(n -> nets.stream().filter(w -> w.item.equals(n.item)).forEach(scarce::add));
        return new PowerGrid(site, pole).connect() ? new CompactBuilder.Result(site, ports, stations, scarce) : null;
    }

    /** @return the bus with its areas, {@code null} when some of them cannot be connected */
    private CompactBuilder.Result bus() {
        List<BusModule> modules = connectedModules();
        if (modules == null) {
            return null;
        }
        List<ItemNet> shared = planner.nets.stream().filter(planner::isShared).toList();
        List<Arrangement> arrangements = Arrays.stream(depths()).boxed()
                .flatMap(depth -> {
                    BusSchedule schedule = new BusSchedule(modules, shared, side, depth);
                    return IntStream.range(0, compactness == Compactness.TIGHTEST && depth == 0 ? MOST_ATTEMPTS : ATTEMPTS).mapToObj(schedule::bands);
                // Different seeds and depths often give the same ordered bands.
                // Keep the first occurrence before starting expensive routing.
                }).distinct().toList().parallelStream()
                .map(bands -> {
                    BusBuilder builder = new BusBuilder(shared, nets, compactness == Compactness.LOOSE, compactness == Compactness.TIGHTEST, pole, pipeReach);
                    try {
                        CompactBuilder.Result bus = builder.build(bands);
                        return bus == null ? null : new Arrangement(bus, room(compactness == Compactness.TIGHTEST ? press.apply(bus) : bus), builder.shortage());
                    } catch (BusRoutingException impossible) {
                        // This schedule has no legal position for a connection. Other schedules
                        // may still fit; do not discard all of them or hide genuine invariant failures.
                        return null;
                    }
                }).filter(Objects::nonNull).toList();
        double largest = arrangements.stream().mapToLong(Arrangement::room).min().orElse(0) * ROOM_FOR_FAIRNESS;
        return arrangements.stream().filter(a -> a.room <= largest)
                .min(Comparator.comparingLong((Arrangement a) -> Math.round(a.shortage / SHORTAGE_STEP)).thenComparingLong(Arrangement::room)
                        .thenComparingInt(a -> CompactBuilder.transportCost(a.bus())))
                .map(Arrangement::bus).orElse(null);
    }

    /** @param shortage see {@link BusBuilder#shortage} */
    private record Arrangement(CompactBuilder.Result bus, long room, double shortage) {
    }

    /** Columns beside the bus that areas may take one behind another. Every level also tries what the one before it does. */
    private int[] depths() {
        return switch (compactness) {
            case LOOSE, NORMAL -> new int[]{0};
            case TIGHT, TIGHTEST -> new int[]{0, 50, 60, 70};
        };
    }

    /** Area with a strip around it, so of two factories that are equally large the less elongated one wins. */
    private static long room(CompactBuilder.Result result) {
        List<PlacedEntity> entities = result.site().entities();
        Area bounds = Area.around(entities);
        return (long) (bounds.width() + MARGIN) * (bounds.height() + MARGIN);
    }

    private List<BusModule> connectedModules() {
        Map<String, CompactBuilder.Result> known = new HashMap<>();
        for (int failures = 0; failures < FAILURES_ACCEPTED; failures++) {
            List<BusModule> modules = planner.modules();
            modules.stream().filter(m -> !known.containsKey(m.key())).toList().parallelStream().forEach(m -> m.result =
                    new CompactBuilder(designer, m.tasks, m.nets, pole, pipeReach, AREA_ROW, hasFactories ? compactness : Compactness.NORMAL, null).build());
            modules.forEach(m -> {
                if (m.result != null) {
                    known.put(m.key(), m.result);
                }
                m.result = known.get(m.key());
            });
            List<BusModule> failed = modules.stream().filter(m -> m.result == null).toList();
            if (failed.isEmpty()) {
                return modules;
            }
            for (BusModule module : failed) {
                if (!planner.simplify(module)) {
                    return null;
                }
            }
        }
        return null;
    }
}
