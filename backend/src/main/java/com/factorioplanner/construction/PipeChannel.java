package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Port;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;

/** Pipes: one along every row that uses a fluid, joined by vertical ones east of the rows. */
final class PipeChannel {

    /** One free column between pipes, because pipes that touch are connected. */
    private static final int COLUMN_WIDTH = 2;

    /** A pipe along a row, from its first machine to the vertical pipe. */
    private record Trunk(int row, int west) {
    }

    private static final class Column {
        final ItemNet net;
        final List<Trunk> trunks;
        int x;

        Column(ItemNet net, List<Trunk> trunks) {
            this.net = net;
            this.trunks = trunks;
        }
    }

    private final BuildingSite site;
    private final int west;
    private final int north;
    private final int south;
    private final int undergroundDistance;
    private final List<Column> columns = new ArrayList<>();

    PipeChannel(BuildingSite site, int west, int north, int south, int undergroundDistance) {
        this.site = site;
        this.west = west;
        this.north = north;
        this.south = south;
        this.undergroundDistance = undergroundDistance;
    }

    void add(ItemNet net, List<MachineRow> rows) {
        List<Trunk> trunks = new ArrayList<>();
        for (MachineRow row : rows) {
            int machine = MachineRow.HEAD_WIDTH + row.design().machineColumn(0);
            row.design().fluids().stream().filter(f -> f.fluid().equals(net.item))
                    .filter(f -> (f.isOutput() ? net.producers : net.consumers).contains(row.task.nodeId()))
                    .forEach(f -> trunks.add(new Trunk(row.top() + f.trunkRow(), machine + f.column(row.task.width()))));
        }
        columns.add(new Column(net, trunks));
    }

    void build() {
        columns.sort(Comparator.comparingInt(c -> ends(c).getLast() - ends(c).getFirst()));
        List<List<int[]>> taken = new ArrayList<>();
        for (Column column : columns) {
            List<Integer> ends = ends(column);
            int index = 0;
            while (index < taken.size() && taken.get(index).stream()
                    .anyMatch(t -> t[0] <= ends.getLast() + 1 && ends.getFirst() - 1 <= t[1])) {
                index++;
            }
            if (index == taken.size()) {
                taken.add(new ArrayList<>());
            }
            taken.get(index).add(new int[]{ends.getFirst(), ends.getLast()});
            column.x = west + COLUMN_WIDTH * index;
        }
        for (Column column : columns) {
            for (Trunk trunk : column.trunks) {
                for (int x = trunk.west(); x < column.x; x++) {
                    site.pipe(new Tile(x, trunk.row()));
                }
            }
            buildVertical(column);
        }
    }

    /** Rows in which the vertical pipe is connected to something. */
    private List<Integer> ends(Column column) {
        TreeSet<Integer> rows = new TreeSet<>(column.trunks.stream().map(Trunk::row).toList());
        if (column.net.isSupplied) {
            rows.add(north);
        }
        if (column.net.isDelivered) {
            rows.add(south);
        }
        return List.copyOf(rows);
    }

    private void buildVertical(Column column) {
        List<Integer> ends = ends(column);
        ends.forEach(row -> site.pipe(new Tile(column.x, row)));
        for (int i = 0; i + 1 < ends.size(); i++) {
            int from = ends.get(i) + 1;
            int to = ends.get(i + 1) - 1;
            if (to <= from) {
                if (to == from) {
                    site.pipe(new Tile(column.x, from));
                }
                continue;
            }
            while (to - from > undergroundDistance) {
                int exit = from + undergroundDistance;
                while (isCrossed(column, exit) || isCrossed(column, exit + 1) || exit + 1 >= to) {
                    exit--;
                }
                site.undergroundPipe(new Tile(column.x, from), new Tile(column.x, exit));
                from = exit + 1;
            }
            site.undergroundPipe(new Tile(column.x, from), new Tile(column.x, to));
        }
    }

    private boolean isCrossed(Column column, int row) {
        return columns.stream().anyMatch(c -> c.x > column.x && c.trunks.stream().anyMatch(t -> t.row() == row));
    }

    List<Port> ports() {
        List<Port> ports = new ArrayList<>();
        for (Column column : columns) {
            if (column.net.isSupplied) {
                ports.add(new Port(column.net.item, true, column.net.supply, column.x, north));
            }
            if (column.net.isDelivered) {
                ports.add(new Port(column.net.item, false, column.net.delivery, column.x, south));
            }
        }
        return ports;
    }
}
