package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.production.BusSide;
import com.factorioplanner.production.Compactness;
import com.factorioplanner.production.PackBlockStyle;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * The machines for science packs in one block right below the main bus. The belts of the bus run straight into it, and
 * kinds that need the same item share a belt, so nothing has to be led around the machines.
 */
final class PackBlock {

    /** Free columns and rows between groups of machines, from the tightest. */
    private static final int[][] GAPS = {{2, 1}, {2, 2}, {3, 2}, {4, 3}, {5, 4}, {7, 6}, {9, 8}, {12, 11}, {16, 14}};
    /** Rows above the machines in which the belts of the bus change places. */
    private static final int[] HEADS = {3, 6, 10, 15, 22};
    /** Arrangements for each pair of them. */
    private static final int SEEDS = 6;
    private static final int EDGE = 3;
    private static final int NARROWEST_ROW = 12;
    private static final int AT_ONCE = 8;
    /** With these gaps so many arrangements could not be connected that others will not be either. */
    private static final int HOPELESS = 8;
    private static final int SEARCHES = 5;
    private static final int STEPS_PER_BLOCK = 1_000;
    private static final int STEPS = 60_000;
    /** Tiles of area that one tile of belt counts as. */
    private static final double BELT_WEIGHT = 4;

    /**
     * Groups of machines in their places, without belts between them.
     *
     * @param margin free columns to the west and to the east
     */
    private record Arrangement(int gap, int head, int margin, List<Block> blocks, List<BeltLine> lines, List<ItemNet> fluids, int width, int height) {

        long area() {
            return (long) (width + 2 * margin) * (head + height + EDGE);
        }
    }

    private final List<RowTask> tasks;
    private final List<ItemNet> nets;
    private final List<String> packs;
    private final Pole pole;
    private final int pipeReach;
    private final PackBlockStyle style;
    private final Compactness compactness;
    private final BlockDivider divider;

    /**
     * @param tasks machines that make packs
     * @param nets  streams of these machines, and whatever else has to get from the bus to the other side
     * @param packs in the order in which they stand
     */
    PackBlock(RowDesigner designer, Collection<RowTask> tasks, List<ItemNet> nets, List<String> packs, Pole pole, int pipeReach, PackBlockStyle style,
              Compactness compactness) {
        this.packs = packs;
        this.tasks = tasks.stream().sorted(Comparator.comparingInt(this::rank)).toList();
        this.nets = nets;
        this.pole = pole;
        this.pipeReach = pipeReach;
        this.style = style;
        this.compactness = compactness;
        this.divider = new BlockDivider(designer, this.tasks, nets, pole, true, longestRow());
    }

    /** Whether something makes a pack that no machine of the factory uses. */
    static boolean belongs(RowTask task, List<ItemNet> nets, List<String> packs) {
        return task.outputs().keySet().stream().anyMatch(packs::contains)
                && nets.stream().filter(n -> n.producers.contains(task.nodeId())).allMatch(n -> n.consumers.isEmpty());
    }

    private int rank(RowTask task) {
        return task.outputs().keySet().stream().mapToInt(packs::indexOf).filter(i -> i >= 0).min().orElse(packs.size());
    }

    /** In a regular block every kind has two rows as far as that is possible. */
    private int longestRow() {
        return style == PackBlockStyle.PUZZLE ? NARROWEST_ROW : Math.clamp(tasks.stream().mapToInt(t -> Math.ceilDiv(t.machines(), 2) * t.width()).max().orElse(0),
                NARROWEST_ROW, BlockDivider.WIDEST);
    }

    /** Belts that the block takes from the bus, by item. */
    Map<String, Integer> beltsNeeded() {
        Map<String, Integer> belts = new HashMap<>();
        lines(divider.blocks()).stream().filter(l -> l.isSupplied).forEach(l -> belts.merge(l.net.item, 1, Integer::sum));
        return belts;
    }

    private List<BeltLine> lines(List<Block> blocks) {
        return divider.solids().flatMap(n -> BeltLinePlanner.plan(n, blocks).stream()).toList();
    }

