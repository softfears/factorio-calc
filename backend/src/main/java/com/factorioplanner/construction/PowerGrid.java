package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Wire;
import com.factorioplanner.power.ElectricPole;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

/** Joins the poles of all rows into one network. */
final class PowerGrid {

    private record Span(int from, int to, double length) {
    }

    private final BuildingSite site;
    private final ElectricPole pole;

    PowerGrid(BuildingSite site, ElectricPole pole) {
        this.site = site;
        this.pole = pole;
    }

    /** Adds poles in the column of the first poles, where every row leaves free tiles. */
    void connectRows(List<MachineRow> rows) {
        for (int i = 0; i + 1 < rows.size(); i++) {
            int from = poleRow(rows.get(i));
            int to = poleRow(rows.get(i + 1));
            while (to - from > pole.wireReach()) {
                int next = from + (int) pole.wireReach();
                while (!site.isFree(new Tile(MachineRow.HEAD_WIDTH, next))) {
                    next--;
                }
                if (next <= from) {
                    throw new IllegalStateException("No room for a pole below row " + from);
                }
                site.add(pole.id(), new Tile(MachineRow.HEAD_WIDTH, next), Direction.NORTH, PlacedEntity.PLAIN);
                from = next;
            }
        }
    }

    private static int poleRow(MachineRow row) {
        return row.top() + (row.task.height() - 1) / 2;
    }

    /** The shortest wires that join everything. */
    List<Wire> wires() {
        List<PlacedEntity> entities = site.entities();
        List<Integer> poles = IntStream.range(0, entities.size()).filter(i -> entities.get(i).name().equals(pole.id())).boxed().toList();
        List<Span> spans = new ArrayList<>();
        for (int i = 0; i < poles.size(); i++) {
            for (int j = i + 1; j < poles.size(); j++) {
                PlacedEntity first = entities.get(poles.get(i));
                PlacedEntity second = entities.get(poles.get(j));
                double length = Math.hypot(first.centreX() - second.centreX(), first.centreY() - second.centreY());
                if (length <= pole.wireReach()) {
                    spans.add(new Span(i, j, length));
                }
            }
        }
        spans.sort(Comparator.comparingDouble(Span::length));
        int[] network = IntStream.range(0, poles.size()).toArray();
        List<Wire> wires = new ArrayList<>();
        for (Span span : spans) {
            if (root(network, span.from()) != root(network, span.to())) {
                network[root(network, span.from())] = root(network, span.to());
                wires.add(new Wire(poles.get(span.from()), poles.get(span.to())));
            }
        }
        return wires;
    }

    private static int root(int[] network, int index) {
        int root = index;
        while (network[root] != root) {
            root = network[root];
        }
        network[index] = root;
        return root;
    }
}
