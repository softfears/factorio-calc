package com.factorioplanner.production;

/** Where the production areas stand, seen on the map with the main bus running from top to bottom. Beside one that runs to the right, left is below and right is above. */
public enum BusSide {
    LEFT,
    RIGHT,
    /** On both sides, which makes the bus about half as long. */
    BOTH;

    public BusSide opposite() {
        return switch (this) {
            case LEFT -> RIGHT;
            case RIGHT -> LEFT;
            case BOTH -> BOTH;
        };
    }
}
