package com.factorioplanner.calculation;

import com.factorioplanner.common.InvalidRequestException;

import java.time.Duration;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Dual simplex method on a condensed tableau.
 *
 * <p>With non-negative costs "produce nothing" is always dual feasible, so no first phase is needed: the
 * method starts there and repairs unmet demands one by one. When a demand cannot be repaired, the tableau
 * row itself names the constraints that contradict each other, which is how cycles are explained to the user.
 * A program cannot be unbounded, as no solution costs less than nothing.
 */
public final class DualSimplexSolver {

    /** Share of the largest value of the program, below which a value counts as rounding noise. */
    private static final double FEASIBILITY = 1e-10;
    /** The same when {@link #FEASIBILITY} has hidden that a small demand beside a huge one is not met. */
    private static final double FINEST_FEASIBILITY = 1e-15;
    /** Share of its own terms by which a constraint may be missed. */
    private static final double RESIDUAL = 1e-7;
    /** Relative cancellation in a tableau update, not a lower bound on input coefficients. */
    private static final double CANCELLATION = 2e-13;
    /** Retain smaller differences on retry, while still filtering round-off accumulated over several pivots. */
    private static final double FINE_CANCELLATION = 64 * Math.ulp(1.0);

    /** Bound the dense matrix to at most 512 MiB and one eighth of the available JVM heap. */
    private static final long MAXIMUM_MATRIX_BYTES = 512L * 1024 * 1024;
    private static final long MAXIMUM_SOLVE_NANOS = Duration.ofSeconds(60).toNanos();

    public LinearSolution solve(LinearProgram program) {
        long cells = (long) program.costs().size() * program.rows().size();
        long budget = Math.min(MAXIMUM_MATRIX_BYTES, Runtime.getRuntime().maxMemory() / 8);
        if (cells > budget / Double.BYTES) {
            throw new InvalidRequestException("Układ jest zbyt duży do analizy. Podziel fabrykę na mniejsze części.", List.of());
        }
        long started = System.nanoTime();
        Tableau tableau = new Tableau(program, CANCELLATION, started);
        LinearSolution solution = tableau.solve();
        // A near cancellation can also hide a real pivot. Confirm a conflict with a tighter tolerance.
        if (!solution.feasible() && tableau.droppedTerm) {
            return new Tableau(program, FINE_CANCELLATION, started).solve();
        }
        return solution;
    }

    /**
     * Variables are numbered first, then one slack per constraint. Every row expresses a basic variable by the others; the
     * columns of basic variables would be unit vectors, so only those of the others are kept.
     */
    private static final class Tableau {
        private final LinearProgram program;
        private final double cancellation;
        private final long started;
        private boolean droppedTerm;
        private final int variables;
        private final int constraints;
        private final double[][] a;
        /** Values of the basic variables. */
        private final double[] value;
        /** Scaled right-hand sides of the constraints, from which every value can be added up again. */
        private final double[] bound;
        private final double[] reducedCost;
        private final int[] basic;
        private final int[] nonbasic;
        private final double[] columnScale;
        /** Columns with something in the pivot row; most are empty. */
        private final int[] filled;

        Tableau(LinearProgram program, double cancellation, long started) {
            this.program = program;
            this.cancellation = cancellation;
            this.started = started;
            variables = program.costs().size();
            constraints = program.rows().size();
            a = new double[constraints][variables];
            value = new double[constraints];
            bound = new double[constraints];
            reducedCost = new double[variables];
            basic = new int[constraints];
            nonbasic = new int[variables];
            columnScale = new double[variables];
            filled = new int[variables];
            load();
        }

        /** Rows and columns are scaled to a similar magnitude, as recipes mix 0.02 seeds with 1200 water. */
        private void load() {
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
                reducedCost[c] = finite(program.costs().get(c) * columnScale[c]);
                nonbasic[c] = c;
            }
            for (int r = 0; r < constraints; r++) {
                LinearProgram.Row row = program.rows().get(r);
                for (Map.Entry<Integer, Double> e : row.coefficients().entrySet()) {
                    a[r][e.getKey()] = finite(-e.getValue() * rowScale[r] * columnScale[e.getKey()]);
                }
                bound[r] = finite(-row.bound() * rowScale[r]);
                value[r] = bound[r];
                basic[r] = variables + r;
            }
        }

        private static double finite(double value) {
            if (!Double.isFinite(value)) {
                throw new IllegalStateException("Simplex value is outside numerical range");
            }
            return value;
        }

        private static double scale(double magnitude) {
            return magnitude > 0 ? finite(1 / magnitude) : 1;
        }

        /**
         * The precision is judged against the largest value first, which never takes noise for a contradiction. Only when some
         * constraint turns out to be missed by more than its own terms explain, the same tableau is worked on more closely.
         */
        LinearSolution solve() {
            double precision = FEASIBILITY;
            int limit = 200 + 50 * (variables + constraints);
            for (int iteration = 0; iteration < limit; iteration++) {
                if (Thread.currentThread().isInterrupted() || System.nanoTime() - started > MAXIMUM_SOLVE_NANOS) {
                    throw new InvalidRequestException("Przerwano analizę układu lub przekroczono limit czasu. Podziel fabrykę na mniejsze części.", List.of());
                }
                double noise = precision * largestValue();
                int row = mostViolatedRow(noise);
                if (row < 0) {
                    LinearSolution solution = new LinearSolution(values(noise), Set.of());
                    if (meetsAllConstraints(solution.values())) {
                        return solution;
                    }
                    if (precision == 0) {
                        throw new IllegalStateException("Simplex could not satisfy the original constraints");
                    }
                    precision = precision <= FINEST_FEASIBILITY ? 0 : precision / 10;
                    continue;
                }
                int column = enteringColumn(row);
                if (column < 0) {
                    LinearSolution solution = new LinearSolution(values(noise), Set.of());
                    if (meetsAllConstraints(solution.values())) {
                        return solution;
                    }
                    if (!isContradiction(row)) {
                        throw new IllegalStateException("Simplex could not distinguish rounding noise from infeasibility");
                    }
                    Set<Integer> conflict = conflict(row);
                    if (conflict.isEmpty()) {
                        throw new IllegalStateException("Simplex could not identify contradictory constraints");
                    }
                    return new LinearSolution(new double[0], conflict);
                }
                pivot(row, column);
            }
            throw new IllegalStateException("Simplex did not converge after " + limit + " iterations");
        }

