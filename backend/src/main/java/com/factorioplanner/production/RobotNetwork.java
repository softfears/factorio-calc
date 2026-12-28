package com.factorioplanner.production;

/** Flying robots that look after an exported factory. Each choice does what the ones before it do. */
public enum RobotNetwork {
    NONE,
    /** Robots repair, rebuild and build on the whole area of the factory. */
    REPAIR,
    /** They also carry items between chests, everywhere in the factory. That takes about twice as many roboports. */
    TRANSPORT,
    /** They also take what the factory makes from chests beside it, and a workshop turns that into spare parts and ammunition. */
    WORKSHOP;

    public boolean carriesItems() {
        return compareTo(TRANSPORT) >= 0;
    }
}
