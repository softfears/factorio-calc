package com.factorioplanner.logistics;

import com.factorioplanner.item.IconPosition;

/**
 * @param itemsPerSecond      throughput of both lanes without stacking
 * @param undergroundId       underground belt of the same speed
 * @param undergroundDistance tiles from the entrance to the farthest exit
 * @param splitterId          splitter of the same speed
 */
public record Belt(String id, String name, double itemsPerSecond, String undergroundId, int undergroundDistance, String splitterId, IconPosition icon) {
}
