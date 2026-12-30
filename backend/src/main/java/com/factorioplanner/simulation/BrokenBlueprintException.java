package com.factorioplanner.simulation;

/** The blueprint breaks a rule of the game, such as an underground belt without an exit. */
public final class BrokenBlueprintException extends RuntimeException {

    BrokenBlueprintException(String message) {
        super(message);
    }

    static void require(boolean condition, String message) {
        if (!condition) {
            throw new BrokenBlueprintException(message);
        }
    }
}
