package com.factorioplanner.construction;

import java.util.HashSet;
import java.util.Set;

/**
 * Streets of tracks around the city blocks. Every street has two tracks, one for each direction, and trains keep to the right.
 * Between them there is room for poles and for belts that come up between two dives.
 */
final class RailNet {

    static final String SIGNAL = "rail-signal";
    /** From the middle of a street to the middle of a track. */
    static final int LANE = 3;
    /** From the middle of a crossing to where its turns begin. */
    static final int CROSSING = LANE + RailShape.TURN;

    private final BuildingSite site;
    private final Set<PlacedEntity> laid = new HashSet<>();

    RailNet(BuildingSite site) {
        this.site = site;
    }

    private void lay(CityFrame frame, PlacedEntity rail) {
        PlacedEntity placed = frame == null ? rail : frame.place(rail);
        if (laid.add(placed)) {
            site.add(placed);
        }
    }

    /** A track from west to east. @param y middle of the track */
    void straight(CityFrame frame, int from, int to, int y) {
        for (int x = from + 1; x < to; x += 2) {
            lay(frame, RailShape.straight(x, y, false));
        }
    }

    private void upright(int x, int from, int to) {
        for (int y = from + 1; y < to; y += 2) {
            lay(null, RailShape.straight(x, y, true));
        }
    }

    void rightTurn(CityFrame frame, int x, int y, Direction heading) {
        RailShape.rightTurn(x, y, heading).forEach(r -> lay(frame, r));
    }

    /**
     * A signal beside the end of a piece of track.
     *
     * @param isChain whether a train may only pass when it can also leave what follows
     * @param x       end of the piece in the direction of the trains
     */
    void signal(CityFrame frame, boolean isChain, int x, int y, Direction heading) {
        Tile tile = besideTrack(x, y, heading);
        PlacedEntity signal = PlacedEntity.small(isChain ? "rail-chain-signal" : SIGNAL, tile, heading.opposite(), PlacedEntity.PLAIN);
        site.add(frame == null ? signal : frame.place(signal));
    }

    boolean hasRoomForSignal(int x, int y, Direction heading) {
        Tile tile = besideTrack(x, y, heading);
        return site.isFree(tile) || site.at(tile).filter(e -> e.details() instanceof PlacedEntity.Rail).isPresent()
                && laid.stream().allMatch(rail -> RailShape.leavesRoomForSignal(rail, tile));
    }

    /** From the middle of the track one and a half tiles to the right and half a tile back. */
    private static Tile besideTrack(int x, int y, Direction heading) {
        Direction right = heading.turned(1);
        return new Tile((int) Math.floor(x + 1.5 * right.dx - 0.5 * heading.dx), (int) Math.floor(y + 1.5 * right.dy - 0.5 * heading.dy));
    }

    /**
     * Tracks for all ways through a crossing.
     *
     * @param arms whether there is a street, by {@link Direction}
     */
    void crossing(int x, int y, boolean[] arms) {
        for (Direction heading : Direction.values()) {
            // A train that heads north comes from the south.
            if (!arms[heading.opposite().ordinal()]) {
                continue;
            }
            Direction right = heading.turned(1);
            int laneX = x + LANE * right.dx;
            int laneY = y + LANE * right.dy;
            Tile entry = CityLine.step(new Tile(laneX, laneY), heading, -CROSSING);
            signal(null, true, entry.x() - 2 * heading.dx, entry.y() - 2 * heading.dy, heading);
            if (arms[heading.ordinal()]) {
                track(new Tile(laneX, laneY), heading, -CROSSING, CROSSING);
            }
            if (arms[right.ordinal()]) {
                rightTurn(null, entry.x(), entry.y(), heading);
            }
            Direction left = heading.turned(3);
            if (arms[left.ordinal()]) {
                // A turn to the left is one to the right for somebody who drives it backwards.
                track(new Tile(laneX, laneY), heading, -CROSSING, LANE - RailShape.TURN);
                int endX = x + LANE * heading.dx;
                int endY = y + LANE * heading.dy;
                Tile end = CityLine.step(new Tile(endX, endY), left, RailShape.TURN - LANE);
                track(new Tile(endX, endY), left, RailShape.TURN - LANE, CROSSING);
                rightTurn(null, end.x(), end.y(), left.opposite());
            }
        }
        for (Direction heading : Direction.values()) {
            if (arms[heading.ordinal()]) {
                Direction right = heading.turned(1);
                // Beside the end of a bend there is no room for it yet.
                int out = CROSSING + 2;
                signal(null, false, x + LANE * right.dx + out * heading.dx, y + LANE * right.dy + out * heading.dy, heading);
            }
        }
    }

    /** A straight track through a point on its middle, from so many tiles ahead of it to so many. */
    void track(Tile through, Direction heading, int from, int to) {
        if (heading.dx != 0) {
            straight(null, Math.min(through.x() + heading.dx * from, through.x() + heading.dx * to), Math.max(through.x() + heading.dx * from, through.x() + heading.dx * to), through.y());
        } else {
            upright(through.x(), Math.min(through.y() + heading.dy * from, through.y() + heading.dy * to), Math.max(through.y() + heading.dy * from, through.y() + heading.dy * to));
        }
    }
}
