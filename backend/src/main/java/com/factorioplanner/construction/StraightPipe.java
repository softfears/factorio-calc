package com.factorioplanner.construction;

import java.util.List;
import java.util.function.Predicate;

/** Fills a straight line of tiles with pipes, mostly underground, so that they touch no others and people can walk across. */
final class StraightPipe {

    private static final int UNDERGROUND_COST = 2;
    /** Ordinary pipes connect sideways, so they are used only where nothing else fits. */
    private static final int PIPE_COST = 10;
    private static final int IMPOSSIBLE = 1_000_000;

    private StraightPipe() {
    }

    /**
     * @param isOpen tiles that may be taken; the others are passed underground
     * @param reach  tiles from one end of an underground pipe to the farthest other end
     * @return whether it worked; if not, nothing was built
     */
    static boolean build(BuildingSite site, List<Tile> line, Predicate<Tile> isOpen, int reach) {
        int size = line.size();
        int[] cost = new int[size + 1];
        /* Last tile of the piece that starts here. */
        int[] ends = new int[size];
        for (int i = size - 1; i >= 0; i--) {
            cost[i] = IMPOSSIBLE;
            if (!isOpen.test(line.get(i))) {
                continue;
            }
            cost[i] = PIPE_COST + cost[i + 1];
            ends[i] = i;
            for (int end = i + 1; end < size && end - i <= reach; end++) {
                if (isOpen.test(line.get(end)) && UNDERGROUND_COST + cost[end + 1] < cost[i]) {
                    cost[i] = UNDERGROUND_COST + cost[end + 1];
                    ends[i] = end;
                }
            }
        }
        if (cost[0] >= IMPOSSIBLE) {
            return false;
        }
        for (int i = 0; i < size; i = ends[i] + 1) {
            if (ends[i] == i) {
                site.pipe(line.get(i));
            } else {
                site.undergroundPipe(line.get(i), line.get(ends[i]));
            }
        }
        return true;
    }
}
