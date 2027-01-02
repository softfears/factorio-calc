package com.factorioplanner.construction;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

/** A network of two-input/two-output mixers, independent of the physical positions of the belts. */
final class BalancerNetwork {

    /** Each output's share of any single input should be within 2% of its ideal share. */
    private static final double ERROR = 0.02;
    private static final int EXTRA_STAGES = 32;

    record Pair(int left, int right) {
        Pair {
            if (left > right) {
                int swap = left;
                left = right;
                right = swap;
            }
        }
    }

    private BalancerNetwork() {
    }

    static boolean isPowerOfTwo(int size) {
        return size > 1 && (size & (size - 1)) == 0;
    }

    /**
     * A recursive Beneš network: for a power of two, every input is divided equally between every output, and there
     * is a switch setting for every permutation. For another width, the same recursion keeps the unmatched wires
     * and additional mixers reduce the uneven shares. No unused physical input or output is needed.
     */
    static List<List<Pair>> stages(int size) {
        List<List<Pair>> stages = new ArrayList<>(recursive(IntStream.range(0, size).boxed().toList()));
        if (isPowerOfTwo(size) || size < 2) {
            return stages;
        }
        // Track the contribution of every input, not just the average (which would also accept disconnected groups).
        double[][] shares = new double[size][size];
        for (int i = 0; i < size; i++) {
            shares[i][i] = 1;
        }
        stages.forEach(stage -> stage.forEach(pair -> mix(shares, pair)));
        for (int step = 0; step < EXTRA_STAGES && error(shares) > ERROR; step++) {
            List<Pair> pairs = mostDifferent(shares);
            pairs.forEach(pair -> mix(shares, pair));
            stages.add(pairs);
        }
        return stages;
    }

    private static List<List<Pair>> recursive(List<Integer> wires) {
        if (wires.size() < 2) {
            return List.of();
        }
        if (wires.size() == 2) {
            return List.of(List.of(new Pair(wires.getFirst(), wires.getLast())));
        }
        List<Pair> outer = new ArrayList<>();
        List<Integer> even = new ArrayList<>();
        List<Integer> odd = new ArrayList<>();
        for (int i = 0; i < wires.size(); i++) {
            (i % 2 == 0 ? even : odd).add(wires.get(i));
            if (i % 2 == 1) {
                outer.add(new Pair(wires.get(i - 1), wires.get(i)));
            }
        }
        List<List<Pair>> left = recursive(even);
        List<List<Pair>> right = recursive(odd);
        List<List<Pair>> result = new ArrayList<>();
        result.add(outer);
        for (int i = 0; i < Math.max(left.size(), right.size()); i++) {
            List<Pair> stage = new ArrayList<>();
            if (i < left.size()) {
                stage.addAll(left.get(i));
            }
            if (i < right.size()) {
                stage.addAll(right.get(i));
            }
            result.add(stage);
        }
        result.add(outer);
        return result;
    }

    /** Pair the most dissimilar remaining streams; this decreases the sum of squared deviations at each switch. */
    private static List<Pair> mostDifferent(double[][] shares) {
        boolean[] used = new boolean[shares.length];
        List<Pair> stage = new ArrayList<>();
        // Compute differences once; mixing does not affect any of the unused wires.
        double[][] distance = new double[shares.length][shares.length];
        for (int i = 0; i < shares.length; i++) {
            for (int j = i + 1; j < shares.length; j++) {
                for (int input = 0; input < shares.length; input++) {
                    double delta = shares[i][input] - shares[j][input];
                    distance[i][j] += delta * delta;
                }
            }
        }
        for (int i = 0; i < shares.length / 2; i++) {
            double best = -1;
            Pair pair = null;
            for (int a = 0; a < shares.length; a++) {
                if (used[a]) {
                    continue;
                }
                for (int b = a + 1; b < shares.length; b++) {
                    if (!used[b] && distance[a][b] > best) {
                        pair = new Pair(a, b);
                        best = distance[a][b];
                    }
                }
            }
            // Only the correction stages use this greedy search. Once the greatest remaining
            // difference is zero, all remaining lanes already have the same input shares.
            if (best == 0) break;
            used[pair.left()] = used[pair.right()] = true;
            stage.add(pair);
        }
        return stage;
    }

    private static void mix(double[][] shares, Pair pair) {
        for (int i = 0; i < shares.length; i++) {
            double average = (shares[pair.left()][i] + shares[pair.right()][i]) / 2;
            shares[pair.left()][i] = shares[pair.right()][i] = average;
        }
    }

    private static double error(double[][] shares) {
        return Arrays.stream(shares).flatMapToDouble(Arrays::stream)
                .map(share -> Math.abs(share * shares.length - 1)).max().orElse(0);
    }
}
