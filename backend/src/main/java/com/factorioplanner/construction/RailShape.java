package com.factorioplanner.construction;

import com.factorioplanner.construction.PlacedEntity.Rail;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Pieces of track of Factorio 2.0 and the tiles that they take. A quarter turn is four curved pieces, two of each kind, and
 * leads 13 tiles ahead and 13 to the side.
 */
final class RailShape {

    static final String STRAIGHT = "straight-rail";
    private static final String GENTLE = "curved-rail-a";
    private static final String STEEP = "curved-rail-b";
    /** Tiles that a quarter turn leads ahead, and as many to the side. */
    static final int TURN = 13;

    /** Half of the width of the track with a little room for the trains. */
    private static final double HALF_WIDTH = 0.8;
    /** From the middle of a track to the middle of a signal: half of each. */
    private static final double SIGNAL_ROOM = 1;

    /**
     * A piece of the turn from north to east.
     *
     * @param x    middle, counted from the end of the track where the turn begins
     * @param from where the track enters the piece, counted from its middle
     * @param to   where it leaves
     */
    private record Piece(String name, int sixteenth, int x, int y, int fromX, int fromY, int toX, int toY) {
    }

    private static final List<Piece> RIGHT_TURN = List.of(
            new Piece(GENTLE, 2, 0, -2, 0, 2, 1, -3),
            new Piece(STEEP, 2, 2, -7, -1, 2, 2, -2),
            new Piece(STEEP, 12, 6, -11, -2, 2, 2, -1),
            new Piece(GENTLE, 12, 11, -13, -3, 1, 2, 0));

    private RailShape() {
    }

    static boolean isStraight(String name) {
        return name.equals(STRAIGHT);
    }

    /** @param x middle of the piece */
    static PlacedEntity straight(int x, int y, boolean isUpright) {
        return new PlacedEntity(STRAIGHT, x - 1, y - 1, 2, 2, Direction.NORTH, new Rail(isUpright ? 0 : 4));
    }

    /** A quarter turn to the right. @param x end of the track that leads to it */
    static List<PlacedEntity> rightTurn(int x, int y, Direction heading) {
        int turns = heading.ordinal();
        return RIGHT_TURN.stream().map(p -> {
            int[] middle = turned(p.x(), p.y(), turns);
            boolean isUpright = (p.sixteenth() == 2) == (turns % 2 == 0);
            int width = p.name().equals(STEEP) || isUpright ? 2 : 4;
            int height = p.name().equals(STEEP) || !isUpright ? 2 : 4;
            return new PlacedEntity(p.name(), x + middle[0] - width / 2, y + middle[1] - height / 2, width, height, Direction.NORTH,
                    new Rail((p.sixteenth() + 4 * turns) % 16));
        }).toList();
    }

    private static int[] turned(int x, int y, int quarterTurns) {
        int[] point = {x, y};
        for (int i = 0; i < quarterTurns; i++) {
            point = new int[]{-point[1], point[0]};
        }
        return point;
    }

    /** Both ends of a curved piece, counted from its middle. */
    private static int[][] ends(PlacedEntity rail) {
        int sixteenth = ((Rail) rail.details()).sixteenth();
        Piece piece = RIGHT_TURN.stream().filter(p -> p.name().equals(rail.name()) && p.sixteenth() % 4 == sixteenth % 4).findFirst().orElseThrow();
        int turns = Math.floorMod(sixteenth - piece.sixteenth(), 16) / 4;
        return new int[][]{turned(piece.fromX(), piece.fromY(), turns), turned(piece.toX(), piece.toY(), turns)};
    }

    /** Whether a signal in the middle of the tile does not touch a curved piece, although both need the same tile. */
    static boolean leavesRoomForSignal(PlacedEntity rail, Tile tile) {
        double x = tile.x() + 0.5 - rail.centreX();
        double y = tile.y() + 0.5 - rail.centreY();
        if (Math.abs(x) > 6 || Math.abs(y) > 6) {
            return true;
        }
        if (isStraight(rail.name())) {
            return !rail.tiles().contains(tile);
        }
        int[][] ends = ends(rail);
        double alongX = ends[1][0] - ends[0][0];
        double alongY = ends[1][1] - ends[0][1];
        double share = ((x - ends[0][0]) * alongX + (y - ends[0][1]) * alongY) / (alongX * alongX + alongY * alongY);
        double nearest = Math.clamp(share, 0, 1);
        return Math.hypot(x - ends[0][0] - nearest * alongX, y - ends[0][1] - nearest * alongY) >= SIGNAL_ROOM;
    }

    static Set<Tile> tiles(PlacedEntity rail) {
        if (isStraight(rail.name())) {
            return new LinkedHashSet<>(rail.tiles());
        }
        int[][] ends = ends(rail);
        int[] from = ends[0];
        int[] to = ends[1];
        Set<Tile> tiles = new LinkedHashSet<>();
        double length = Math.hypot(to[0] - from[0], to[1] - from[1]);
        double acrossX = (from[1] - to[1]) / length;
        double acrossY = (to[0] - from[0]) / length;
        int steps = 24;
        for (int i = 0; i <= steps; i++) {
            // The ends themselves belong to the next pieces.
            double along = 0.01 + 0.98 * i / steps;
            double x = rail.centreX() + from[0] + (to[0] - from[0]) * along;
            double y = rail.centreY() + from[1] + (to[1] - from[1]) * along;
            for (double side = -HALF_WIDTH; side <= HALF_WIDTH; side += HALF_WIDTH / 2) {
                tiles.add(new Tile((int) Math.floor(x + side * acrossX), (int) Math.floor(y + side * acrossY)));
            }
        }
        return tiles;
    }
}
