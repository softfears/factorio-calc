package com.factorioplanner.construction;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Places the belts of the main bus in groups of up to four with two free tiles between groups, so that a branch can
 * dive under a whole group. Groups that are never in use at the same time share columns.
 */
final class BusColumns {

    static final int GROUP = 4;
    static final int GAP = 2;
    private static final int MOST_ITEMS = 2;

    private static final class Group {
        final List<BusItem> items = new ArrayList<>();
        int belts;
        int first = Integer.MAX_VALUE;
        int last = Integer.MIN_VALUE;
        /** Tiles between the group and the areas beside the bus. */
        int distance;

        void add(BusItem item) {
            items.add(item);
            belts += item.columns.length;
            first = Math.min(first, item.firstModule);
            last = Math.max(last, item.lastModule);
        }

        int growth(BusItem item) {
            return Math.max(0, first - item.firstModule) + Math.max(0, item.lastModule - last)
                    + Math.max(0, item.firstModule - first) + Math.max(0, last - item.lastModule);
        }

        /** Pipes keep their columns from top to bottom. */
        boolean overlaps(Group other) {
            return isFluid() || other.isFluid() || first <= other.last && other.first <= last;
        }

        boolean isFluid() {
            return items.getFirst().isFluid();
        }

        int width() {
            return belts + (belts - 1) / GROUP * GAP;
        }

        int uses() {
            return items.stream().mapToInt(i -> i.uses).max().orElse(0);
        }

        void setColumns() {
            int west = -distance - width();
            int number = 0;
            for (BusItem item : items) {
                for (int i = 0; i < item.columns.length; i++) {
                    item.columns[i] = west + number + number / GROUP * GAP;
                    number++;
                }
            }
        }
    }

    private BusColumns() {
    }

    /** Busy groups come close to the areas; pipes, which are rare, stay behind them. */
    static void assign(List<BusItem> items) {
        List<Group> groups = new ArrayList<>();
        for (BusItem item : items.stream().sorted(Comparator.comparing(BusItem::isFluid).thenComparingInt(i -> -i.columns.length)).toList()) {
            Group group = item.isFluid() || item.packs != null ? null : groups.stream()
                    .filter(g -> g.items.size() < MOST_ITEMS && !g.isFluid() && g.items.getFirst().packs == null && g.belts + item.columns.length <= GROUP)
                    .min(Comparator.comparingInt(g -> g.growth(item))).orElse(null);
            if (group == null) {
                group = new Group();
                groups.add(group);
            }
            group.add(item);
        }
        groups.sort(Comparator.comparing((Group g) -> g.isFluid()).thenComparingInt(g -> -g.uses()));
        List<Group> placed = new ArrayList<>();
        for (Group group : groups) {
            group.distance = GAP;
            while (true) {
                Group other = placed.stream().filter(p -> p.overlaps(group) && p.distance < group.distance + group.width() + GAP
                        && group.distance < p.distance + p.width() + GAP).findFirst().orElse(null);
                if (other == null) {
                    break;
                }
                group.distance = other.distance + other.width() + GAP;
            }
            placed.add(group);
            group.setColumns();
        }
    }
}
