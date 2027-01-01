package com.factorioplanner.simulation;

/** A valid game mechanism not modelled by the current approximate simulator. */
public final class UnverifiedBlueprintException extends RuntimeException {
    UnverifiedBlueprintException(String message) {
        super(message);
    }
}
