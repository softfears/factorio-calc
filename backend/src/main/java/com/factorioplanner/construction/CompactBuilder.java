package com.factorioplanner.construction;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Packs a factory as tightly as belts allow: blocks of machines side by side, joined by the shortest belts that fit.
 * It arranges the blocks in many ways and tries to connect them, from the smallest arrangement on.
 */
final class CompactBuilder {

    /** With few blocks there is not much to try. */
    private static final int STEPS_PER_BLOCK = 1_000;
    /** Tiles around the blocks where belts can run. */
    private static final int EDGE = 3;
    private static final double ACCEPTED_SHORTAGE = 0.02;
    /** From here on there are too many belts to leave to chance: streams are divided and the blocks stand farther apart. */
    private static final int MANY_BLOCKS = 28;
    private static final int VERY_MANY_BLOCKS = 70;

    /** Larger factories become several equal ones side by side: the time to find a layout grows much faster than the factory. */
    private static final int LARGEST_MODULE = 100;
    /** Tiles taken by machines alone. */
    private static final long LARGEST_MODULE_AREA = 7_500;
    private static final int NARROWEST = 12;
    /** Free columns between modules. */
    private static final int MODULE_GAP = 2;

    /**
     * How hard to try. All of it is fixed, so that a plan always gives the same blueprint.
     *
     * @param gaps       free columns and rows between blocks, from the tightest
     * @param seeds      arrangements for each gap
     * @param steps      steps of all blocks together when looking for an arrangement
     * @param beltWeight tiles of area that one tile of belt counts as
     * @param searches   how often to look for a way for each end of a belt before giving up
     * @param atOnce     arrangements that are connected side by side
     * @param hopeless   gaps for which this many arrangements could not be connected are too narrow for the factory
     */
    private record Effort(int[][] gaps, int seeds, int steps, double beltWeight, int searches, int atOnce, int hopeless) {
        static final Effort SMALL = new Effort(new int[][]{{2, 1}, {3, 2}, {4, 2}, {4, 3}, {5, 4}, {7, 6}}, 16, 60_000, 4, 6, 8, 12);
        static final Effort LARGE = new Effort(new int[][]{{5, 4}, {7, 6}, {9, 8}, {12, 10}}, 4, 6_000_000, 10, 3, 4, 4);
        /** Tighter gaps never work out for so many belts, and finding that out takes long. */
        static final Effort HUGE = new Effort(new int[][]{{7, 6}, {9, 8}, {12, 10}, {15, 13}}, 4, 4_000_000, 10, 3, 4, 4);
    }

    /**
     * @param scarce    items that the machines make less of than they use
     * @param packLines belts that already carry packs for laboratories
     */
    record Result(BuildingSite site, List<ConstructedFactory.Port> ports, List<BuildWarnings.Station> stations, Set<ItemNet> scarce,
                  List<PackLine.End> packLines) {

        Result(BuildingSite site, List<ConstructedFactory.Port> ports, List<BuildWarnings.Station> stations, Set<ItemNet> scarce) {
            this(site, ports, stations, scarce, List.of());
        }

        /** The same factory with west and east exchanged. The game cannot build all of it that way, so it has to be turned back. */
        Result mirrored() {
            BuildingSite turned = new BuildingSite();
            site.entities().forEach(e -> turned.add(e.flipped(true, false)));
            return new Result(turned, ports.stream().map(ConstructedFactory.Port::mirrored).toList(), stations, scarce,
                    packLines.stream().map(PackLine.End::mirrored).toList());
        }
    }

    /** Placed blocks without belts between them. */
    private record Arrangement(int gap, List<Block> blocks, List<BeltLine> lines, List<ItemNet> fluids, int width, int height) {

        long area() {
            return (long) width * height;
        }
    }

    private final RowDesigner designer;
    private final List<RowTask> tasks;
    private final List<ItemNet> nets;
    private final Pole pole;
    private final int pipeReach;
    private final int width;

    CompactBuilder(RowDesigner designer, Collection<RowTask> tasks, List<ItemNet> nets, Pole pole, int pipeReach) {
        this(designer, tasks, nets, pole, pipeReach, NARROWEST);
    }

    /** @param width tiles that a row of machines may take even if the factory is small */
    CompactBuilder(RowDesigner designer, Collection<RowTask> tasks, List<ItemNet> nets, Pole pole, int pipeReach, int width) {
        this.width = width;
        this.designer = designer;
        this.tasks = List.copyOf(tasks);
        this.nets = nets;
        this.pole = pole;
        this.pipeReach = pipeReach;
    }

    /** @return {@code null} when no arrangement could be connected */
    Result build() {
        long area = tasks.stream().mapToLong(t -> (long) t.machines() * t.width() * t.height()).sum();
        if (area > LARGEST_MODULE_AREA) {
            return modules((int) Math.ceilDiv(area, LARGEST_MODULE_AREA));
        }
        List<BlockDivider> dividers = dividers();
        int count = dividers.getFirst().blocks().size();
        if (count > LARGEST_MODULE) {
            return modules(Math.ceilDiv(count, LARGEST_MODULE));
        }
        Effort effort = count > VERY_MANY_BLOCKS ? Effort.HUGE : count > MANY_BLOCKS ? Effort.LARGE : Effort.SMALL;
        List<Arrangement> waiting = new ArrayList<>(arrangements(dividers, effort));
        int[] failures = new int[effort.gaps().length];
        while (!waiting.isEmpty()) {
            List<Arrangement> tried = List.copyOf(waiting.subList(0, Math.min(effort.atOnce(), waiting.size())));
            waiting.subList(0, tried.size()).clear();
            // The first of them that works is the smallest, so those after it can stop.
            AtomicInteger first = new AtomicInteger(tried.size());
            List<Optional<Result>> results = IntStream.range(0, tried.size()).parallel().mapToObj(i -> {
                Optional<Result> result = connect(tried.get(i), effort, () -> first.get() < i);
                result.ifPresent(r -> first.accumulateAndGet(i, Math::min));
                return result;
            }).toList();
            if (first.get() < tried.size()) {
                return results.get(first.get()).orElseThrow();
            }
            tried.forEach(a -> failures[a.gap()]++);
            waiting.removeIf(a -> failures[a.gap()] >= effort.hopeless());
        }
        return null;
    }

