package com.factorioplanner.construction;

import com.factorioplanner.construction.ItemNet.Stop;
import com.factorioplanner.construction.ItemNet.Track;
import com.factorioplanner.logistics.Belt;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Vertical belts west of the rows. Every belt has a free column beside it for splitters, and dives under the
 * horizontal belts of its neighbours. Rows keep their entries three tiles apart, so there is always room to dive.
 */
final class BeltChannel {

    private static final int COLUMN_WIDTH = 2;

    /** A vertical belt and the horizontal ones that belong to it. */
    private static final class Column {
        final ItemNet net;
        final Track track;
        /** Collects from rows that stand below their users and brings the items up. */
        final boolean isCollector;
        int x;

        Column(ItemNet net, Track track, boolean isCollector) {
            this.net = net;
            this.track = track;
            this.isCollector = isCollector;
        }
    }

    private enum Splitter {
        /** Takes the belt and the free column to the east. */
        OWN,
        /** Takes the belt and the free column of its western neighbour. */
        SHARED
    }

    private record SplitterPlan(Splitter kind, String preferred) {
    }

    private record Horizontal(int row, int west) {
    }

    private final BuildingSite site;
    private final int north;
    private final int south;
    private final List<List<Column>> groups = new ArrayList<>();
    private final List<Horizontal> horizontals = new ArrayList<>();
    private final Map<ItemNet, Integer> bands;

    /** @param bands first free row above the first user (of a loop: above its first row) for nets that turn or split there */
    BeltChannel(BuildingSite site, int north, int south, Map<ItemNet, Integer> bands) {
        this.site = site;
        this.north = north;
        this.south = south;
        this.bands = bands;
    }

    /** Free rows that a net needs above its first user. */
    static int bandHeight(ItemNet net, boolean isLoop) {
        if (isLoop) {
            return 3;
        }
        return 2 * (int) net.tracks.stream().filter(t -> t.overflows).count();
    }

    void add(ItemNet net, boolean isLoop) {
        List<Column> group = new ArrayList<>();
        for (Track track : net.tracks) {
            if (isLoop && !track.sources.isEmpty()) {
                group.add(new Column(net, track, true));
            }
            group.add(new Column(net, track, false));
        }
        groups.add(group);
    }

    // --- places ----------------------------------------------------------------------------------

    /** Short belts lie next to the machines. Belts that do not overlap share a column. */
    void assignColumns() {
        List<List<int[]>> taken = new ArrayList<>();
        groups.sort(Comparator.comparingInt(g -> span(g)[1] - span(g)[0]));
        for (List<Column> group : groups) {
            int[] span = span(group);
            int first = 0;
            while (!isFree(taken, first, group.size(), span)) {
                first++;
            }
            for (int i = 0; i < group.size(); i++) {
                while (taken.size() <= first + i) {
                    taken.add(new ArrayList<>());
                }
                taken.get(first + i).add(span);
                group.get(group.size() - 1 - i).x = -COLUMN_WIDTH * (first + i + 1);
            }
        }
        groups.forEach(g -> g.forEach(this::findHorizontals));
    }

    private static boolean isFree(List<List<int[]>> taken, int first, int width, int[] span) {
        for (int i = first; i < Math.min(first + width, taken.size()); i++) {
            if (taken.get(i).stream().anyMatch(t -> t[0] <= span[1] && span[0] <= t[1])) {
                return false;
            }
        }
        return true;
    }

    private int[] span(List<Column> group) {
        int first = Integer.MAX_VALUE;
        int last = Integer.MIN_VALUE;
        for (Column column : group) {
            List<Integer> rows = new ArrayList<>();
            column.track.sources.forEach(s -> rows.add(s.entry(column.net.item)));
            column.track.users.forEach(s -> rows.add(s.entry(column.net.item)));
            if (column.track.isSupplied) {
                rows.add(north);
            }
            if (column.track.isDelivered) {
                rows.add(south);
            }
            if (bands.containsKey(column.net)) {
                rows.add(bands.get(column.net));
            }
            for (int row : rows) {
                first = Math.min(first, row - 2);
                last = Math.max(last, row + 2);
            }
        }
        return new int[]{first, last};
    }

    private void findHorizontals(Column column) {
        List<Stop> stops = new ArrayList<>();
        if (column.isCollector || !hasCollector(column)) {
            stops.addAll(column.track.sources);
        }
        if (!column.isCollector) {
            stops.addAll(column.track.users);
        }
        stops.forEach(s -> horizontals.add(new Horizontal(s.entry(column.net.item), column.x)));
    }

    private boolean hasCollector(Column column) {
        return groups.stream().flatMap(List::stream).anyMatch(c -> c.isCollector && c.track == column.track);
    }

    // --- belts -----------------------------------------------------------------------------------

    void build() {
        for (List<Column> group : groups) {
            for (int i = 0; i < group.size(); i++) {
                Column column = group.get(i);
                if (column.isCollector) {
                    buildCollector(column);
                } else {
                    buildDistributor(column, i, i > 0 ? group.get(i - 1) : null);
                }
            }
        }
    }

