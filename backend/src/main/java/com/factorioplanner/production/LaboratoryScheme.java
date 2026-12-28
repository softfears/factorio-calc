package com.factorioplanner.production;

/** How the laboratories of an exported factory are arranged, after what players build. */
public enum LaboratoryScheme {

    /** Every laboratory takes all packs straight from the belts. */
    DIRECT(1, 0),
    /** Two laboratories side by side between the belts pass packs to each other. */
    PAIRS(2, 0),
    /** The same with four of them. */
    CHAINS(4, 0),
    /** Pairs with a row of beacons after every second row of laboratories. */
    SHARED_BEACONS(2, 2),
    /** Pairs with a row of beacons above and below each of them. */
    BEACON_ROWS(2, 1),
    /** A laboratory with a belt on each side in a ring of beacons, which neighbours share. */
    BEACON_RING(1, 1);

    private final int chain;
    private final int rowsBetweenBeacons;

    LaboratoryScheme(int chain, int rowsBetweenBeacons) {
        this.chain = chain;
        this.rowsBetweenBeacons = rowsBetweenBeacons;
    }

    /** Laboratories side by side between two bundles of belts. */
    public int chain() {
        return chain;
    }

    /** Rows of laboratories between two rows of beacons; 0 without beacons. */
    public int rowsBetweenBeacons() {
        return rowsBetweenBeacons;
    }

    public boolean hasBeacons() {
        return rowsBetweenBeacons > 0;
    }
}
