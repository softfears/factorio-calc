package com.factorioplanner.trial;

import com.factorioplanner.world.WorldReview.Finding;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * How a trial goes, and in the end what came of it.
 *
 * @param minutes      game time that has passed
 * @param totalMinutes when it ends at the latest
 * @param products     what the factory has to make, as measured in the last five minutes of the game
 * @param problem      why it failed
 * @param report       only at the end
 */
record TrialStatus(UUID id, Stage stage, double minutes, int totalMinutes, List<Product> products, String problem, Report report) {

    enum Stage {
        WAITING, DOWNLOADING_GAME, BUILDING, PLAYING, DONE, FAILED;

        boolean isOver() {
            return this == DONE || this == FAILED;
        }
    }

    enum ProductKind {
        /** Leaves the factory. */
        MADE,
        /** Used up by its laboratories. */
        RESEARCHED
    }

    /**
     * @param planned   per second, like {@code measured}
     * @param reachedAt minute of the game since which it has kept to the plan; {@code null} when it does not
     */
    record Product(String itemId, ProductKind kind, double planned, double measured, Integer reachedAt) {
    }

    /**
     * @param works       whether everything reached its plan
     * @param isComplete  {@code false} when the time ran out before the end, so the factory may still get faster
     * @param gameVersion version that it was tried in
     * @param notBuilt    buildings that the game did not put up, with their number
     * @param lostPorts   ends of belts and pipes that were not found, so nothing was connected to them
     * @param shortInputs inputs that machines waited for: the factory got too little of them, or they do not get through
     * @param findings    why it stays below the plan, with tiles counted from the corner of the blueprint
     */
    record Report(boolean works, boolean isComplete, String gameVersion, Map<String, Integer> notBuilt, int lostPorts, List<String> shortInputs, List<Finding> findings) {
    }

    TrialStatus at(Stage next) {
        return new TrialStatus(id, next, minutes, totalMinutes, products, null, null);
    }

    TrialStatus after(double gameMinutes, List<Product> measured) {
        return new TrialStatus(id, Stage.PLAYING, gameMinutes, totalMinutes, measured, null, null);
    }

    TrialStatus failed(String reason) {
        return new TrialStatus(id, Stage.FAILED, minutes, totalMinutes, products, reason, null);
    }

    TrialStatus done(double gameMinutes, List<Product> measured, Report result) {
        return new TrialStatus(id, Stage.DONE, gameMinutes, totalMinutes, measured, null, result);
    }
}
