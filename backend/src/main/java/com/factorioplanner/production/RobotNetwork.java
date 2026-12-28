package com.factorioplanner.production;

/** Flying robots that look after an exported factory. */
public enum RobotNetwork {
    NONE,
    /** Robots repair, rebuild and build on the whole area of the factory. */
    REPAIR,
    /** They also carry items between chests, everywhere in the factory. That takes about twice as many roboports. */
    TRANSPORT
}