    private void buildCollector(Column column) {
        Belt belt = column.net.belt;
        List<Integer> entries = entries(column.track.sources, column.net);
        TreeMap<Integer, SplitterPlan> splitters = new TreeMap<>();
        entries.subList(0, entries.size() - 1).forEach(row -> splitters.put(row - 1, new SplitterPlan(Splitter.OWN, null)));
        entries.forEach(row -> join(column, row, row.equals(entries.getLast()), Direction.NORTH));
        int turn = bands.get(column.net);
        vertical(column, entries.getLast() - 1, turn + 1, Direction.NORTH, splitters);
        site.beltTile(belt, new Tile(column.x, turn), Direction.EAST);
        site.beltTile(belt, new Tile(column.x + 1, turn), column.track.isSupplied ? Direction.SOUTH : Direction.EAST);
    }

    private void buildDistributor(Column column, int position, Column west) {
        Track track = column.track;
        ItemNet net = column.net;
        TreeMap<Integer, SplitterPlan> splitters = new TreeMap<>();
        Integer start = track.isSupplied ? north : null;
        boolean isCollected = west != null && west.isCollector && west.track == track;
        if (isCollected) {
            int turn = bands.get(net);
            if (start == null) {
                start = turn;
            } else {
                splitters.put(turn + 1, new SplitterPlan(Splitter.SHARED, null));
            }
        } else {
            for (int row : entries(track.sources, net)) {
                boolean isFirst = start == null;
                join(column, row, isFirst, Direction.SOUTH);
                if (isFirst) {
                    start = row + 1;
                } else {
                    splitters.put(row + 1, new SplitterPlan(Splitter.OWN, null));
                }
            }
        }
        int end = start == null ? north : start;
        if (west != null && !west.isCollector && west.track.overflows) {
            int row = bands.get(net) + 2 * (position - 1) + 1;
            splitters.put(row, new SplitterPlan(Splitter.SHARED, null));
            start = start == null ? row : start;
            end = Math.max(end, row);
        }
        if (track.overflows) {
            int row = bands.get(net) + 2 * position;
            splitters.put(row, new SplitterPlan(Splitter.OWN, "right"));
            end = Math.max(end, row);
        }
        List<Integer> users = entries(track.users, net);
        for (int row : users) {
            boolean isLast = row == users.getLast() && !track.isDelivered;
            for (int x = isLast ? column.x : column.x + 1; x < 0; x++) {
                site.beltTile(net.belt, new Tile(x, row), Direction.EAST);
            }
            if (!isLast) {
                splitters.put(row - 1, new SplitterPlan(Splitter.OWN, track.isDelivered ? "left" : null));
            }
            end = row - 1;
        }
        if (track.isDelivered) {
            end = south;
        }
        if (start != null) {
            vertical(column, start, end, Direction.SOUTH, splitters);
        }
    }

    private static List<Integer> entries(List<Stop> stops, ItemNet net) {
        return stops.stream().map(s -> s.entry(net.item)).sorted().toList();
    }

    /** Brings the product of a row to the vertical belt: as its beginning, or beside it for a splitter to merge. */
    private void join(Column column, int row, boolean isBeginning, Direction direction) {
        int corner = isBeginning ? column.x : column.x + 1;
        for (int x = -1; x > corner; x--) {
            site.beltTile(column.net.belt, new Tile(x, row), Direction.WEST);
        }
        site.beltTile(column.net.belt, new Tile(corner, row), direction);
    }

    private void vertical(Column column, int from, int to, Direction direction, TreeMap<Integer, SplitterPlan> splitters) {
        Belt belt = column.net.belt;
        int step = direction.dy;
        for (int row = from; (to - row) * step >= 0; row += step) {
            SplitterPlan splitter = splitters.get(row);
            if (splitter != null) {
                int west = splitter.kind() == Splitter.OWN ? column.x : column.x - 1;
                site.splitter(belt, new Tile(west, row), direction, splitter.preferred());
            } else if (isCrossed(column, row + step) && (to - row) * step > 0) {
                site.undergroundBelt(belt, new Tile(column.x, row), new Tile(column.x, row + 2 * step));
                row += 2 * step;
            } else {
                site.beltTile(belt, new Tile(column.x, row), direction);
            }
        }
    }

    private boolean isCrossed(Column column, int row) {
        return horizontals.stream().anyMatch(h -> h.row() == row && h.west() < column.x);
    }

    // --- edge ------------------------------------------------------------------------------------

    List<ConstructedFactory.Port> ports() {
        List<ConstructedFactory.Port> ports = new ArrayList<>();
        for (List<Column> group : groups) {
            for (Column column : group) {
                Track track = column.track;
                ItemNet net = column.net;
                if (!column.isCollector && track.isSupplied) {
                    long belts = net.tracks.stream().filter(t -> t.isSupplied).count();
                    ports.add(new ConstructedFactory.Port(net.item, true, net.supply / belts, column.x, north));
                }
                if (!column.isCollector && track.isDelivered) {
                    long belts = net.tracks.stream().filter(t -> t.isDelivered).count();
                    ports.add(new ConstructedFactory.Port(net.item, false, net.delivery / belts, column.x, south));
                }
            }
        }
        return ports;
    }
}
