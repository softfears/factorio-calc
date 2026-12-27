package com.factorioplanner.construction;

import java.util.stream.IntStream;

/** A row of machines with its place on the site. */
final class MachineRow {

    /** Columns between the vertical belts and the first pole, where belts change rows and items meet. */
    static final int HEAD_WIDTH = 5;

    final RowTask task;
    final int machines;
    private RowDesign design;
    private int top;

    MachineRow(RowTask task, int machines) {
        this.task = task;
        this.machines = machines;
    }

    RowDesign design() {
        return design;
    }

    void setDesign(RowDesign design) {
        this.design = design;
    }

    int top() {
        return top;
    }

    void setTop(int top) {
        this.top = top;
    }

    double plannedRate(String item, boolean isOutput) {
        return task.plannedRate(item, isOutput) * machines;
    }

    /** Row of the site at which the item reaches or leaves the block. */
    int entry(String item, boolean isOutput) {
        return top + design.entry(item, isOutput);
    }

    IntStream entries() {
        return design.entries().map(e -> e + top);
    }

    int right() {
        return HEAD_WIDTH + design.width(machines) - 1;
    }
}
