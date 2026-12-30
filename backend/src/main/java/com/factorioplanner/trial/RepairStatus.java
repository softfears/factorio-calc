package com.factorioplanner.trial;

import com.factorioplanner.production.Compactness;
import com.factorioplanner.production.Reinforcement;

import java.util.List;
import java.util.UUID;

/**
 * How a repair goes, and in the end what came of it.
 *
 * @param trial    the game that is being played
 * @param attempts blueprints tried so far; the first one is the factory as the player had it
 * @param problem  why it failed
 * @param outcome  from the stage {@link Stage#DONE}
 */
record RepairStatus(UUID id, Stage stage, int mostAttempts, TrialStatus trial, List<Attempt> attempts, String problem, Outcome outcome) {

    enum Stage {
        WAITING, DOWNLOADING_GAME,
        /** Lays the changed factory out. */
        ARRANGING, PLAYING, DONE, FAILED;

        boolean isOver() {
            return this == DONE || this == FAILED;
        }
    }

    /**
     * How the factory was changed, always compared with its plan.
     *
     * @param compactness   {@code null} in a city
     * @param cityBlockSize {@code null} outside a city, or for the one that takes the least land
     */
    record Changes(Reinforcement reinforcement, Compactness compactness, Integer cityBlockSize) {
    }

    enum Result {
        WORKS, BELOW_PLAN,
        /** Something in it can never work, so it was not played. */
        BROKEN_CONNECTIONS,
        /** Such a factory cannot be laid out. */
        IMPOSSIBLE
    }

    /** @param reached part of its plan that the factory reaches with the product it makes least of */
    record Attempt(Changes changes, Result result, double reached) {
    }

    /**
     * @param changes  of the best blueprint; those of the first one when none was better
     * @param isBetter whether it is better than the first one
     * @param trialId  under which the game of this blueprint can be read; {@code null} when it was not played
     */
    record Outcome(Changes changes, boolean works, boolean isBetter, double before, double after, UUID trialId) {
    }

    RepairStatus at(Stage next, TrialStatus played, List<Attempt> tried) {
        return new RepairStatus(id, next, mostAttempts, played, List.copyOf(tried), null, null);
    }

    RepairStatus failed(String reason) {
        return new RepairStatus(id, Stage.FAILED, mostAttempts, null, attempts, reason, null);
    }

    RepairStatus done(List<Attempt> tried, Outcome best) {
        return new RepairStatus(id, Stage.DONE, mostAttempts, null, List.copyOf(tried), null, best);
    }
}
