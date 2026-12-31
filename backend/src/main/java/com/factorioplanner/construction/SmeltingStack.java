package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.SmeltingCentre.Bundle;
import com.factorioplanner.logistics.Belt;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToLongBiFunction;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Lines of furnaces lying one above another, with ore from the west and plates leaving to the east. So that the stack does not
 * get too high, sections for different belts can also stand one behind another. The ore of the front ones then passes
 * between the lines of those behind, and the plates from behind pass above the front ones. The belts leave in the same order
 * as the strands, the first one at the bottom.
 */
final class SmeltingStack {

    /** The belts leave to the east of this column. */
    static final int COLUMN = 0;
    /** More sections behind one another would need too many belts between their lines. */
    private static final int MOST_BEHIND = 6;
    /** Columns around the common belt of a section behind another one, when the ore changes its row only once. */
    private static final int CORRIDOR = 3;
    /** A passing strand may be a fluid pipe. Its exposed ends must not touch the next pipe. */
    private static final int PASS_GAP = 1;

    /**
     * @param strands from the lowest; {@code null} for something that only passes by
     * @param tiers   how many strands each tier has, from the lowest one; their sections stand behind one another
     */
    record Arrangement(List<Bundle> strands, List<Integer> tiers) {

        List<Bundle> bundles() {
            return strands.stream().filter(b -> b != null).toList();
        }

        private Stream<List<Bundle>> split() {
            int[] ends = new int[tiers.size()];
            Arrays.setAll(ends, i -> tiers.get(i) + (i > 0 ? ends[i - 1] : 0));
            return IntStream.range(0, ends.length).mapToObj(i -> strands.subList(ends[i] - tiers.get(i), ends[i]));
        }

        /** About so many columns. */
        int width() {
            return split().mapToInt(SmeltingStack::width).max().orElse(0);
        }

        /** About so many rows. */
        int height() {
            return split().mapToInt(SmeltingStack::height).sum();
        }

        boolean isPlain() {
            return tiers.stream().allMatch(t -> t == 1);
        }
    }

    /** A belt with ore or fuel on its way from the west. */
    private record Feed(String item, double perSecond, Belt belt, int row) {

        Feed at(int newRow) {
            return new Feed(item, perSecond, belt, newRow);
        }
    }

    private record Open(Feed feed, int column) {
    }

    private final BuildingSite site = new BuildingSite();
    private final List<Bundle> strands;
    /** Row in which each strand leaves. */
    private final int[] rows;
    private final List<Port> entries = new ArrayList<>();
    private final List<BuildWarnings.Station> stations = new ArrayList<>();
    private int left = COLUMN;
    private int bottom;

    SmeltingStack(Arrangement arrangement) {
        strands = arrangement.strands();
        rows = new int[strands.size()];
        List<Open> open = new ArrayList<>();
        int next = 0;
        for (int size : arrangement.tiers()) {
            if (strands.get(next) == null) {
                rows[next] = bottom - 1;
                bottom = rows[next] - PASS_GAP;
            } else {
                open.addAll(tier(next, size));
            }
            next += size;
        }
        left -= SmeltingCentre.ENTRY;
        for (Open end : open) {
            Feed feed = end.feed();
            SmeltingLine.straight(site, feed.belt(), new Tile(left, feed.row()), new Tile(end.column() - 1, feed.row()), Direction.EAST);
            entries.add(new Port(feed.item(), true, feed.perSecond(), left, feed.row(), Edge.WEST));
        }
    }

    BuildingSite site() {
        return site;
    }

    int[] rows() {
        return rows;
    }

    List<Port> entries() {
        return entries;
    }

    List<BuildWarnings.Station> stations() {
        return stations;
    }

    /** Column where everything comes in. */
    int left() {
        return left;
    }

    int top() {
        return bottom + (strands.getLast() == null ? PASS_GAP : SmeltingCentre.LINE_GAP);
    }

    // --- choice ----------------------------------------------------------------------------------

    /**
     * @param choices of strands to stack
     * @param ground  taken by a stack of the given width and height together with its factory
     */
    static Arrangement smallest(List<List<Bundle>> choices, ToLongBiFunction<Integer, Integer> ground) {
        Arrangement best = null;
        long least = Long.MAX_VALUE;
        for (List<Bundle> strands : choices) {
            for (int limit : limits(strands)) {
                List<Integer> tiers = tiers(strands, limit);
                Arrangement arrangement = new Arrangement(strands, tiers);
                long taken = ground.applyAsLong(arrangement.width(), arrangement.height());
                if (taken < least) {
                    least = taken;
                    best = arrangement;
                }
            }
        }
        return best;
    }

