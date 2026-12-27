package com.factorioplanner.logistics;

import com.factorioplanner.item.IconPosition;

/** @param itemsPerSecond throughput of both lanes without stacking */
public record Belt(String id, String name, double itemsPerSecond, IconPosition icon) {
}
