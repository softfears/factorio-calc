package com.factorioplanner.construction;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class SmeltingRowsTest {
    @ParameterizedTest
    @CsvSource({"1,1,1", "51,50,1", "101,100,1", "201,100,1", "103,100,5", "24,12,3", "1000,73,1"})
    void foldsEveryRequiredFurnaceIntoRowsWithinCapacity(int machines, int capacity, int minimumRows) {
        var rows = SmeltingCentre.rowSizes(machines, capacity, minimumRows);
        assertThat(rows).hasSize(Math.max(Math.ceilDiv(machines, capacity), minimumRows))
                .allSatisfy(n -> assertThat(n).isBetween(1, capacity));
        assertThat(rows.stream().mapToInt(Integer::intValue).sum()).isEqualTo(machines);
        assertThat(rows.getFirst() - rows.getLast()).isBetween(0, 1);
    }
}
