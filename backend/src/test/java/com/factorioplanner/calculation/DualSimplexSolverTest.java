package com.factorioplanner.calculation;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class DualSimplexSolverTest {

    private final DualSimplexSolver solver = new DualSimplexSolver();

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
                Map<Integer, Double> row = new java.util.HashMap<>();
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
    void rejectsNegativeCosts() {
        assertThatThrownBy(() -> new LinearProgram().addVariable(-1)).isInstanceOf(IllegalArgumentException.class);
    }
}
