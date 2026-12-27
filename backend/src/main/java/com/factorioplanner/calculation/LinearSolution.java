package com.factorioplanner.calculation;

import java.util.Set;

/**
 * @param values          value of every variable; empty when the program is infeasible
 * @param conflictingRows rows that cannot all be met; empty when the program is feasible
 */
public record LinearSolution(double[] values, Set<Integer> conflictingRows) {

    public boolean feasible() {
        return conflictingRows.isEmpty();
    }
}
