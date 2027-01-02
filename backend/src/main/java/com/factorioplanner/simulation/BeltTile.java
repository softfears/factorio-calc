package com.factorioplanner.simulation;

/** One tile of a belt, one end of an underground belt, or one half of a splitter. It has two sides with room for four items each. */
final class BeltTile {

    static final int LEFT = 0;
    static final int RIGHT = 1;
    private static final int SLOTS = 4;

    final Tile at;
    final int direction;
    final double tilesPerTick;
    final String[][] slots = new String[2][SLOTS];
    /** {@code null} at the end of a belt. */
    BeltTile next;
    /** Only entrances have a direct link for layout checks. Movement follows every buried tile. */
    BeltTile undergroundExit;

    /** Whether items enter the next tile from its side, all of them on {@link #sideLane}. */
    boolean isSideLoading;
    int sideLane;
    boolean isExit;
    boolean isEntrance;
    Splitter splitter;
    /** Comes from outside without a limit. */
    String endlessItem;
    /** The endless item comes on the left side only. */
    boolean isHalfSupplied;
    /** Whether everything that arrives here leaves the blueprint. */
    boolean isDrain;
    /** Items that left the blueprint here since the warm-up. */
    private int arrived;
    private int entered;
    private double progress;

    BeltTile(Tile at, int direction, double tilesPerTick) {
        this.at = at;
        this.direction = direction;
        this.tilesPerTick = tilesPerTick;
    }

    BeltTile nextOnMap() {
        return undergroundExit == null ? next : undergroundExit;
    }

    int arrived() {
        return arrived;
    }

    int entered() {
        return entered;
    }

    void step(Surroundings outside) {
        progress += tilesPerTick * GameSimulation.TICKS_PER_STEP * SLOTS;
        if (progress >= 1 - 1e-9) {
            progress -= 1;
            advance(outside);
        }
    }

    private void advance(Surroundings outside) {
        for (int side = 0; side < 2; side++) {
            String[] items = slots[side];
            String first = items[SLOTS - 1];
            if (first != null) {
                if (isDrain) {
                    if (!outside.wants(first)) {
                        continue;
                    }
                    outside.take(first);
                    arrived += outside.isCounting() ? 1 : 0;
                    items[SLOTS - 1] = null;
                } else if (splitter != null ? splitter.release(this, side) : pass(side, first)) {
                    items[SLOTS - 1] = null;
                }
            }
            for (int i = SLOTS - 1; i > 0; i--) {
                if (items[i] == null) {
                    items[i] = items[i - 1];
                    items[i - 1] = null;
                }
            }
            if (endlessItem != null && items[0] == null) {
                items[0] = endlessItem;
                entered += outside.isCounting() ? 1 : 0;
            }
        }
    }

    /** @return whether the next tile has room for the item */
    boolean pass(int side, String item) {
        if (next == null) {
            return false;
        }
        int target = isSideLoading ? sideLane : side;
        int slot = isSideLoading ? 1 : 0;
        if (next.slots[target][slot] != null) {
            return false;
        }
        next.slots[target][slot] = item;
        return true;
    }

    /** The item that leaves the tile next, or {@code null}. */
    String first(int side) {
        return slots[side][SLOTS - 1];
    }

    void removeFirst(int side) {
        slots[side][SLOTS - 1] = null;
    }

    /** @return whether an inserter found room on that side */
    boolean drop(int side, String item) {
        for (int i = 1; i < SLOTS; i++) {
            if (slots[side][i] == null) {
                slots[side][i] = item;
                return true;
            }
        }
        return false;
    }
}