    /** Without anything behind something else. */
    static Arrangement smallestPlain(List<List<Bundle>> choices, ToLongBiFunction<Integer, Integer> ground) {
        return choices.stream().map(strands -> new Arrangement(strands, Collections.nCopies(strands.size(), 1)))
                .min(Comparator.comparingLong(a -> ground.applyAsLong(a.width(), a.height()))).orElseThrow();
    }

    /** All widths that a tier could have. */
    private static List<Integer> limits(List<Bundle> strands) {
        List<Integer> limits = new ArrayList<>();
        for (int from = 0; from < strands.size(); from++) {
            for (int to = from + 1; to <= strands.size() && canStand(strands.subList(from, to)); to++) {
                limits.add(width(strands.subList(from, to)));
            }
        }
        int widest = strands.stream().filter(b -> b != null).mapToInt(b -> width(List.of(b))).max().orElse(0);
        return limits.stream().filter(l -> l >= widest).distinct().sorted().toList();
    }

    private static boolean canStand(List<Bundle> tier) {
        return tier.size() == 1 || tier.size() <= MOST_BEHIND && !tier.contains(null);
    }

    /** The lowest stack within the given width. */
    private static List<Integer> tiers(List<Bundle> strands, int limit) {
        int[] lowest = new int[strands.size() + 1];
        int[] last = new int[strands.size() + 1];
        for (int to = 1; to <= strands.size(); to++) {
            lowest[to] = Integer.MAX_VALUE;
            for (int from = to - 1; from >= 0 && canStand(strands.subList(from, to)); from--) {
                List<Bundle> tier = strands.subList(from, to);
                if (width(tier) <= limit && lowest[from] + height(tier) < lowest[to]) {
                    lowest[to] = lowest[from] + height(tier);
                    last[to] = to - from;
                }
            }
        }
        List<Integer> tiers = new ArrayList<>();
        for (int to = strands.size(); to > 0; to -= last[to]) {
            tiers.add(last[to]);
        }
        Collections.reverse(tiers);
        return tiers;
    }

    private static int width(List<Bundle> tier) {
        return tier.getFirst() == null ? 0 : tier.stream().mapToInt(b -> b.width() + b.columns() + 1).sum() + (tier.size() - 1) * CORRIDOR + SmeltingCentre.ENTRY - 1;
    }

    private static int height(List<Bundle> tier) {
        if (tier.getFirst() == null) {
            return 1 + PASS_GAP;
        }
        int highest = 0;
        int passing = 0;
        for (Bundle bundle : tier) {
            // A belt that passes between two lines takes the free row there.
            int free = bundle.lines().size() * SmeltingCentre.LINE_GAP;
            highest = Math.max(highest, bundle.lines().stream().mapToInt(l -> l.height).sum() + Math.max(free, passing));
            passing += bundle.lines().size() * bundle.want().feeds();
        }
        return highest + tier.size() - 1;
    }

    // --- layout ----------------------------------------------------------------------------------