        private double largestValue() {
            double largest = 0;
            for (double v : value) {
                largest = Math.max(largest, Math.abs(v));
            }
            return largest;
        }

        private boolean meetsAllConstraints(double[] values) {
            for (double v : values) {
                if (!Double.isFinite(v) || v < 0) {
                    return false;
                }
            }
            for (LinearProgram.Row row : program.rows()) {
                double left = 0;
                double terms = Math.abs(row.bound());
                for (Map.Entry<Integer, Double> e : row.coefficients().entrySet()) {
                    double term = e.getValue() * values[e.getKey()];
                    left += term;
                    terms += Math.abs(term);
                }
                if (!Double.isFinite(left) || !Double.isFinite(terms) || left < row.bound() - RESIDUAL * terms) {
                    return false;
                }
            }
            return true;
        }

        private int mostViolatedRow(double noise) {
            int chosen = -1;
            double worst = -noise;
            for (int r = 0; r < constraints; r++) {
                if (value[r] < worst) {
                    worst = value[r];
                    chosen = r;
                }
            }
            return chosen;
        }

        /** The value of a row is the sum of the bounds, weighted by the slacks in it. A real contradiction is not lost among them. */
        private boolean isContradiction(int row) {
            double parts = basic[row] < variables ? 0 : Math.abs(bound[basic[row] - variables]);
            for (int c = 0; c < variables; c++) {
                if (nonbasic[c] >= variables && a[row][c] != 0) {
                    parts += Math.abs(a[row][c] * bound[nonbasic[c] - variables]);
                }
            }
            return -value[row] > RESIDUAL * parts;
        }

        /**
         * The cheapest repair under the original objective, without an absolute tolerance on cost ratios.
         * Even a small negative coefficient can be essential. Among equal ratios prefer the largest pivot,
         * then the variable index for deterministic ties.
         */
        private int enteringColumn(int row) {
            double[] coefficients = a[row];
            double best = Double.POSITIVE_INFINITY;
            int chosen = -1;
            for (int c = 0; c < variables; c++) {
                if (coefficients[c] >= 0) {
                    continue;
                }
                double ratio = reducedCost[c] / -coefficients[c];
                if (!Double.isFinite(ratio)) {
                    throw new IllegalStateException("Simplex pivot ratio is outside numerical range");
                }
                if (ratio < best || ratio == best && (chosen < 0 || coefficients[c] < coefficients[chosen]
                        || coefficients[c] == coefficients[chosen] && nonbasic[c] < nonbasic[chosen])) {
                    best = ratio;
                    chosen = c;
                }
            }
            return chosen;
        }

        /** The basic variable of the row and the variable of the column change places. */
        private void pivot(int row, int column) {
            double[] pivotRow = a[row];
            double divisor = pivotRow[column];
            int count = 0;
            for (int c = 0; c < variables; c++) {
                if (c != column && pivotRow[c] != 0) {
                    pivotRow[c] = finite(pivotRow[c] / divisor);
                    filled[count++] = c;
                }
            }
            pivotRow[column] = finite(1 / divisor);
            value[row] = finite(value[row] / divisor);
            for (int r = 0; r < constraints; r++) {
                double[] target = a[r];
                double factor = target[column];
                if (r != row && factor != 0) {
                    for (int i = 0; i < count; i++) {
                        int c = filled[i];
                        double updated = finite(target[c] - factor * pivotRow[c]);
                        // Dividing by round-off left by nearly equal terms can corrupt the whole basis.
                        if (updated != 0 && Math.abs(updated) <= cancellation * Math.abs(target[c])) {
                            updated = 0;
                            droppedTerm = true;
                        }
                        target[c] = updated;
                    }
                    target[column] = finite(-factor / divisor);
                    value[r] = finite(value[r] - factor * value[row]);
                }
            }
            double cost = reducedCost[column];
            for (int i = 0; i < count; i++) {
                reducedCost[filled[i]] = Math.max(0, finite(reducedCost[filled[i]] - cost * pivotRow[filled[i]]));
            }
            reducedCost[column] = finite(-cost / divisor);
            int leaving = basic[row];
            basic[row] = nonbasic[column];
            nonbasic[column] = leaving;
        }

        private double[] values(double noise) {
            double[] values = new double[variables];
            for (int r = 0; r < constraints; r++) {
                if (basic[r] < variables && value[r] > noise) {
                    values[basic[r]] = value[r] * columnScale[basic[r]];
                }
            }
            return values;
        }

        private Set<Integer> conflict(int row) {
            Set<Integer> rows = new LinkedHashSet<>();
            if (basic[row] >= variables) {
                rows.add(basic[row] - variables);
            }
            for (int c = 0; c < variables; c++) {
                if (nonbasic[c] >= variables && a[row][c] != 0) {
                    rows.add(nonbasic[c] - variables);
                }
            }
            return rows;
        }
    }
}
