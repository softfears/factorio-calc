package com.factorioplanner.calculation;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class DualSimplexSolverTest {

    private final DualSimplexSolver solver = new DualSimplexSolver();

    @Test
    void rejectsAnOversizedMatrixBeforeAllocation() {
        LinearProgram program = new LinearProgram();
        for (int i = 0; i < 10_000; i++) program.addVariable(1);
        for (int i = 0; i < 10_000; i++) program.addAtLeast(Map.of(0, 1.0), 1);
        assertThatThrownBy(() -> solver.solve(program))
                .isInstanceOf(com.factorioplanner.common.InvalidRequestException.class);
    }

    @Test
    void findsTheCheapestCombination() {
        // min 2x + 3y, x + y >= 4, x + 3y >= 6  ->  x = 3, y = 1
        LinearProgram program = new LinearProgram();
        int x = program.addVariable(2);
        int y = program.addVariable(3);
        program.addAtLeast(Map.of(x, 1.0, y, 1.0), 4);
        program.addAtLeast(Map.of(x, 1.0, y, 3.0), 6);

        LinearSolution solution = solver.solve(program);

        assertThat(solution.feasible()).isTrue();
        assertThat(solution.values()).containsExactly(new double[]{3, 1}, within(1e-9));
    }

    @Test
    void doesNothingWhenNothingIsDemanded() {
        LinearProgram program = new LinearProgram();
        int x = program.addVariable(1);
        program.addAtLeast(Map.of(x, 1.0), 0);

        assertThat(solver.solve(program).values()).containsExactly(0.0);
    }

    @Test
    void namesTheContradictingConstraints() {
        LinearProgram program = new LinearProgram();
        int x = program.addVariable(1);
        int y = program.addVariable(1);
        int needsMore = program.addAtLeast(Map.of(x, 1.0), 5);
        int limit = program.addAtLeast(Map.of(x, -1.0), -3);
        int unrelated = program.addAtLeast(Map.of(y, 1.0), 1);

        assertThat(solver.solve(program).conflictingRows()).contains(needsMore, limit).doesNotContain(unrelated);
    }

    @Test
    void keepsPrecisionWhenMagnitudesDiffer() {
        LinearProgram program = new LinearProgram();
        int x = program.addVariable(0.0001);
        int y = program.addVariable(1);
        program.addAtLeast(Map.of(x, 1200.0, y, -0.0002), 0);
        program.addAtLeast(Map.of(y, 0.0005), 3e4);

        double[] values = solver.solve(program).values();

        assertThat(values[y]).isCloseTo(6e7, within(1e-3));
        assertThat(values[x]).isCloseTo(10, within(1e-9));
    }

    @Test
    void everySolutionMeetsAllConstraints() {
        Random random = new Random(7);
        for (int run = 0; run < 50; run++) {
            LinearProgram program = new LinearProgram();
            int variables = 20;
            for (int i = 0; i < variables; i++) {
                program.addVariable(1 + random.nextInt(3));
            }
            for (int r = 0; r < 15; r++) {
                Map<Integer, Double> row = new HashMap<>();
                for (int i = 0; i < variables; i++) {
                    if (random.nextInt(3) == 0) {
                        row.put(i, (double) (1 + random.nextInt(9)));
                    }
                }
                row.put(r, 1.0);
                program.addAtLeast(row, random.nextInt(50));
            }
            double[] values = solver.solve(program).values();
            for (LinearProgram.Row row : program.rows()) {
                double left = row.coefficients().entrySet().stream().mapToDouble(e -> e.getValue() * values[e.getKey()]).sum();
                assertThat(left).isGreaterThanOrEqualTo(row.bound() - 1e-7);
            }
        }
    }

    @Test
    void meetsASmallDemandBesideAHugeOne() {
        LinearProgram program = new LinearProgram();
        int plates = program.addVariable(1);
        int satellites = program.addVariable(1);
        program.addAtLeast(Map.of(plates, 1.0), 1.6e7);
        program.addAtLeast(Map.of(satellites, 1.0), 1e-4);

        assertThat(solver.solve(program).values()).containsExactly(new double[]{1.6e7, 1e-4}, within(1e-12));
    }

    @Test
    void noticesASmallContradictionBesideAHugeDemand() {
        LinearProgram program = new LinearProgram();
        int plates = program.addVariable(1);
        int satellites = program.addVariable(1);
        program.addAtLeast(Map.of(plates, 1.0), 1.6e7);
        int needsMore = program.addAtLeast(Map.of(satellites, 1.0), 1e-4);
        int limit = program.addAtLeast(Map.of(satellites, -1.0), -5e-5);

        assertThat(solver.solve(program).conflictingRows()).containsExactlyInAnyOrder(needsMore, limit);
    }

    @Test
    void doesNotDropATinyDemandAfterReachingThePrecisionLimit() {
        LinearProgram program = new LinearProgram();
        int large = program.addVariable(1);
        int small = program.addVariable(1);
        program.addAtLeast(Map.of(large, 1.0), 1e9);
        program.addAtLeast(Map.of(small, 1.0), 1e-8);

        LinearSolution solution = solver.solve(program);

        assertThat(solution.feasible()).isTrue();
        assertThat(solution.values()[large]).isEqualTo(1e9);
        assertThat(solution.values()[small]).isCloseTo(1e-8, within(1e-16));
    }

    @Test
    void doesNotChangeTheObjectiveToBreakTies() {
        LinearProgram program = new LinearProgram();
        int expensive = program.addVariable(1e-10);
        int free = program.addVariable(0);
        program.addAtLeast(Map.of(expensive, 1.0, free, 1.0), 1e9);

        assertThat(solver.solve(program).values()).containsExactly(0.0, 1e9);
    }

    @Test
    void aSmallPivotIsNotEvidenceOfInfeasibility() {
        LinearProgram program = new LinearProgram();
        int x = program.addVariable(1);
        int y = program.addVariable(1);
        program.addAtLeast(Map.of(x, 1e-12, y, 1.0), 1);
        program.addAtLeast(Map.of(y, -1.0), 0);
        program.addAtLeast(Map.of(x, 1.0), 0);

        LinearSolution solution = solver.solve(program);

        assertThat(solution.feasible()).isTrue();
        assertThat(solution.values()).containsExactly(new double[]{1e12, 0}, within(1e-3));
    }

    @Test
    void proportionalTermsDoNotLeaveASpuriousPivot() {
        LinearProgram program = new LinearProgram();
        int x = program.addVariable(0);
        int y = program.addVariable(0);
        int shortage = program.addVariable(1);
        // The second row needs seven times the first. Scaling gives slightly different doubles for 1/5 and 7/35.
        program.addAtLeast(Map.of(x, 5.0, y, 1.0), 10);
        program.addAtLeast(Map.of(x, -35.0, y, -7.0, shortage, 1.0), -35);
        program.addAtLeast(Map.of(y, 1.0), 0);

        LinearSolution solution = solver.solve(program);

        assertThat(solution.feasible()).isTrue();
        assertThat(solution.values()[shortage]).isCloseTo(35, within(1e-10));
    }

    @Test
    void aRealDifferenceBetweenAlmostProportionalRowsCanBeEssential() {
        LinearProgram program = new LinearProgram();
        int x = program.addVariable(1);
        int y = program.addVariable(0);
        double gap = Math.scalb(1.0, -44);
        program.addAtLeast(Map.of(x, 1.0, y, -(1 - gap)), 1);
        program.addAtLeast(Map.of(x, -1.0, y, 1.0), 0);

        LinearSolution solution = solver.solve(program);

        assertThat(solution.feasible()).isTrue();
        assertThat(solution.values()).containsExactly(1 / gap, 1 / gap);
    }

    @Test
    void recheckingAConflictDoesNotTurnRoundOffIntoAPivot() {
        LinearProgram program = new LinearProgram();
        int x = program.addVariable(0);
        int y = program.addVariable(0);
        int z = program.addVariable(3);
        int w = program.addVariable(1);
        program.addAtLeast(Map.of(x, 3.0, y, -3.0, z, 7.0, w, 7.0), 179);
        program.addAtLeast(Map.of(y, 7.0, w, -1.0), 271);
        int demand = program.addAtLeast(Map.of(x, 1.0), 3);
        int limit = program.addAtLeast(Map.of(x, -1.0), -1);

        assertThat(solver.solve(program).conflictingRows()).containsExactlyInAnyOrder(demand, limit);
    }

    @Test
    void considersASmallPivotWhenItIsCheaperThanALargeOne() {
        LinearProgram program = new LinearProgram();
        int free = program.addVariable(0);
        int expensive = program.addVariable(1);
        program.addAtLeast(Map.of(free, 1e-12, expensive, 1.0), 1);
        program.addAtLeast(Map.of(free, 1.0), 0);

        assertThat(solver.solve(program).values()).containsExactly(new double[]{1e12, 0}, within(1e-3));
    }

    @Test
    void refusesInvalidNumbersAndVariableIndicesBeforeAddingARow() {
        LinearProgram program = new LinearProgram();
        int x = program.addVariable(1);

        for (double invalid : new double[]{Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            assertThatThrownBy(() -> program.addAtLeast(Map.of(x, 1.0), invalid)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> program.addAtLeast(Map.of(x, invalid), 1)).isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> program.addAtLeast(Map.of(-1, 1.0), 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> program.addAtLeast(Map.of(x + 1, 1.0), 1)).isInstanceOf(IllegalArgumentException.class);
        assertThat(program.rows()).isEmpty();
    }

    record Reference(String name, List<Double> costs, List<List<Object>> rows, Double optimum) {

        LinearProgram program(Set<Integer> chosen) {
            LinearProgram program = new LinearProgram();
            costs.forEach(program::addVariable);
            for (int r = 0; r < rows.size(); r++) {
                if (chosen == null || chosen.contains(r)) {
                    Map<Integer, Double> coefficients = new HashMap<>();
                    ((Map<?, ?>) rows.get(r).get(1)).forEach((k, v) -> coefficients.put(Integer.valueOf(k.toString()), ((Number) v).doubleValue()));
                    program.addAtLeast(coefficients, ((Number) rows.get(r).getFirst()).doubleValue());
                }
            }
            return program;
        }
    }

    /** Programs of real factories and random ones made to be hard, with the optimum found by HiGHS: tools/solver-reference. */
    static List<Reference> references() throws IOException {
        try (InputStream file = DualSimplexSolverTest.class.getResourceAsStream("/linear-programs.json")) {
            return List.of(new ObjectMapper().readValue(file, Reference[].class));
        }
    }

    @ParameterizedTest
    @MethodSource("references")
    void agreesWithAnIndependentSolver(Reference reference) {
        LinearProgram program = reference.program(null);

        LinearSolution solution = solver.solve(program);

        assertThat(solution.feasible()).isEqualTo(reference.optimum() != null);
        if (!solution.feasible()) {
            assertThat(solver.solve(reference.program(solution.conflictingRows())).feasible()).as("named rows alone").isFalse();
            return;
        }
        double cost = 0;
        for (int i = 0; i < reference.costs().size(); i++) {
            assertThat(solution.values()[i]).isNotNegative();
            cost += reference.costs().get(i) * solution.values()[i];
        }
        // HiGHS may miss a demand by 1e-10, which saves it up to a thousand times as much of the cost.
        assertThat(cost).isCloseTo(reference.optimum(), within(1e-7 * Math.max(1, reference.optimum())));
        for (LinearProgram.Row row : program.rows()) {
            double left = 0;
            double terms = Math.abs(row.bound());
            for (Map.Entry<Integer, Double> e : row.coefficients().entrySet()) {
                left += e.getValue() * solution.values()[e.getKey()];
                terms += Math.abs(e.getValue() * solution.values()[e.getKey()]);
            }
            assertThat(left).isGreaterThanOrEqualTo(row.bound() - 1e-7 * terms);
        }
    }

    @Test
    void rejectsNegativeCosts() {
        assertThatThrownBy(() -> new LinearProgram().addVariable(-1)).isInstanceOf(IllegalArgumentException.class);
    }
}
