package com.factorioplanner.construction;

import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

/**
 * Cross-section of a row of equal machines: which belt and pipe runs where. Rows are counted from the top of the machines.
 *
 * @param quarterTurns  how far the machines are turned clockwise
 * @param inserterShare part of the full speed of the machines that their inserters can keep up with
 */
record RowDesign(RowTask task, int quarterTurns, List<RowBelt> belts, List<RowFluid> fluids, List<RowInserter> inserters,
                 double inserterShare) {

    /** Widest group of machines between two poles that both poles together can power. */
    private static final int WIDEST_SECTION = 6;

    RowBelt belt(String item, boolean isOutput) {
        return find(item, isOutput).orElseThrow();
    }

    private Optional<RowBelt> find(String item, boolean isOutput) {
        return belts.stream().filter(b -> b.isOutput() == isOutput && b.items().contains(item)).findFirst();
    }

    int entry(String item, boolean isOutput) {
        RowBelt belt = belt(item, isOutput);
        return belt.entries().get(belt.items().indexOf(item));
    }

    IntStream entries() {
        return belts.stream().flatMapToInt(b -> b.entries().stream().mapToInt(Integer::intValue));
    }

    int top() {
        return Math.min(-1, occupiedRows().min().orElse(0));
    }

    int bottom() {
        return Math.max(task.height(), occupiedRows().max().orElse(0));
    }

    private IntStream occupiedRows() {
        return IntStream.concat(belts.stream().mapToInt(RowBelt::row), fluids.stream().mapToInt(RowFluid::trunkRow));
    }

    boolean isWide() {
        return task.width() > WIDEST_SECTION;
    }

    private int columnsBeside(int column) {
        return fluids.stream().anyMatch(f -> f.isBeside() && f.column(task.width()) == column) ? 1 : 0;
    }

    private boolean hasPipesBeside() {
        return fluids.stream().anyMatch(RowFluid::isBeside);
    }

    private int machinesPerSection() {
        return hasPipesBeside() ? 1 : Math.max(1, WIDEST_SECTION / task.width());
    }

    private int sectionWidth() {
        return machinesPerSection() * task.width() + columnsBeside(-1) + columnsBeside(task.width());
    }

    /** Left edge of a machine, counted from the first pole of the row. */
    int machineColumn(int index) {
        int section = index / machinesPerSection();
        return section * (sectionWidth() + 1) + 1 + columnsBeside(-1) + index % machinesPerSection() * task.width();
    }

    /** Columns with a pole: before every section and after the last machine. */
    List<Integer> poleColumns(int machines) {
        int sections = (machines + machinesPerSection() - 1) / machinesPerSection();
        return IntStream.concat(IntStream.range(0, sections).map(s -> s * (sectionWidth() + 1)), IntStream.of(width(machines) - 1))
                .boxed().toList();
    }

    /** Tiles from the first pole to the last. */
    int width(int machines) {
        return machineColumn(machines - 1) + task.width() + columnsBeside(task.width()) + 1;
    }
}