    /**
     * @param entrances ends of the bus. Without any, belts may enter anywhere
     * @return a block that begins in row 0, in the columns of the bus; {@code null} when it cannot be connected
     */
    CompactBuilder.Result build(List<Port> entrances, BusSide side) {
        List<Arrangement> waiting = new ArrayList<>(arrangements());
        Map<Integer, Integer> failures = new HashMap<>();
        while (!waiting.isEmpty()) {
            List<Arrangement> tried = List.copyOf(waiting.subList(0, Math.min(AT_ONCE, waiting.size())));
            waiting.subList(0, tried.size()).clear();
            // The first of them that works is the smallest, so those after it can stop.
            AtomicInteger first = new AtomicInteger(tried.size());
            List<Optional<CompactBuilder.Result>> results = IntStream.range(0, tried.size()).parallel().mapToObj(i -> {
                Optional<CompactBuilder.Result> result = connect(tried.get(i), entrances, side, () -> first.get() < i);
                result.ifPresent(r -> first.accumulateAndGet(i, Math::min));
                return result;
            }).toList();
            if (first.get() < tried.size()) {
                return results.get(first.get()).orElseThrow();
            }
            tried.forEach(a -> failures.merge(key(a), 1, Integer::sum));
            waiting.removeIf(a -> failures.getOrDefault(key(a), 0) >= HOPELESS);
        }
        return null;
    }

    private static int key(Arrangement arrangement) {
        return arrangement.gap() * HEADS.length + arrangement.head();
    }

    // --- arrangement -----------------------------------------------------------------------------

    /** From the smallest. */
    private List<Arrangement> arrangements() {
        int tightest = switch (compactness) {
            case LOOSE -> 6;
            case NORMAL -> 4;
            case TIGHT, TIGHTEST -> 0;
        };
        return IntStream.range(tightest, GAPS.length).boxed().flatMap(gap -> IntStream.range(0, SEEDS).parallel().mapToObj(seed -> arrange(gap, seed)))
                .flatMap(a -> IntStream.of(HEADS).mapToObj(head -> new Arrangement(a.gap(), head, a.margin(), a.blocks(), a.lines(), a.fluids(), a.width(), a.height())))
                .sorted(Comparator.comparingLong(Arrangement::area)).toList();
    }

    private Arrangement arrange(int gap, int seed) {
        List<Block> blocks = divider.blocks();
        List<ItemNet> fluids = divider.fluids().toList();
        List<BeltLine> lines = lines(blocks);
        if (style == PackBlockStyle.PUZZLE) {
            new BlockPlacer(blocks, BlockPlacer.links(blocks, lines, fluids), GAPS[gap][0], GAPS[gap][1], BELT_WEIGHT, seed)
                    .place(Math.min(STEPS / blocks.size(), STEPS_PER_BLOCK * blocks.size()));
        } else {
            turnBelts(blocks, seed);
            arrangeInColumns(blocks, GAPS[gap][0], GAPS[gap][1]);
        }
        return new Arrangement(gap, 0, EDGE + (style == PackBlockStyle.PUZZLE ? 0 : GAPS[gap][0] - GAPS[0][0]), blocks, lines, fluids, blocks.stream().mapToInt(b -> b.left + b.width).max().orElseThrow(),
                blocks.stream().mapToInt(b -> b.top + b.height).max().orElseThrow());
    }

    /** Lets some belts run the other way. */
    private static void turnBelts(List<Block> blocks, int seed) {
        Random random = new Random(seed);
        blocks.stream().flatMap(b -> b.lanes.stream()).map(l -> l.flow).distinct().filter(f -> !f.isFixed)
                .forEach(f -> f.isReversed ^= seed > 0 && random.nextBoolean());
    }

    private void arrangeInColumns(List<Block> blocks, int gapX, int gapY) {
        Map<Integer, List<Block>> kinds = new LinkedHashMap<>();
        blocks.forEach(b -> kinds.computeIfAbsent(rank(b.lanes.getFirst().task), k -> new ArrayList<>()).add(b));
        List<List<Block>> all = List.copyOf(kinds.values());
        List<List<Block>> best = null;
        long least = Long.MAX_VALUE;
        for (int columns = 1; columns <= all.size(); columns++) {
            if (style == PackBlockStyle.STACK && columns > 1 || style == PackBlockStyle.LINE && columns < all.size()
                    || style == PackBlockStyle.GRID && columns == 1 && all.size() > 1) {
                continue;
            }
            List<List<Block>> filled = fill(all, columns, gapY);
            long longer = Math.max(place(filled, gapX, gapY), filled.stream().mapToInt(c -> height(c, gapY)).max().orElseThrow());
            if (longer < least) {
                least = longer;
                best = filled;
            }
        }
        place(best, gapX, gapY);
    }

