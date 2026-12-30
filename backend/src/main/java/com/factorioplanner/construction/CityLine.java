package com.factorioplanner.construction;

import com.factorioplanner.logistics.Belt;

import java.util.List;

/**
 * A belt or a pipe from a station to the machines of its block, or the other way. Its corners always count from the station.
 *
 * @param belt     {@code null} for a pipe
 * @param isInward whether the item moves away from the station
 */
record CityLine(CityFrame frame, Belt belt, boolean isInward, int pipeReach) {

    boolean isPipe() {
        return belt == null;
    }

    /** Through the given corners, both ends included. The first one is the nearest to the station. */
    void lay(List<Tile> corners) {
        List<Tile> bends = corners.stream().distinct().toList();
        for (int i = 0; i + 1 < bends.size(); i++) {
            section(bends.get(i), bends.get(i + 1), i == 0, i + 2 == bends.size());
        }
    }

    private void section(Tile from, Tile to, boolean isFirst, boolean isLast) {
        Direction ahead = from.towards(to);
        if (isPipe()) {
            pipe(from);
            pipeBetween(from, isLast ? to.next(ahead) : to, ahead);
            return;
        }
        // The tile of a corner faces where the item goes on.
        Tile first = isInward ? from : from.next(ahead);
        if (isFirst && !isInward) {
            // It hands over to the belt of the station, which goes on from there.
            belt(from, Direction.SOUTH);
        }
        Tile end = isInward && !isLast ? to : to.next(ahead);
        for (Tile tile = first; !tile.equals(end); tile = tile.next(ahead)) {
            belt(tile, ahead);
        }
    }

    /** One tile of a belt. @param ahead away from the station */
    void belt(Tile tile, Direction ahead) {
        frame.add(PlacedEntity.small(belt.id(), tile, isInward ? ahead : ahead.opposite(), PlacedEntity.PLAIN));
    }

    void pipe(Tile tile) {
        frame.add(PlacedEntity.small(BuildingSite.PIPE, tile, Direction.NORTH, PlacedEntity.PLAIN));
    }

    /** Below the ground as far as possible, so that it does not join pipes beside it. Both ends stay free. */
    void pipeBetween(Tile from, Tile to, Direction ahead) {
        Tile first = from.next(ahead);
        while (!first.equals(to)) {
            int left = Math.abs(to.x() - first.x()) + Math.abs(to.y() - first.y());
            if (left == 1) {
                pipe(first);
                return;
            }
            int steps = Math.min(left - 1, pipeReach);
            Tile last = step(first, ahead, steps);
            dive(first, last);
            first = last.next(ahead);
        }
    }

    /** Below whatever stands between the two tiles. */
    void dive(Tile from, Tile to) {
        Direction ahead = from.towards(to);
        if (isPipe()) {
            frame.add(PlacedEntity.small(BuildingSite.UNDERGROUND_PIPE, from, ahead.opposite(), PlacedEntity.PLAIN));
            frame.add(PlacedEntity.small(BuildingSite.UNDERGROUND_PIPE, to, ahead, PlacedEntity.PLAIN));
            return;
        }
        Direction moving = isInward ? ahead : ahead.opposite();
        frame.add(PlacedEntity.small(belt.undergroundId(), from, moving, new PlacedEntity.UndergroundEnd(isInward)));
        frame.add(PlacedEntity.small(belt.undergroundId(), to, moving, new PlacedEntity.UndergroundEnd(!isInward)));
    }

    static Tile step(Tile from, Direction direction, int steps) {
        return new Tile(from.x() + direction.dx * steps, from.y() + direction.dy * steps);
    }
}
