package com.factorioplanner.trial;

/** How much the factory gets at its inputs. */
enum Supply {
    /** Belts are full, so it takes as much as it wants. */
    FULL(Double.POSITIVE_INFINITY, false),
    /** As much as the signs at the inputs say. */
    PLANNED(1, false),
    /** 30% less than the signs say. */
    REDUCED(0.7, false),
    /** One lane of every belt is full and the other is empty, as when drills stand on one side of it. */
    ONE_LANE(Double.POSITIVE_INFINITY, true);

    private final double share;
    private final boolean hasOneLane;

    Supply(double share, boolean hasOneLane) {
        this.share = share;
        this.hasOneLane = hasOneLane;
    }

    double share() {
        return share;
    }

    boolean isLimited() {
        return !Double.isInfinite(share);
    }

    boolean hasOneLane() {
        return hasOneLane;
    }
}
