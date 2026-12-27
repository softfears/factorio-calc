package com.factorioplanner.logistics;

/**
 * Planning throughput of one pipeline, with the reasoning and source shown to the user.
 *
 * @param undergroundDistance tiles from one end of an underground pipe to the farthest other end
 */
public record Pipeline(double perSecond, String description, String source, int undergroundDistance) {
}