    /** @return the belts that have to be led on to the west */
    private List<Open> tier(int first, int size) {
        List<Feed> feeds = new ArrayList<>();
        int high = bottom;
        int column = COLUMN;
        int edge = COLUMN;
        for (int i = first; i < first + size; i++) {
            Bundle bundle = strands.get(i);
            List<SmeltingLine> lines = bundle.lines();

            // From the bottom: where the lines lie, and between them the belts for the sections in front.
            int[] tops = new int[lines.size()];
            List<Feed> passing = new ArrayList<>();
            int cursor = bottom;
            boolean isAboveLine = false;
            for (int l = 0; l < tops.length; l++) {
                int height = lines.get(l).height;
                while (passing.size() < feeds.size() && feeds.get(passing.size()).row() >= cursor - height / 2) {
                    passing.add(feeds.get(passing.size()).at(--cursor));
                    isAboveLine = false;
                }
                cursor -= height + (isAboveLine ? SmeltingCentre.LINE_GAP : 0);
                tops[l] = cursor;
                isAboveLine = true;
            }
            while (passing.size() < feeds.size()) {
                Feed feed = feeds.get(passing.size());
                cursor = Math.min(cursor - 1, feed.row());
                passing.add(feed.at(cursor));
            }

            int[] turns = turns(feeds, passing);
            if (i > first) {
                column = edge - 2 - Arrays.stream(turns).map(t -> t + 1).max().orElse(0);
            }
            int right = column - bundle.columns();
            for (int f = 0; f < feeds.size(); f++) {
                Belt belt = feeds.get(f).belt();
                int from = passing.get(f).row();
                int to = feeds.get(f).row();
                // Below the common belt of this section.
                site.undergroundBelt(belt, new Tile(right, from), new Tile(column + 1, from));
                Tile start = new Tile(column + 2, from);
                if (from == to) {
                    SmeltingLine.straight(site, belt, start, new Tile(edge - 1, to), Direction.EAST);
                } else {
                    Tile turn = new Tile(edge - 1 - turns[f], from);
                    Tile corner = new Tile(turn.x(), to);
                    Direction side = turn.towards(corner);
                    SmeltingLine.straight(site, belt, start, turn.next(Direction.WEST), Direction.EAST);
                    SmeltingLine.straight(site, belt, turn, corner.next(side.opposite()), side);
                    SmeltingLine.straight(site, belt, corner, new Tile(edge - 1, to), Direction.EAST);
                }
            }

            edge = right - bundle.width() - 1;
            left = Math.min(left, edge + 1);
            feeds = new ArrayList<>(passing);
            for (Feed feed : passing) {
                SmeltingLine.straight(site, feed.belt(), new Tile(edge, feed.row()), new Tile(right - 1, feed.row()), Direction.EAST);
            }
            for (int l = 0; l < tops.length; l++) {
                SmeltingLine line = lines.get(l);
                line.moveTo(right - line.width, tops[l]);
                for (SmeltingLine.Entry entry : line.build(site, edge)) {
                    feeds.add(new Feed(entry.port().itemId(), entry.port().perSecond(), entry.belt(), entry.port().y()));
                }
                line.stations().forEach(stations::add);
            }
            feeds.sort(Comparator.comparingInt(Feed::row).reversed());

            int above = Math.min(high, passing.stream().mapToInt(Feed::row).min().orElse(high));
            rows[i] = collect(bundle, column, i == first ? Integer.MAX_VALUE : above - 1);
            high = Math.min(Math.min(above, rows[i]), tops[tops.length - 1]);
        }
        bottom = high - SmeltingCentre.LINE_GAP;
        int end = edge;
        return feeds.stream().map(f -> new Open(f, end)).toList();
    }

    /**
     * Where belts change their row, counted from the east. Of neighbours that go down, the lower one turns further east, and
     * the other way round, so they never cross.
     *
     * @param to   rows in the east, from the lowest
     * @param from rows in the west
     * @return -1 for those that go straight on
     */
    private static int[] turns(List<Feed> to, List<Feed> from) {
        int[] turns = new int[to.size()];
        Arrays.fill(turns, -1);
        for (int i = 0; i < turns.length; i++) {
            if (to.get(i).row() < from.get(i).row()) {
                boolean isBeside = i > 0 && turns[i - 1] >= 0 && to.get(i - 1).row() <= from.get(i).row();
                turns[i] = isBeside ? turns[i - 1] + 1 : 0;
            }
        }
        // The first loop handled belts that rise towards the east, this one those that come down.
        for (int i = turns.length - 1; i >= 0; i--) {
            if (to.get(i).row() > from.get(i).row()) {
                boolean isBeside = i + 1 < turns.length && to.get(i + 1).row() > from.get(i + 1).row() && to.get(i + 1).row() >= from.get(i).row();
                turns[i] = isBeside ? turns[i + 1] + 1 : 0;
            }
        }
        return turns;
    }

    /** Joins the lines and leads their belt out. @param most lowest row allowed @return the row in which it leaves */
    private int collect(Bundle bundle, int column, int most) {
        Belt belt = bundle.want().belt();
        Tile last = bundle.lines().getLast().exit();
        boolean isAlone = bundle.lines().size() == 1;
        if (isAlone && last.y() <= most) {
            SmeltingLine.straight(site, belt, last.next(Direction.EAST), new Tile(COLUMN + 1, last.y()), Direction.EAST);
            return last.y();
        }
        int row = Math.min(most, isAlone ? last.y() - 1 : last.y() - 2);
        SmeltingCentre.rise(site, bundle, column, row + 1);
        site.belt(belt, new Tile(column, row), new Tile(COLUMN + 1, row));
        return row;
    }
}
