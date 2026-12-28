package com.factorioplanner.construction;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Places the belts of the main bus in groups with two free tiles between them, so that a branch can dive under a whole
 * group. Items that are never on the bus at the same time share columns.
 */
final class BusColumns {

    /** Belts of one item that stand side by side at most, because larger numbers cannot be balanced together. */
    static final int GROUP = 4;
    static final int GAP = 2;
    /** Belts of several items side by side. */
    private static final int WIDEST = 6;

    /** Columns side by side, each with the items that use it one after another. */
    private static final class Group {
        final List<List<BusItem>> columns;
        int uses;

        Group(int width) {
            columns = IntStream.range(0, width).mapToObj(i -> (List<BusItem>) new ArrayList<BusItem>()).toList();
        }

        /** @return first of so many neighbouring columns that are free as long as the item is on the bus, or -1 */
        int room(BusItem item, int belts) {
            return IntStream.rangeClosed(0, columns.size() - belts)
                    .filter(first -> columns.subList(first, first + belts).stream().flatMap(List::stream).noneMatch(i -> overlap(i, item)))
                    .findFirst().orElse(-1);
        }

        private static boolean overlap(BusItem first, BusItem second) {
            return first.firstModule <= second.lastModule && second.firstModule <= first.lastModule;
        }
    }

    /** Where a part of an item's belts goes. */
    private record Stretch(BusItem item, int firstBelt, Group group, int firstColumn, int belts) {
    }

    private BusColumns() {
    }

    /**
     * Busy groups come close to the areas in the east; pipes, which are rare and keep their columns from top to bottom,
     * stay behind them.
     *
     * @param dive tiles that a belt can pass below at once
     */
    static void assign(List<BusItem> items, int dive) {
        int width = Math.clamp(dive, GROUP, WIDEST);
        int pipesInRow = Math.max(1, (dive + 1) / 2);
        // Groups that have to stand next to each other make one entry.
        List<List<Group>> blocks = new ArrayList<>();
        List<Stretch> stretches = new ArrayList<>();
        List<BusItem> belts = items.stream().filter(i -> !i.isFluid())
                .sorted(Comparator.comparing((BusItem i) -> i.packs != null).thenComparingInt(i -> -i.columns.length).thenComparingInt(i -> i.firstModule)).toList();
        for (BusItem item : belts) {
            int count = item.columns.length;
            if (item.packs != null) {
                // Packs turn beside their belt, so nothing may stand there.
                add(blocks, stretches, item, List.of(new Group(1)));
            } else if (count > GROUP) {
                add(blocks, stretches, item, IntStream.range(0, Math.ceilDiv(count, GROUP)).mapToObj(i -> new Group(GROUP)).toList());
            } else {
                Group group = blocks.stream().flatMap(List::stream).filter(g -> g.columns.size() > 1 && g.room(item, count) >= 0).findFirst().orElse(null);
                if (group == null) {
                    add(blocks, stretches, item, List.of(new Group(Math.max(width, count))));
                } else {
                    place(stretches, item, 0, group, count);
                }
            }
        }
        blocks.sort(Comparator.comparingInt(b -> -b.stream().mapToInt(g -> g.uses).max().orElse(0)));
        int distance = GAP;
        for (List<Group> block : blocks) {
            for (Group group : block.reversed()) {
                int unused = (int) group.columns.reversed().stream().takeWhile(List::isEmpty).count();
                int used = group.columns.size() - unused;
                int west = -distance - used;
                stretches.stream().filter(s -> s.group == group)
                        .forEach(s -> Arrays.setAll(s.item.columns, i -> i >= s.firstBelt && i < s.firstBelt + s.belts ? west + s.firstColumn + i - s.firstBelt : s.item.columns[i]));
                distance += used + GAP;
            }
        }
        List<BusItem> pipes = items.stream().filter(BusItem::isFluid).sorted(Comparator.comparingInt(i -> -i.uses)).toList();
        for (int i = 0; i < pipes.size(); i++) {
            pipes.get(i).columns[0] = -distance - 1;
            distance += (i + 1) % pipesInRow == 0 ? 1 + GAP : 2;
        }
    }

    private static void add(List<List<Group>> blocks, List<Stretch> stretches, BusItem item, List<Group> groups) {
        blocks.add(groups);
        for (int i = 0; i < groups.size(); i++) {
            int first = i * GROUP;
            place(stretches, item, first, groups.get(i), Math.min(GROUP, item.columns.length - first));
        }
    }

    private static void place(List<Stretch> stretches, BusItem item, int firstBelt, Group group, int belts) {
        int column = group.room(item, belts);
        group.columns.subList(column, column + belts).forEach(c -> c.add(item));
        group.uses = Math.max(group.uses, item.uses);
        stretches.add(new Stretch(item, firstBelt, group, column, belts));
    }
}
