package com.factorioplanner.construction;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Packs blocks into a rectangle as small as possible, with connected ones close to each other. */
final class BlockPlacer {

    /** Blocks joined by one item; a belt also has to reach the edge if it enters or leaves the blueprint. */
    record Link(int[] blocks, boolean reachesNorth, boolean reachesSouth) {
    }

    /** @param reversed belts that run the other way round than at the start, by block */
    private record Order(int[] sequence, boolean[] reversed, int width) {

        Order copy() {
            return new Order(sequence.clone(), reversed.clone(), width);
        }
    }

    private final List<Block> blocks;
    private final List<Link> links;
    private final int gapX;
    private final int gapY;
    /** Tiles of area that one tile of belt between two blocks counts as. */
    private final double beltWeight;
    private final Random random;
    private final int count;
    private final int[] widths;
    private final int[] heights;
    private final int[] paddingWest;
    private final int[] paddingEast;
    private final int[] left;
    private final int[] top;
    private final boolean[] initial;
    /** Outline of the blocks placed so far: the columns where its height changes, and the height from there on. */
    private final int[] stepLeft;
    private final int[] stepTop;
    private int steps;

    BlockPlacer(List<Block> blocks, List<Link> links, int gapX, int gapY, double beltWeight, long seed) {
        this.beltWeight = beltWeight;
        this.blocks = blocks;
        this.links = links;
        this.gapX = gapX;
        this.gapY = gapY;
        this.random = new Random(seed);
        this.count = blocks.size();
        this.widths = blocks.stream().mapToInt(b -> b.width).toArray();
        this.heights = blocks.stream().mapToInt(b -> b.height).toArray();
        this.paddingWest = blocks.stream().mapToInt(Block::paddingWest).toArray();
        this.paddingEast = blocks.stream().mapToInt(Block::paddingEast).toArray();
        this.left = new int[count];
        this.top = new int[count];
        this.initial = new boolean[count];
        this.stepLeft = new int[2 * count + 2];
        this.stepTop = new int[2 * count + 2];
    }

    /** Simulated annealing over the order in which blocks drop into place. */
    void place(int steps) {
        double area = blocks.stream().mapToDouble(b -> (double) (b.width + gapX) * (b.height + gapY)).sum();
        int widest = blocks.stream().mapToInt(b -> b.width + 2 + gapX).max().orElseThrow();
        int[] sequence = new int[count];
        for (int i = 0; i < sequence.length; i++) {
            sequence[i] = i;
        }
        Order current = new Order(sequence, new boolean[count], Math.max(widest, (int) Math.ceil(Math.sqrt(area) * 1.1)));
        double cost = cost(current);
        Order best = current;
        double bestCost = cost;
        for (int step = 0; step < steps; step++) {
            double temperature = area * 0.08 * Math.pow(0.01, (double) step / steps);
            Order next = change(current, widest);
            double nextCost = cost(next);
            if (nextCost <= cost || random.nextDouble() < Math.exp((cost - nextCost) / temperature)) {
                current = next;
                cost = nextCost;
                if (cost < bestCost) {
                    best = current;
                    bestCost = cost;
                }
            }
        }
        cost(best);
        for (int i = 0; i < count; i++) {
            blocks.get(i).left = left[i];
            blocks.get(i).top = top[i];
        }
    }

    private Order change(Order order, int widest) {
        Order next = order.copy();
        int a = random.nextInt(count);
        int b = random.nextInt(count);
        switch (random.nextInt(5)) {
            case 0 -> next.reversed()[a] = !next.reversed()[a];
            case 1 -> {
                return new Order(next.sequence(), next.reversed(), Math.max(widest, next.width() + random.nextInt(9) - 4));
            }
            case 2, 3 -> {
                int moved = next.sequence()[a];
                next.sequence()[a] = next.sequence()[b];
                next.sequence()[b] = moved;
            }
            default -> {
                int moved = next.sequence()[a];
                if (a < b) {
                    System.arraycopy(next.sequence(), a + 1, next.sequence(), a, b - a);
                } else {
                    System.arraycopy(next.sequence(), b, next.sequence(), b + 1, a - b);
                }
                next.sequence()[b] = moved;
            }
        }
        return next;
    }

    /** Reverses the belts of a block as far as nothing depends on their direction. */
    private void turn(int index) {
        Block block = blocks.get(index);
        block.lanes.stream().map(l -> l.flow).distinct().filter(f -> !f.isFixed).forEach(f -> f.isReversed = !f.isReversed);
        paddingWest[index] = block.paddingWest();
        paddingEast[index] = block.paddingEast();
    }

