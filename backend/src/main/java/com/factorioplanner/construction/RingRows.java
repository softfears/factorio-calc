package com.factorioplanner.construction;

import com.factorioplanner.defence.Defence;
import com.factorioplanner.defence.Defence.Kind;

import java.util.List;

/**
 * What stands how deep in a defence ring, in tiles from its outer edge. A part that is not needed is at {@link #NONE}.
 *
 * @param mines       first of two rows of mines
 * @param wall        first of the rows of the wall
 * @param turrets     first row of the turrets, which all reach to the supply row
 * @param supply      inserters, poles and pipes to the turrets
 * @param ammo        the belt with ammunition, or the chests to which robots bring it
 * @param pipe        the pipe with fuel; behind the ammunition there is a row between them, in which its branches go underground
 * @param end         first row inside the ring
 */
record RingRows(int mines, int wall, int turrets, int supply, int ammo, int pipe, int end) {

    static final int NONE = -1;
    static final int WALL_THICKNESS = 2;
    /** Two rows of mines and two free ones, so that their explosions spare the wall. */
    private static final int MINE_FIELD = 4;
    /** Outside the wall the player connects belts and pipes. */
    private static final int CONNECTIONS = 1;

    static RingRows of(List<Defence> defences, boolean hasAmmo) {
        boolean hasWall = defences.stream().anyMatch(d -> d.kind() == Kind.WALL);
        boolean hasMines = defences.stream().anyMatch(d -> d.kind() == Kind.MINE);
        List<Defence> armed = defences.stream().filter(d -> d.kind() == Kind.TURRET).toList();
        boolean hasPipe = armed.stream().anyMatch(d -> d.fluidId() != null);
        boolean hasSupply = armed.stream().anyMatch(d -> d.electric() || d.ammoId() != null || d.fluidId() != null);

        int depth = hasMines ? MINE_FIELD : CONNECTIONS;
        int wall = NONE;
        if (hasWall) {
            wall = depth;
            depth += WALL_THICKNESS + (armed.isEmpty() ? 0 : 1);
        }
        int turrets = armed.isEmpty() ? NONE : depth;
        depth += armed.stream().mapToInt(Defence::depth).max().orElse(0);
        int supply = hasSupply ? depth++ : NONE;
        int ammo = hasAmmo ? depth++ : NONE;
        depth += hasAmmo && hasPipe ? 1 : 0;
        int pipe = hasPipe ? depth++ : NONE;
        return new RingRows(hasMines ? 0 : NONE, wall, turrets, supply, ammo, pipe, depth);
    }

    /** Rows that belts and pipes of the factory always pass underground. */
    boolean isSupply(int depth) {
        return supply != NONE && depth >= supply && depth < end;
    }
}
