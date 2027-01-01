package com.factorioplanner.construction;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleBiFunction;

/**
 * Poles in the order in which they were built, and which of them reach each other. Large factories have thousands, so
 * neighbours are looked up by place and what is known stays known when a pole is added.
 */
final class WiredPoles {

    /** Two poles, the first of which belongs to the network. */
    record Gap(PlacedEntity from, PlacedEntity to) {
    }

    private record Square(int column, int row) {
    }

    private final double side;
    private final ToDoubleBiFunction<PlacedEntity, PlacedEntity> reach;
    private final List<PlacedEntity> poles = new ArrayList<>();
    /** For each pole those that it reaches, in their order. */
    private final List<List<Integer>> neighbours = new ArrayList<>();
    private final Map<Square, List<Integer>> bySquare = new HashMap<>();
    /** Numbers of the poles that are connected to the first one, in the order in which its power gets to them. */
    private List<Integer> network = List.of();
    private boolean[] isJoined = new boolean[0];
    /** For each pole outside the network the square of its distance to the nearest one inside. */
    private double[] away = new double[0];

    /**
     * @param reach   length of the longest wire between two poles
     * @param longest the longest wire between any two of them
     */
    WiredPoles(List<PlacedEntity> standing, ToDoubleBiFunction<PlacedEntity, PlacedEntity> reach, double longest) {
        this.reach = reach;
        this.side = longest;
        standing.forEach(this::add);
    }

    void add(PlacedEntity pole) {
        int number = poles.size();
        List<Integer> near = new ArrayList<>();
        int column = (int) Math.floor(pole.centreX() / side);
        int row = (int) Math.floor(pole.centreY() / side);
        for (int x = column - 1; x <= column + 1; x++) {
            for (int y = row - 1; y <= row + 1; y++) {
                for (int other : bySquare.getOrDefault(new Square(x, y), List.of())) {
                    double longest = reach.applyAsDouble(pole, poles.get(other));
                    if (squaredDistance(pole, poles.get(other)) <= longest * longest) {
                        near.add(other);
                        neighbours.get(other).add(number);
                    }
                }
            }
        }
        near.sort(null);
        poles.add(pole);
        neighbours.add(near);
        bySquare.computeIfAbsent(new Square(column, row), s -> new ArrayList<>()).add(number);
        if (number == away.length) {
            isJoined = Arrays.copyOf(isJoined, 2 * number + 16);
            away = Arrays.copyOf(away, isJoined.length);
        }
        away[number] = network.stream().mapToDouble(n -> squaredDistance(poles.get(n), pole)).min().orElse(Double.POSITIVE_INFINITY);
    }

    /** Follows the wires from the first pole. @return whether they lead to all poles */
    boolean isConnected() {
        // A belt-only or pipe-only crossing has no electrical network to connect.
        if (poles.isEmpty()) return true;
        boolean[] isReached = new boolean[poles.size()];
        List<Integer> reached = new ArrayList<>(List.of(0));
        isReached[0] = true;
        for (int i = 0; i < reached.size(); i++) {
            for (int next : neighbours.get(reached.get(i))) {
                if (!isReached[next]) {
                    isReached[next] = true;
                    reached.add(next);
                }
            }
        }
        network = reached;
        // A pole never leaves the network, so only the new ones can be nearer than those before.
        List<Integer> joining = reached.stream().filter(n -> !isJoined[n]).toList();
        joining.forEach(n -> isJoined[n] = true);
        for (int i = 0; i < poles.size(); i++) {
            for (int n = 0; n < joining.size() && !isJoined[i]; n++) {
                away[i] = Math.min(away[i], squaredDistance(poles.get(joining.get(n)), poles.get(i)));
            }
        }
        return reached.size() == poles.size();
    }

    /** The shortest way from the network to a pole outside, as it was at the last {@link #isConnected}. */
    Gap narrowestGap() {
        double shortest = Double.POSITIVE_INFINITY;
        List<PlacedEntity> nearest = new ArrayList<>();
        for (int i = 0; i < poles.size(); i++) {
            if (!isJoined[i] && away[i] <= shortest) {
                if (away[i] < shortest) {
                    nearest.clear();
                }
                shortest = away[i];
                nearest.add(poles.get(i));
            }
        }
        for (int number : network) {
            PlacedEntity from = poles.get(number);
            for (PlacedEntity to : nearest) {
                if (squaredDistance(from, to) == shortest) {
                    return new Gap(from, to);
                }
            }
        }
        throw new IllegalStateException("All poles are connected");
    }

    List<PlacedEntity> inside() {
        return network.stream().map(poles::get).toList();
    }

    List<PlacedEntity> outside() {
        List<PlacedEntity> outside = new ArrayList<>();
        for (int i = 0; i < poles.size(); i++) {
            if (!isJoined[i]) {
                outside.add(poles.get(i));
            }
        }
        return outside;
    }

    int size() {
        return poles.size();
    }

    /** Numbers of the poles that this one reaches, from the lowest. */
    List<Integer> neighbours(int number) {
        return neighbours.get(number);
    }

    /** Exact, as poles stand on whole and half tiles. */
    double squaredDistance(int first, int second) {
        return squaredDistance(poles.get(first), poles.get(second));
    }

    private static double squaredDistance(PlacedEntity a, PlacedEntity b) {
        double x = a.centreX() - b.centreX();
        double y = a.centreY() - b.centreY();
        return x * x + y * y;
    }
}
