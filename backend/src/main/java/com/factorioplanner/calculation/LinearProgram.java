package com.factorioplanner.calculation;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Minimise {@code cost · x} subject to {@code A x >= b}, {@code x >= 0}. All costs must be non-negative.
 */
public final class LinearProgram {

    record Row(Map<Integer, Double> coefficients, double bound) {
    }

    private final List<Double> costs = new ArrayList<>();
    private final List<Row> rows = new ArrayList<>();

    /** @return index of the new variable */
    public int addVariable(double cost) {
        if (!(cost >= 0) || Double.isInfinite(cost)) {
            throw new IllegalArgumentException("Cost must be a finite, non-negative number: " + cost);
        }
        costs.add(cost);
        return costs.size() - 1;
    }

    /** @return index of the new row */
    public int addAtLeast(Map<Integer, Double> coefficients, double bound) {
        if (!Double.isFinite(bound)) {
            throw new IllegalArgumentException("Bound must be a finite number: " + bound);
        }
        Map<Integer, Double> row = Map.copyOf(coefficients);
        row.forEach((variable, coefficient) -> {
            if (variable < 0 || variable >= costs.size()) {
                throw new IllegalArgumentException("Unknown variable: " + variable);
            }
            if (!Double.isFinite(coefficient)) {
                throw new IllegalArgumentException("Coefficient must be finite: " + coefficient);
            }
        });
        rows.add(new Row(row, bound));
        return rows.size() - 1;
    }

    List<Double> costs() {
        return costs;
    }

    List<Row> rows() {
        return rows;
    }
}
