package com.factorioplanner.calculation;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Dense dual simplex method.
 *
 * <p>With non-negative costs "produce nothing" is always dual feasible, so no first phase is needed: the
 * method starts there and repairs unmet demands one by one. When a demand cannot be repaired, the tableau
 * row itself names the constraints that contradict each other, which is how cycles are explained to the user.
 */
public final class DualSimplexSolver {

    private static final double FEASIBILITY = 1e-10;
    private static final double PIVOT = 1e-9;
    /** Makes equal costs different, which rules out endless pivoting between equivalent bases. */
    private static final double PERTURBATION = 1e-9;

    public LinearSolution solve(LinearProgram program) {
        return new Tableau(program).solve();
    }

    private static final class Tableau {
        private final int variables;
        private final int constraints;
        /** Rows express basic variables; the last column is the (negated) right-hand side. */
        private final double[][] a;
        private final double[] reducedCost;
        private final int[] basis;
        private final double[] columnScale;

        Tableau(LinearProgram program) {
            variables = program.costs().size();
            constraints = program.rows().size();
            a = new double[constraints][variables + constraints + 1];
            reducedCost = new double[variables + constraints];
            basis = new int[constraints];
            columnScale = new double[variables];
            load(program);
        }

        /** Rows and columns are scaled to a similar magnitude, as recipes mix 0.02 seeds with 1200 water. */
        private void load(LinearProgram program) {
            double[] rowScale = new double[constraints];
            for (int r = 0; r < constraints; r++) {
                rowScale[r] = scale(program.rows().get(r).coefficients().values().stream()
                        .mapToDouble(Math::abs).max().orElse(1));
            }
            for (int r = 0; r < constraints; r++) {
                for (Map.Entry<Integer, Double> e : program.rows().get(r).coefficients().entrySet()) {
                    columnScale[e.getKey()] = Math.max(columnScale[e.getKey()], Math.abs(e.getValue()) * rowScale[r]);
                }
            }
            for (int c = 0; c < variables; c++) {
                columnScale[c] = scale(columnScale[c]);
                reducedCost[c] = program.costs().get(c) * columnScale[c] + PERTURBATION * (1 + (double) c / variables);
            }
            for (int r = 0; r < constraints; r++) {
                LinearProgram.Row row = program.rows().get(r);
                for (Map.Entry<Integer, Double> e : row.coefficients().entrySet()) {
                    a[r][e.getKey()] = -e.getValue() * rowScale[r] * columnScale[e.getKey()];
                }
                a[r][variables + r] = 1;
                a[r][variables + constraints] = -row.bound() * rowScale[r];
                basis[r] = variables + r;
            }
        }

        private static double scale(double magnitude) {
            return magnitude > 0 ? 1 / magnitude : 1;
        }

        LinearSolution solve() {
            int limit = 200 + 50 * (variables + constraints);
            for (int iteration = 0; iteration < limit; iteration++) {
                int row = mostViolatedRow();
                if (row < 0) {
                    return new LinearSolution(values(), Set.of());
                }
                int column = enteringColumn(row);
                if (column < 0) {
                    return new LinearSolution(new double[0], conflict(row));
                }
                pivot(row, column);
            }
            throw new IllegalStateException("Simplex did not converge after " + limit + " iterations");
        }

        private int mostViolatedRow() {
            int rhs = variables + constraints;
            int chosen = -1;
            double worst = -FEASIBILITY * largestRightHandSide();
            for (int r = 0; r < constraints; r++) {
                if (a[r][rhs] < worst) {
                    worst = a[r][rhs];
                    chosen = r;
                }
            }
            return chosen;
        }

        private double largestRightHandSide() {
            double largest = 0;
            for (double[] row : a) {
                largest = Math.max(largest, Math.abs(row[variables + constraints]));
            }
            return largest;
        }

        private int enteringColumn(int row) {
            int chosen = -1;
            double best = Double.POSITIVE_INFINITY;
            for (int c = 0; c < variables + constraints; c++) {
                double coefficient = a[row][c];
                if (coefficient < -PIVOT) {
                    double ratio = reducedCost[c] / -coefficient;
                    boolean better = ratio < best - 1e-15
                            || (ratio <= best && chosen >= 0 && coefficient < a[row][chosen]);
                    if (better) {
                        best = ratio;
                        chosen = c;
                    }
                }
            }
            return chosen;
        }

        private void pivot(int row, int column) {
            double[] pivotRow = a[row];
            double divisor = pivotRow[column];
            for (int c = 0; c < pivotRow.length; c++) {
                pivotRow[c] /= divisor;
            }
            pivotRow[column] = 1;
            for (int r = 0; r < constraints; r++) {
                double factor = a[r][column];
                if (r != row && factor != 0) {
                    double[] target = a[r];
                    for (int c = 0; c < target.length; c++) {
                        target[c] -= factor * pivotRow[c];
                    }
                    target[column] = 0;
                }
            }
            double factor = reducedCost[column];
            for (int c = 0; c < reducedCost.length; c++) {
                reducedCost[c] = Math.max(0, reducedCost[c] - factor * pivotRow[c]);
            }
            reducedCost[column] = 0;
            basis[row] = column;
        }

        private double[] values() {
            double[] values = new double[variables];
            double noise = FEASIBILITY * largestRightHandSide();
            for (int r = 0; r < constraints; r++) {
                double value = a[r][variables + constraints];
                if (basis[r] < variables && value > noise) {
                    values[basis[r]] = value * columnScale[basis[r]];
                }
            }
            return values;
        }

        private Set<Integer> conflict(int row) {
            Set<Integer> rows = new LinkedHashSet<>();
            for (int r = 0; r < constraints; r++) {
                if (Math.abs(a[row][variables + r]) > PIVOT) {
                    rows.add(r);
                }
            }
            return rows;
        }
    }
}
