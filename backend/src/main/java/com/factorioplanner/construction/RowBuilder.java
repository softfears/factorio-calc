package com.factorioplanner.construction;

import com.factorioplanner.construction.PlacedEntity.InserterFilter;
import com.factorioplanner.construction.PlacedEntity.MachineWork;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.machine.Machine;

import java.util.ArrayList;
import java.util.List;

/** Puts the machines of a row on the site with their inserters, belts, pipes and poles. */
final class RowBuilder {

    /** Column in which two items meet to share a belt. */
    private static final int JUNCTION_COLUMN = 1;
    /** Column in which the belt behind the first one moves next to it. */
    private static final int SHIFT_COLUMN = 3;

    private final BuildingSite site;
    private final String poleId;

    RowBuilder(BuildingSite site, String poleId) {
        this.site = site;
        this.poleId = poleId;
    }

    void build(MachineRow row) {
        for (int i = 0; i < row.machines; i++) {
            buildMachine(row, MachineRow.HEAD_WIDTH + row.design().machineColumn(i));
        }
        int middle = row.top() + (row.task.height() - 1) / 2;
        for (int column : row.design().poleColumns(row.machines)) {
            site.add(poleId, new Tile(MachineRow.HEAD_WIDTH + column, middle), Direction.NORTH, PlacedEntity.PLAIN);
        }
        int last = MachineRow.HEAD_WIDTH + row.design().machineColumn(row.machines - 1) + row.task.width() - 1;
        for (RowBelt belt : row.design().belts()) {
            if (belt.isOutput()) {
                buildOutput(belt, row.top(), last);
            } else {
                buildInput(belt, row.top(), last);
            }
        }
    }

    private void buildMachine(MachineRow row, int left) {
        RowTask task = row.task;
        RowDesign design = row.design();
        Machine machine = task.machine();
        boolean choosesItself = machine.categories().contains("smelting");
        site.add(new PlacedEntity(machine.id(), left, row.top(), task.width(), task.height(),
                Direction.NORTH.turned(design.quarterTurns()),
                new MachineWork(choosesItself ? null : task.process().recipe().id(), task.process().performance().setup())));
        for (RowInserter inserter : design.inserters()) {
            // The game's direction of an inserter points to where it picks up.
            Direction pickup = inserter.isOutput() ? inserter.side().outwards.opposite() : inserter.side().outwards;
            site.add(inserter.inserter().id(), new Tile(left + inserter.offset(), row.top() + inserter.side().row(1, task.height())), pickup,
                    inserter.filterId() == null ? PlacedEntity.PLAIN : new InserterFilter(inserter.filterId()));
        }
        if (design.isWide()) {
            for (RowSide side : RowSide.values()) {
                site.add(poleId, new Tile(left + task.width() / 2, row.top() + side.row(1, task.height())), Direction.NORTH, PlacedEntity.PLAIN);
            }
        }
        for (RowFluid fluid : design.fluids()) {
            int column = left + fluid.column(task.width());
            int start = row.top() + fluid.side().row(1, task.height());
            if (fluid.isBeside()) {
                site.pipe(new Tile(column, row.top() + fluid.port().offset()));
                start = row.top() + fluid.port().offset() + fluid.side().outwards.dy;
            }
            site.undergroundPipe(new Tile(column, start), new Tile(column, row.top() + fluid.exitRow()));
        }
    }

    private void buildInput(RowBelt plan, int top, int last) {
        Belt belt = plan.belt();
        int row = top + plan.row();
        int junction = top + plan.junction();
        int start = 0;
        if (plan.items().size() > 1) {
            for (int entry : plan.entries()) {
                Tile corner = new Tile(JUNCTION_COLUMN, top + entry);
                Direction inwards = corner.towards(new Tile(JUNCTION_COLUMN, junction));
                site.beltTile(belt, new Tile(0, top + entry), Direction.EAST);
                for (Tile tile = corner; tile.y() != junction; tile = tile.next(inwards)) {
                    site.beltTile(belt, tile, inwards);
                }
            }
            start = JUNCTION_COLUMN;
        }
        List<Tile> corners = new ArrayList<>(List.of(new Tile(start, junction)));
        if (junction != row) {
            corners.add(new Tile(SHIFT_COLUMN, junction));
            corners.add(new Tile(SHIFT_COLUMN, row));
        }
        corners.add(new Tile(last, row));
        site.belt(belt, corners.toArray(Tile[]::new));
    }

    private void buildOutput(RowBelt plan, int top, int last) {
        int row = top + plan.row();
        int exit = top + plan.junction();
        List<Tile> corners = new ArrayList<>(List.of(new Tile(last, row)));
        if (exit != row) {
            corners.add(new Tile(SHIFT_COLUMN, row));
            corners.add(new Tile(SHIFT_COLUMN, exit));
        }
        corners.add(new Tile(0, exit));
        site.belt(plan.belt(), corners.toArray(Tile[]::new));
    }
}
