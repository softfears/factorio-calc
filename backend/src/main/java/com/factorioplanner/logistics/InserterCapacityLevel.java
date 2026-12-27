package com.factorioplanner.logistics;

/** Hand sizes after the given level of the "inserter capacity bonus" research. */
public record InserterCapacityLevel(int level, int hand, int bulkHand) {
}