    /** Keeps the order of the kinds and makes the columns about equally high. */
    private static List<List<Block>> fill(List<List<Block>> kinds, int columns, int gapY) {
        int lowest = kinds.stream().mapToInt(k -> height(k, gapY)).max().orElseThrow();
        for (int height = lowest; ; height++) {
            List<List<Block>> filled = new ArrayList<>(List.of(new ArrayList<>()));
            for (List<Block> kind : kinds) {
                List<Block> longer = Stream.concat(filled.getLast().stream(), kind.stream()).toList();
                if (height(longer, gapY) > height) {
                    filled.add(new ArrayList<>());
                }
                filled.getLast().addAll(kind);
            }
            if (filled.size() <= columns) {
                return filled;
            }
        }
    }

    private static int height(List<Block> column, int gapY) {
        return column.stream().mapToInt(b -> b.height + gapY).sum() - (column.isEmpty() ? 0 : gapY);
    }

    /** @return width of all columns */
    private static int place(List<List<Block>> columns, int gapX, int gapY) {
        int x = 0;
        for (List<Block> column : columns) {
            int west = x + column.stream().mapToInt(Block::paddingWest).max().orElse(0);
            int y = 0;
            for (Block block : column) {
                block.left = west;
                block.top = y;
                y += block.height + gapY;
            }
            x = west + column.stream().mapToInt(b -> b.width + b.paddingEast()).max().orElse(0) + gapX;
        }
        return x - gapX;
    }

    // --- belts -----------------------------------------------------------------------------------

    private Optional<CompactBuilder.Result> connect(Arrangement arrangement, List<Port> entrances, BusSide side,
                                                    BooleanSupplier isUseless) {
        int width = arrangement.width() + 2 + 2 * arrangement.margin();
        int west = 0;
        int east = width;
        if (!entrances.isEmpty()) {
            int busWest = entrances.stream().mapToInt(Port::x).min().orElseThrow();
            int busEast = entrances.stream().mapToInt(Port::x).max().orElseThrow() + 1;
            west = switch (side) {
                case LEFT -> busEast - width;
                case RIGHT -> busWest;
                case BOTH -> (busWest + busEast - width) / 2;
            };
            east = Math.max(west + width, busEast + 1);
        }
        int left = entrances.isEmpty() ? west : Math.min(west, entrances.stream().mapToInt(Port::x).min().orElseThrow() - 1);
        RoutingGrid grid = new RoutingGrid(east - left, arrangement.head() + arrangement.height() + EDGE);
        Tile offset = new Tile(west - left + arrangement.margin(), arrangement.head());
        BlockRouter router = new BlockRouter(grid, arrangement.blocks(), offset, arrangement.lines(), arrangement.fluids(), pipeReach, SEARCHES,
                entrances(arrangement, entrances, left));
        if (!router.route(isUseless)) {
            return Optional.empty();
        }
        BuildingSite site = new BuildingSite();
        arrangement.blocks().forEach(b -> b.build(site));
        List<Port> ports = router.build(site);
        // The bus ends right above the first row.
        if (!new PowerGrid(site, pole, entrances.isEmpty() ? Integer.MIN_VALUE : -offset.y(), Integer.MAX_VALUE).connect()) {
            return Optional.empty();
        }
        BuildingSite placed = new BuildingSite();
        int right = left + offset.x();
        site.entities().forEach(e -> placed.add(e.moved(right, offset.y())));
        return Optional.of(new CompactBuilder.Result(placed, ports.stream()
                .map(p -> new Port(p.itemId(), p.isInput(), p.perSecond(), p.x() + right, p.y() + offset.y(), p.edge())).toList(),
                arrangement.blocks().stream().flatMap(b -> b.stations().stream()).toList(), CompactBuilder.scarce(arrangement.lines())));
    }

    /** Every belt of the block continues one of the bus. */
    private static Map<Object, Integer> entrances(Arrangement arrangement, List<Port> ports, int left) {
        Map<Object, Integer> columns = new HashMap<>();
        for (Port port : ports) {
            Stream.concat(arrangement.lines().stream().filter(l -> l.isSupplied && l.net.item.equals(port.itemId())), arrangement.fluids().stream()
                            .filter(n -> n.isSupplied && n.item.equals(port.itemId())))
                    .filter(l -> !columns.containsKey(l)).findFirst().ifPresent(l -> columns.put(l, port.x() - left));
        }
        return columns;
    }
}
