package com.factorioplanner.construction;

import com.factorioplanner.production.Compactness;

import java.util.ArrayList;
import java.util.Arrays;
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
    static final int NARROWEST = 12;
    /** Additional tiles between blocks in a loose factory. */
    private static final int ROOM = 3;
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
     * @param patience   seams that may fail one after the other when squeezing; 0 to leave the arrangement as it is
     */
    private record Effort(int[][] gaps, int seeds, int steps, double beltWeight, int searches, int atOnce, int hopeless, int patience) {
        static final Effort SMALL = new Effort(new int[][]{{2, 1}, {3, 2}, {4, 2}, {4, 3}, {5, 4}, {7, 6}}, 16, 60_000, 4, 6, 8, 12, 0);
        static final Effort LARGE = new Effort(new int[][]{{5, 4}, {7, 6}, {9, 8}, {12, 10}}, 4, 6_000_000, 10, 3, 4, 4, 0);
        /** Tighter gaps never work out for so many belts, and finding that out takes long. */
        static final Effort HUGE = new Effort(new int[][]{{7, 6}, {9, 8}, {12, 10}, {15, 13}}, 4, 4_000_000, 10, 3, 4, 4, 0);

        /** Belts may be long, but there is room to walk between the machines. */
        Effort roomy() {
            int[][] wider = Arrays.stream(gaps).map(gap -> new int[]{gap[0] + ROOM, gap[1] + ROOM}).toArray(int[][]::new);
            return new Effort(wider, seeds, steps, beltWeight, searches, atOnce, hopeless, patience);
        }

        /**
         * Squeezing takes the gaps away, but it cannot take belts away. So short belts count for more here.
         * The tightest one tries everything that the other one tries and then goes on, so it never ends up larger.
         */
        static Effort squeezed(int blocks, boolean isTightest) {
            int more = isTightest ? 2 : 1;
            return blocks > MANY_BLOCKS
                    ? new Effort(new int[][]{{5, 4}, {7, 6}, {9, 8}, {12, 10}, {15, 13}}, 4 * more, 16_000_000, 20, 3, 4, 4, 12 * more)
                    : new Effort(new int[][]{{4, 3}, {5, 4}, {7, 6}}, 16 * more, 600_000, 8, 6, 8, 16, 12 * more);
        }
    }

    /**
     * @param scarce items that the machines make less of than they use
     */
    record Result(BuildingSite site, List<ConstructedFactory.Port> ports, List<BuildWarnings.Station> stations, Set<ItemNet> scarce) {

        /** The same factory with west and east exchanged. The game cannot build all of it that way, so it has to be turned back. */
        Result mirrored() {
            BuildingSite turned = new BuildingSite();
            site.entities().forEach(e -> turned.add(e.flipped(true, false)));
            site.rooms().forEach(r -> turned.rooms().add(r.mirrored()));
            return new Result(turned, ports.stream().map(ConstructedFactory.Port::mirrored).toList(), stations, scarce);
        }
    }

    /** Placed blocks without belts between them. */
    private record Arrangement(int gap, List<Block> blocks, List<BeltLine> lines, List<ItemNet> fluids, int width, int height, int transfers) {

        long area() {
            return (long) width * height;
        }
    }

    // A divider describes the recipe groups. Each seed still gets independent mutable blocks.
    private List<BlockDivider> prepared;

    private final RowDesigner designer;
    private final List<RowTask> tasks;
    private final List<ItemNet> nets;
    private final Pole pole;
    private final int pipeReach;
    private final int width;
    private final Compactness compactness;
    private final RobotNeeds robots;
    private final boolean isWhole;

    CompactBuilder(RowDesigner designer, Collection<RowTask> tasks, List<ItemNet> nets, Pole pole, int pipeReach, int width) {
        this(designer, tasks, nets, pole, pipeReach, width, Compactness.NORMAL, null, false);
    }

    /**
     * @param width    tiles that a row of machines may take even if the factory is small
     * @param robots   what a squeezed factory has to keep room for; {@code null} for nothing
     */
    CompactBuilder(RowDesigner designer, Collection<RowTask> tasks, List<ItemNet> nets, Pole pole, int pipeReach, int width, Compactness compactness,
                   RobotNeeds robots) {
        this(designer, tasks, nets, pole, pipeReach, width, compactness, robots, true);
    }

    /** @param isWhole whether it is all of the factory, and not an area of a main bus */
    private CompactBuilder(RowDesigner designer, Collection<RowTask> tasks, List<ItemNet> nets, Pole pole, int pipeReach, int width, Compactness compactness,
                           RobotNeeds robots, boolean isWhole) {
        this.width = width;
        this.compactness = compactness;
        this.robots = robots;
        this.isWhole = isWhole;
        this.designer = designer;
        this.tasks = List.copyOf(tasks);
        this.nets = nets;
        this.pole = pole;
        this.pipeReach = pipeReach;
    }

    /** @return {@code null} when no arrangement could be connected */
    Result build() {
        int count = modules();
        return count > 1 ? modules(count) : buildOne();
    }

    /** How many equal parts this factory is made of. */
    int modules() {
        long area = tasks.stream().mapToLong(t -> (long) t.machines() * t.width() * t.height()).sum();
        if (area > LARGEST_MODULE_AREA) {
            return (int) Math.ceilDiv(area, LARGEST_MODULE_AREA);
        }
        return Math.ceilDiv(dividers().getFirst().blocks().size(), LARGEST_MODULE);
    }

    private Result buildOne() {
        List<BlockDivider> dividers = dividers();
        int count = dividers.getFirst().blocks().size();
        Effort effort = count > VERY_MANY_BLOCKS ? Effort.HUGE : count > MANY_BLOCKS ? Effort.LARGE : Effort.SMALL;
        if (compactness.compareTo(Compactness.TIGHT) < 0) {
            return buildFirst(dividers, compactness == Compactness.LOOSE ? effort.roomy() : effort);
        }
        Result squeezed = buildSqueezed(dividers, Effort.squeezed(count, compactness == Compactness.TIGHTEST));
        if (squeezed != null && robots == null) {
            return squeezed;
        }
        // Chests for the robots stand on free tiles beside machines. Better a few more tiles than robots without plates.
        Result first = buildFirst(dividers, effort);
        return squeezed == null || first != null && offers(first) > offers(squeezed) ? first : squeezed;
    }

    private int offers(Result result) {
        return robots == null ? 0 : robots.offers().applyAsInt(result);
    }

    /** The smallest arrangement that can be connected. */
    private Result buildFirst(List<BlockDivider> dividers, Effort effort) {
        List<Arrangement> waiting = new ArrayList<>(arrangements(dividers, effort, IntStream.range(0, effort.gaps().length)));
        int[] failures = new int[effort.gaps().length];
        while (!waiting.isEmpty()) {
            List<Arrangement> tried = List.copyOf(waiting.subList(0, Math.min(effort.atOnce(), waiting.size())));
            waiting.subList(0, tried.size()).clear();
            // Estimated size can differ once the routes and poles are placed. For the whole
            // factory, finish one additional candidate in the same batch and compare actual sizes.
            int extra = isWhole && robots == null ? 1 : 0;
            AtomicInteger first = new AtomicInteger(tried.size());
            List<Optional<Result>> results = IntStream.range(0, tried.size()).parallel().mapToObj(i -> {
                Optional<Result> result = connect(tried.get(i), effort, () -> first.get() + extra < i);
                result.ifPresent(r -> first.accumulateAndGet(i, Math::min));
                return result;
            }).toList();
            if (first.get() < tried.size()) {
                return results.subList(first.get(), Math.min(first.get() + extra + 1, results.size())).stream()
                        .flatMap(Optional::stream).min(Comparator.comparingInt((Result r) -> r.scarce().size())
                                .thenComparingLong(CompactBuilder::area).thenComparingInt(CompactBuilder::transportCost).thenComparingInt(r -> r.site().entities().size())).orElseThrow();
            }
            tried.forEach(a -> failures[a.gap()]++);
            waiting.removeIf(a -> failures[a.gap()] >= effort.hopeless());
        }
        return null;
    }

    /** Connects several arrangements, makes each as small as it goes and takes the smallest. */
    private Result buildSqueezed(List<BlockDivider> dividers, Effort effort) {
        for (int gap = 0; gap < effort.gaps().length; gap++) {
            Optional<Result> smallest = arrangements(dividers, effort, IntStream.of(gap)).parallelStream().map(a -> connect(a, effort, () -> false))
                    .flatMap(Optional::stream).min(Comparator.comparingInt((Result r) -> -offers(r))
                            .thenComparingInt(r -> r.scarce().size()).thenComparingLong(CompactBuilder::area)
                            .thenComparingInt(CompactBuilder::transportCost));
            if (smallest.isPresent()) {
                return smallest.get();
            }
        }
        return null;
    }

    /** Count a splitter or underground pair as one piece of additional logistics. */
    static int transportCost(Result result) {
        int cost = 0;
        for (PlacedEntity entity : result.site().entities()) {
            if (entity.name().endsWith("splitter") || entity.details() instanceof PlacedEntity.UndergroundEnd end && end.isEntrance()) cost++;
        }
        return cost;
    }

    private static long area(Result result) {
        return Area.around(result.site().entities()).tileCount();
    }

    /** One of several equal parts. Each needs whole machines, so together there may be a few more than planned. */
    Result part(int count) {
        if (count == 1) {
            return buildOne();
        }
        List<ItemNet> shares = nets.stream().map(n -> n.part(count)).toList();
        List<RowTask> parts = RushSupply.inParts(tasks.stream().map(t -> t.share(count)).toList(), shares);
        return new CompactBuilder(designer, parts, shares, pole, pipeReach, width, compactness, robots, isWhole).build();
    }

    /** Builds a part of the factory and repeats it. */
    private Result modules(int count) {
        Result module = part(count);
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
            module.site().rooms().forEach(r -> site.rooms().add(r.moved(shift, 0)));
            module.ports().forEach(p -> ports.add(new ConstructedFactory.Port(p.itemId(), p.isInput(), p.perSecond(), p.x() + shift, p.y())));
            stations.addAll(module.stations());
        }
        site.reserveRooms();
        boolean hasPower = new PowerGrid(site, pole).connect();
        site.releaseReserved();
        return hasPower ? new Result(site, ports, stations, module.scarce()) : null;
    }

    /** Different ways to divide the machines into blocks. A large factory gets only the one that leaves the fewest belts. */
    private List<BlockDivider> dividers() {
        if (prepared == null) prepared = createDividers();
        return prepared;
    }

    private List<BlockDivider> createDividers() {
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
    private static List<Arrangement> arrangements(List<BlockDivider> dividers, Effort effort, IntStream gaps) {
        int[] seeds = gaps.flatMap(gap -> IntStream.range(0, effort.seeds()).map(seed -> gap * effort.seeds() + seed)).toArray();
        // A flatMap would consume each inner stream sequentially. Collect the independent seeds in
        // encounter order so equal areas still prefer the same divider, gap and seed.
        List<Arrangement> candidates = new ArrayList<>();
        for (BlockDivider divider : dividers) {
            candidates.addAll(Arrays.stream(seeds).parallel()
                    .mapToObj(i -> arrange(divider, effort, i / effort.seeds(), i % effort.seeds())).toList());
        }
        candidates.sort(Comparator.comparingLong(Arrangement::area)
                .thenComparing(Comparator.comparingInt(Arrangement::transfers).reversed()));
        return candidates;
    }

    private static Arrangement arrange(BlockDivider divider, Effort effort, int gap, int seed) {
        List<Block> blocks = divider.blocks();
        List<ItemNet> fluids = divider.fluids().toList();
        List<BeltLine> lines = divider.solids().flatMap(n -> BeltLinePlanner.plan(n, blocks).stream()).toList();
        new BlockPlacer(blocks, BlockPlacer.links(blocks, lines, fluids), effort.gaps()[gap][0], effort.gaps()[gap][1], effort.beltWeight(), seed)
                .place(Math.min(effort.steps() / blocks.size(), (effort.patience() > 0 ? 10 : 1) * STEPS_PER_BLOCK * blocks.size()));
        return new Arrangement(gap, blocks, lines, fluids, blocks.stream().mapToInt(b -> b.left + b.width).max().orElseThrow(),
                blocks.stream().mapToInt(b -> b.top + b.height).max().orElseThrow(), divider.directTransfers());
    }

    private Optional<Result> connect(Arrangement arrangement, Effort effort, BooleanSupplier isUseless) {
        RoutingGrid grid = new RoutingGrid(arrangement.width() + 2 + 2 * EDGE, arrangement.height() + 2 * EDGE);
        Tile offset = new Tile(EDGE, EDGE);
        BlockRouter router = new BlockRouter(grid, arrangement.blocks(), offset, arrangement.lines(), arrangement.fluids(), pipeReach, effort.searches());
        if (!router.route(isUseless)) {
            return Optional.empty();
        }
        if (effort.patience() > 0) {
            if (robots != null) {
                router.add(RoboportRooms.find(robots.roboport(), grid, arrangement.blocks(), offset));
            }
            router = new Squeezer(router, router.blocks(), offset).squeeze(effort.patience());
        }
        BuildingSite site = new BuildingSite();
        router.blocks().stream().filter(Block::isEmpty).forEach(b -> site.rooms().add(b.ground()));
        site.reserveRooms();
        arrangement.blocks().forEach(b -> b.build(site));
        List<ConstructedFactory.Port> ports = router.build(site, isWhole);
        boolean hasPower = new PowerGrid(site, pole).connect();
        site.releaseReserved();
        return hasPower ? Optional.of(new Result(site, ports, arrangement.blocks().stream().flatMap(b -> b.stations().stream()).toList(),
                scarce(arrangement.lines()))) : Optional.empty();
    }

    static Set<ItemNet> scarce(List<BeltLine> lines) {
        return lines.stream().filter(l -> !l.net.isSupplied).collect(Collectors.groupingBy(l -> l.net.whole)).entrySet().stream()
                .filter(e -> BeltLinePlanner.shortage(e.getValue()) > ACCEPTED_SHORTAGE * e.getValue().stream().mapToDouble(l -> l.demand).sum())
                .map(Map.Entry::getKey).collect(Collectors.toSet());
    }
}
