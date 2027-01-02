package com.factorioplanner.construction;

import com.factorioplanner.construction.CityBlock.Haul;
import com.factorioplanner.construction.CityBlock.Use;
import com.factorioplanner.construction.CityStop.Kind;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Which block stands where. Blocks where items arrive are in the first row and those where they leave in the last one. The
 * others stand so that trains drive as little as possible.
 */
final class CityMap {

    private static final int STEPS = 60_000;
    private static final double START = 0.2;
    private static final double END = 0.001;

    private final int columns;
    private final int rows;
    private final CityBlock[] places;

    private CityMap(int columns, int rows, CityBlock[] places) {
        this.columns = columns;
        this.rows = rows;
        this.places = places;
    }

    int columns() {
        return columns;
    }

    int rows() {
        return rows;
    }

    /** {@code null} for a block that stays empty. */
    CityBlock at(int column, int row) {
        return places[row * columns + column];
    }

    static CityMap arrange(List<CityBlock> blocks) {
        int arrivals = (int) blocks.stream().filter(b -> b.use == Use.ARRIVAL).count();
        int departures = (int) blocks.stream().filter(b -> b.use == Use.DEPARTURE).count();
        int columns = columnsFor(blocks.size(), Math.max(arrivals, departures));
        int rows = Math.ceilDiv(blocks.size(), columns);
        // Numbers of blocks; those from their count on are empty places.
        int[] order = new int[columns * rows];
        int top = 0;
        int bottom = order.length - 1;
        int between = 0;
        boolean[] taken = new boolean[order.length];
        for (int i = 0; i < blocks.size(); i++) {
            if (blocks.get(i).use == Use.ARRIVAL) {
                order[top] = i;
                taken[top++] = true;
            } else if (blocks.get(i).use == Use.DEPARTURE) {
                order[bottom] = i;
                taken[bottom--] = true;
            }
        }
        for (int i = 0; i < order.length; i++) {
            if (i < blocks.size() && blocks.get(i).use != Use.FACTORY && blocks.get(i).use != Use.LABORATORIES) {
                continue;
            }
            while (taken[between]) {
                between++;
            }
            order[between] = i;
            taken[between] = true;
        }
        improve(order, columns, rows, blocks);
        CityBlock[] places = new CityBlock[order.length];
        for (int i = 0; i < order.length; i++) {
            places[i] = order[i] < blocks.size() ? blocks.get(order[i]) : null;
        }
        return new CityMap(columns, rows, places);
    }

    /** Avoid empty blocks without turning a square city into a long strip. Keep the
     * original footprint on ties and always leave space for the outer stations. */
    static int columnsFor(int count, int stations) {
        int initial = Math.max(stations, (int) Math.ceil(Math.sqrt(count)));
        int best = initial;
        for (int width = initial + 1; width <= count; width++) {
            int height = Math.ceilDiv(count, width);
            if (width > 2 * height) break;
            if ((long) width * height < (long) best * Math.ceilDiv(count, best)) best = width;
        }
        return best;
    }

    private static void improve(int[] order, int columns, int rows, List<CityBlock> blocks) {
        double[][] traffic = traffic(blocks, order.length);
        Random random = new Random(1);
        double scale = 0;
        for (double[] line : traffic) {
            for (double amount : line) {
                scale = Math.max(scale, amount);
            }
        }
        if (scale == 0) return;
        // Score only train links affected by the swap. Each link has the same
        // weight in both directions. The distance between a and b never changes.
        int[] best = order.clone();
        double changeSoFar = 0, bestChange = 0;
        for (int step = 0; step < STEPS && order.length > 1; step++) {
            double heat = scale * START * Math.pow(END / START, (double) step / STEPS);
            int a = random.nextInt(order.length);
            int b = random.nextInt(order.length);
            if (a == b || !mayStand(order[a], b, columns, rows, blocks) || !mayStand(order[b], a, columns, rows, blocks)) {
                continue;
            }
            double change = swapCost(order, traffic, columns, a, b);
            if (change > 0 && random.nextDouble() >= Math.exp(-change / heat)) continue;
            swap(order, a, b);
            changeSoFar += change;
            if (changeSoFar < bestChange) {
                bestChange = changeSoFar;
                System.arraycopy(order, 0, best, 0, order.length);
            }
        }
        System.arraycopy(best, 0, order, 0, order.length);
    }

    private static boolean mayStand(int block, int place, int columns, int rows, List<CityBlock> blocks) {
        return block >= blocks.size() || switch (blocks.get(block).use) {
            case ARRIVAL -> place < columns;
            case DEPARTURE -> place >= columns * (rows - 1);
            default -> true;
        };
    }

    private static void swap(int[] order, int a, int b) {
        int kept = order[a];
        order[a] = order[b];
        order[b] = kept;
    }

    static double swapCost(int[] order, double[][] traffic, int columns, int a, int b) {
        double change = 0;
        int ax = a % columns, ay = a / columns, bx = b % columns, by = b / columns;
        double[] first = traffic[order[a]], second = traffic[order[b]];
        for (int i = 0; i < order.length; i++) {
            if (i == a || i == b) continue;
            double difference = first[order[i]] - second[order[i]];
            if (difference == 0) continue;
            int x = i % columns, y = i / columns;
            change += difference * (Math.abs(bx - x) + Math.abs(by - y) - Math.abs(ax - x) - Math.abs(ay - y));
        }
        return change;
    }

    /** Trains per second between two blocks, if every station that loads an item serves all that want it. */
    private static double[][] traffic(List<CityBlock> blocks, int places) {
        Map<String, Double> loaded = new HashMap<>();
        blocks.forEach(b -> b.taken.stream().filter(h -> h.kind() == Kind.LOAD).forEach(h -> loaded.merge(h.item(), h.perSecond(), Double::sum)));
        Map<String, Double> largest = new HashMap<>();
        blocks.forEach(b -> b.taken.forEach(h -> largest.merge(h.item(), h.perSecond(), Math::max)));
        double[][] traffic = new double[places][places];
        for (int from = 0; from < blocks.size(); from++) {
            for (Haul load : blocks.get(from).taken) {
                for (int to = 0; to < blocks.size() && load.kind() == Kind.LOAD; to++) {
                    for (Haul unload : blocks.get(to).brought) {
                        if (unload.item().equals(load.item())) {
                            double trains = load.perSecond() * unload.perSecond() / loaded.get(load.item()) / largest.get(load.item());
                            traffic[from][to] += trains;
                            traffic[to][from] += trains;
                        }
                    }
                }
            }
        }
        return traffic;
    }
}