    /** Lets every block fall to the lowest free place, and rates the result. */
    private double cost(Order order) {
        for (int i = 0; i < count; i++) {
            if (initial[i] != order.reversed()[i]) {
                initial[i] = order.reversed()[i];
                turn(i);
            }
        }
        int end = order.width() + gapX + 2;
        steps = 1;
        stepLeft[0] = 0;
        stepTop[0] = 0;
        int right = 0;
        int bottom = 0;
        for (int index : order.sequence()) {
            int west = paddingWest[index];
            int width = west + widths[index] + paddingEast[index] + gapX;
            int bestStep = 0;
            int bestY = Integer.MAX_VALUE;
            // The lowest place farthest to the west always begins where the outline changes its height.
            for (int first = 0; first < steps && (first == 0 || stepLeft[first] + width - gapX <= order.width()); first++) {
                int y = 0;
                for (int i = first; i < steps && stepLeft[i] < stepLeft[first] + width && y < bestY; i++) {
                    y = Math.max(y, stepTop[i]);
                }
                if (y < bestY) {
                    bestY = y;
                    bestStep = first;
                }
            }
            int bestX = stepLeft[bestStep];
            raise(bestStep, Math.min(bestX + width, end), end, bestY + heights[index] + gapY);
            left[index] = bestX + west;
            top[index] = bestY;
            right = Math.max(right, bestX + width - gapX);
            bottom = Math.max(bottom, bestY + heights[index]);
        }
        double length = 0;
        for (Link link : links) {
            int minX = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE;
            int minY = link.reachesNorth() ? 0 : Integer.MAX_VALUE;
            int maxY = link.reachesSouth() ? bottom : Integer.MIN_VALUE;
            for (int index : link.blocks()) {
                int x = left[index] + widths[index] / 2;
                int y = top[index] + heights[index] / 2;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
            }
            length += maxX - minX + maxY - minY;
        }
        int longer = Math.max(right, bottom);
        int shorter = Math.min(right, bottom);
        return (double) right * bottom * (1 + 0.1 * Math.max(0, longer - 1.6 * shorter) / longer) + beltWeight * length;
    }

    /** Raises the outline from a step up to a column. */
    private void raise(int first, int until, int end, int height) {
        int after = first;
        int lastTop = 0;
        while (after < steps && stepLeft[after] < until) {
            lastTop = stepTop[after];
            after++;
        }
        boolean isCut = until < end && (after == steps || stepLeft[after] > until);
        int added = isCut ? 2 : 1;
        System.arraycopy(stepLeft, after, stepLeft, first + added, steps - after);
        System.arraycopy(stepTop, after, stepTop, first + added, steps - after);
        steps += first + added - after;
        stepTop[first] = height;
        if (isCut) {
            stepLeft[first + 1] = until;
            stepTop[first + 1] = lastTop;
        }
    }

    static List<Link> links(List<Block> blocks, List<BeltLine> lines, List<ItemNet> fluids) {
        List<Link> links = new ArrayList<>();
        Map<Block, Integer> numbers = new IdentityHashMap<>();
        blocks.forEach(b -> numbers.put(b, numbers.size()));
        for (BeltLine line : lines) {
            List<Integer> joined = new ArrayList<>();
            line.sources.forEach(p -> joined.add(numbers.get(p.lane().block)));
            line.users.forEach(p -> joined.add(numbers.get(p.lane().block)));
            if (line.overflow != null) {
                line.overflow.users.forEach(p -> joined.add(numbers.get(p.lane().block)));
            }
            links.add(new Link(joined.stream().distinct().mapToInt(Integer::intValue).toArray(), line.isSupplied, line.isDelivered));
        }
        for (ItemNet net : fluids) {
            List<Integer> joined = blocks.stream().filter(b -> b.trunks.stream().anyMatch(t -> belongs(net, t))).map(numbers::get).toList();
            links.add(new Link(joined.stream().mapToInt(Integer::intValue).toArray(), net.isSupplied, net.isDelivered));
        }
        return links.stream().filter(l -> l.blocks().length > 0).toList();
    }

    static boolean belongs(ItemNet net, Block.Trunk trunk) {
        return trunk.fluid().equals(net.item) && (trunk.isOutput() ? net.producers : net.consumers).contains(trunk.task().nodeId());
    }
}
