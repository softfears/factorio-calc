package com.factorioplanner.factory;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Positive;

/**
 * A value of an element that balancing must keep. For machines without {@code itemId} and {@code ratePerSecond} it is
 * their number; for a delivery it is the whole amount delivered.
 *
 * @param itemId        ingredient or product of the machines whose stream is kept
 * @param ratePerSecond size of that stream
 */
public record NodeLock(String itemId, @Positive @DecimalMax("1000000000") Double ratePerSecond) {

    boolean keepsStream() {
        return itemId != null && ratePerSecond != null;
    }
}
