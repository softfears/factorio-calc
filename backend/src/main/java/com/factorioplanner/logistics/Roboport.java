package com.factorioplanner.logistics;

/**
 * The building in which flying robots live and charge. Those whose transport areas touch work as one network.
 *
 * @param size                 side in tiles
 * @param logisticDistance     from the centre to the edge of the square in which robots carry items between chests
 * @param constructionDistance from the centre to the edge of the square in which robots repair and build
 * @param idleWatts            power without robots to charge
 * @param maximumWatts         most power that it takes while charging
 * @param robotCapacity        robots that it can hold
 * @param storeId              chest from which robots take what they build and to which they bring what they remove
 */
public record Roboport(String id, int size, int logisticDistance, int constructionDistance, double idleWatts, double maximumWatts,
                       int robotCapacity, String storeId) {
}
