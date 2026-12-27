package com.factorioplanner.construction;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Packs a factory as tightly as belts allow: blocks of machines side by side, joined by the shortest belts that fit.
 * It arranges the blocks in many ways and tries to connect them, from the smallest arrangement on.
 */
final class CompactBuilder {

    /** Tiles around the blocks where belts can run. */
    private static final int EDGE = 3;
    private static final double ACCEPTED_SHORTAGE = 0.02;
    /** Free columns and rows between blocks, from the tightest. */
    private static final int[][] GAPS = {{2, 1}, {3, 2}, {4, 2}, {4, 3}, {5, 4}, {7, 6}};
    private static final int SEEDS = 16;
    /** With many blocks each step takes longer, with few there is not much to try. */
    private static final int PLACING_STEPS = 60_000;
    private static final int STEPS_PER_BLOCK = 1_000;
    /** Fixed rather than the number of processors, so that a plan always gives the same blueprint. */
    private static final int TRIED_AT_ONCE = 8;
    /** Gaps for which this many arrangements could not be connected are too narrow for the factory. */
    private static final int HOPELESS = 12;

    /** @param scarce items that the machines make less of than they use */
    record Result(BuildingSite site, List<ConstructedFactory.Port> ports, List<BuildWarnings.Station> stations, Set<ItemNet> scarce, long area) {
    }

    /** Placed blocks without belts between them. */
    private record Arrangement(int gap, List<Block> blocks, List<BeltLine> lines, int width, int height) {

        long area() {
            return (long) width * height;
        }
    }

    private final RowDesigner designer;
    private final List<RowTask> tasks;
    private final List<ItemNet> nets;
    private final List<ItemNet> fluids;
    private final Pole pole;
    private final int pipeReach;

    CompactBuilder(RowDesigner designer, Collection<RowTask> tasks, List<ItemNet> nets, Pole pole, int pipeReach) {
        this.designer = designer;
        this.tasks = List.copyOf(tasks);
        this.nets = nets;
        this.fluids = nets.stream().filter(n -> n.belt == null).toList();
        this.pole = pole;
        this.pipeReach = pipeReach;
    }

    /** @return {@code null} when no arrangement could be connected */
    Result build() {
        List<Arrangement> waiting = new ArrayList<>(arrangements());
        int[] failures = new int[GAPS.length];
        while (!waiting.isEmpty()) {
            List<Arrangement> tried = List.copyOf(waiting.subList(0, Math.min(TRIED_AT_ONCE, waiting.size())));
            waiting.subList(0, tried.size()).clear();
            List<Result> results = tried.stream().parallel().map(this::connect).toList();
            Result best = results.stream().filter(Objects::nonNull).min(Comparator.comparingLong(Result::area)).orElse(null);
            if (best != null) {
                return best;
            }
            tried.forEach(a -> failures[a.gap()]++);
            waiting.removeIf(a -> failures[a.gap()] >= HOPELESS);
        }
        return null;
    }

    /** From the smallest. */
    private List<Arrangement> arrangements() {
        List<BlockDivider> dividers = new ArrayList<>(List.of(new BlockDivider(designer, tasks, nets, pole, true)));
        if (dividers.getFirst().handsOver()) {
            dividers.add(new BlockDivider(designer, tasks, nets, pole, false));
        }
        return dividers.stream().flatMap(d -> IntStream.range(0, GAPS.length * SEEDS).parallel().mapToObj(i -> arrange(d, i / SEEDS, i % SEEDS)))
                .sorted(Comparator.comparingLong(Arrangement::area)).toList();
    }

    private Arrangement arrange(BlockDivider divider, int gap, int seed) {
        List<Block> blocks = divider.blocks();
        List<BeltLine> lines = divider.solids().flatMap(n -> BeltLinePlanner.plan(n, blocks).stream()).toList();
        new BlockPlacer(blocks, BlockPlacer.links(blocks, lines, fluids), GAPS[gap][0], GAPS[gap][1], seed).place(Math.min(PLACING_STEPS / blocks.size(), STEPS_PER_BLOCK * blocks.size()));
        return new Arrangement(gap, blocks, lines, blocks.stream().mapToInt(b -> b.left + b.width).max().orElseThrow(),
                blocks.stream().mapToInt(b -> b.top + b.height).max().orElseThrow());
    }

    private Result connect(Arrangement arrangement) {
        RoutingGrid grid = new RoutingGrid(arrangement.width() + 2 + 2 * EDGE, arrangement.height() + 2 * EDGE);
        BlockRouter router = new BlockRouter(grid, arrangement.blocks(), new Tile(EDGE, EDGE), arrangement.lines(), fluids, pipeReach);
        if (!router.route()) {
            return null;
        }
        BuildingSite site = new BuildingSite();
        arrangement.blocks().forEach(b -> b.build(site));
        List<ConstructedFactory.Port> ports = router.build(site);
        return new PowerGrid(site, pole).connect() ? new Result(site, ports, arrangement.blocks().stream().flatMap(b -> b.stations().stream()).toList(),
                scarce(arrangement.lines()), site.area()) : null;
    }

    private static Set<ItemNet> scarce(List<BeltLine> lines) {
        return lines.stream().filter(l -> !l.net.isSupplied).collect(Collectors.groupingBy(l -> l.net)).entrySet().stream()
                .filter(e -> BeltLinePlanner.shortage(e.getValue()) > ACCEPTED_SHORTAGE * e.getValue().stream().mapToDouble(l -> l.demand).sum())
                .map(Map.Entry::getKey).collect(Collectors.toSet());
    }
}