    /** Builds a part of the factory and repeats it. Each part needs whole machines, so there may be a few more than planned. */
    private Result modules(int count) {
        List<RowTask> parts = tasks.stream().map(t -> t.share(count)).toList();
        Result module = new CompactBuilder(designer, parts, nets.stream().map(n -> n.part(count)).toList(), pole, pipeReach, width).build();
        if (module == null) {
            return null;
        }
        List<PlacedEntity> entities = List.copyOf(module.site().entities());
        int left = entities.stream().mapToInt(PlacedEntity::left).min().orElseThrow();
        int pitch = entities.stream().mapToInt(e -> e.left() + e.width()).max().orElseThrow() - left + MODULE_GAP;
        BuildingSite site = new BuildingSite();
        List<ConstructedFactory.Port> ports = new ArrayList<>();
        List<BuildWarnings.Station> stations = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            int shift = i * pitch;
            entities.forEach(e -> site.add(new PlacedEntity(e.name(), e.left() + shift, e.top(), e.width(), e.height(), e.direction(), e.details())));
            module.ports().forEach(p -> ports.add(new ConstructedFactory.Port(p.itemId(), p.isInput(), p.perSecond(), p.x() + shift, p.y())));
            stations.addAll(module.stations());
        }
        return new PowerGrid(site, pole).connect() ? new Result(site, ports, stations, module.scarce()) : null;
    }

    /** Different ways to divide the machines into blocks. A large factory gets only the one that leaves the fewest belts. */
    private List<BlockDivider> dividers() {
        List<BlockDivider> dividers = new ArrayList<>();
        StreamDivider streams = new StreamDivider(designer, tasks, nets, pole);
        if (streams.nets().size() > nets.size()) {
            dividers.add(new BlockDivider(designer, streams.tasks(), streams.nets(), pole, true, width));
            if (dividers.getFirst().blocks().size() > MANY_BLOCKS) {
                return dividers;
            }
        }
        dividers.add(new BlockDivider(designer, tasks, nets, pole, true, width));
        if (dividers.getLast().handsOver()) {
            dividers.add(new BlockDivider(designer, tasks, nets, pole, false, width));
        }
        return dividers;
    }

    /** From the smallest. */
    private static List<Arrangement> arrangements(List<BlockDivider> dividers, Effort effort) {
        return dividers.stream().flatMap(d -> IntStream.range(0, effort.gaps().length * effort.seeds()).parallel()
                .mapToObj(i -> arrange(d, effort, i / effort.seeds(), i % effort.seeds()))).sorted(Comparator.comparingLong(Arrangement::area)).toList();
    }

    private static Arrangement arrange(BlockDivider divider, Effort effort, int gap, int seed) {
        List<Block> blocks = divider.blocks();
        List<ItemNet> fluids = divider.fluids().toList();
        List<BeltLine> lines = divider.solids().flatMap(n -> BeltLinePlanner.plan(n, blocks).stream()).toList();
        new BlockPlacer(blocks, BlockPlacer.links(blocks, lines, fluids), effort.gaps()[gap][0], effort.gaps()[gap][1], effort.beltWeight(), seed)
                .place(Math.min(effort.steps() / blocks.size(), STEPS_PER_BLOCK * blocks.size()));
        return new Arrangement(gap, blocks, lines, fluids, blocks.stream().mapToInt(b -> b.left + b.width).max().orElseThrow(),
                blocks.stream().mapToInt(b -> b.top + b.height).max().orElseThrow());
    }

    private Optional<Result> connect(Arrangement arrangement, Effort effort, BooleanSupplier isUseless) {
        RoutingGrid grid = new RoutingGrid(arrangement.width() + 2 + 2 * EDGE, arrangement.height() + 2 * EDGE);
        BlockRouter router = new BlockRouter(grid, arrangement.blocks(), new Tile(EDGE, EDGE), arrangement.lines(), arrangement.fluids(), pipeReach, effort.searches());
        if (!router.route(isUseless)) {
            return Optional.empty();
        }
        BuildingSite site = new BuildingSite();
        arrangement.blocks().forEach(b -> b.build(site));
        List<ConstructedFactory.Port> ports = router.build(site);
        return new PowerGrid(site, pole).connect() ? Optional.of(new Result(site, ports, arrangement.blocks().stream().flatMap(b -> b.stations().stream()).toList(),
                scarce(arrangement.lines()))) : Optional.empty();
    }

    private static Set<ItemNet> scarce(List<BeltLine> lines) {
        return lines.stream().filter(l -> !l.net.isSupplied).collect(Collectors.groupingBy(l -> l.net.whole)).entrySet().stream()
                .filter(e -> BeltLinePlanner.shortage(e.getValue()) > ACCEPTED_SHORTAGE * e.getValue().stream().mapToDouble(l -> l.demand).sum())
                .map(Map.Entry::getKey).collect(Collectors.toSet());
    }
}
