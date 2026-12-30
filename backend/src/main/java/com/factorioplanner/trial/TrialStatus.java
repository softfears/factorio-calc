package com.factorioplanner.trial;

import com.factorioplanner.world.WorldReview.Finding;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.DoubleStream;

/**
 * How a trial goes, and in the end what came of it.
 *
 * @param minutes      game time that has passed
 * @param totalMinutes when it ends at the latest
 * @param products     what the factory has to make, as measured in the last five minutes of the game
 * @param problem      why it failed
 * @param report       from the stage {@link Stage#STARTING}
 */
record TrialStatus(UUID id, Stage stage, double minutes, int totalMinutes, List<Product> products, String problem, Report report) {

    enum Stage {
        WAITING, DOWNLOADING_GAME, BUILDING, PLAYING,
        /** The report is there. A second game starts with empty belts and measures the factory to the end. */
        STARTING, DONE, FAILED;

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
     * @param planned per second, like {@code measured}
     */
    record Product(String itemId, ProductKind kind, double planned, double measured) {
    }

    /**
     * @param works       whether everything reached its plan
     * @param lacking     item that the factory makes least of for what it needs, when that alone shows that it cannot work
     * @param startMinutes game time from empty belts to the plan; {@code null} when it is not known, or not yet
     * @param isComplete  {@code false} when the time ran out before the end, so the factory may still get faster
     * @param gameVersion version that it was tried in
     * @param notBuilt    buildings that the game did not put up, with their number
     * @param lostPorts   ends of belts and pipes that were not found, so nothing was connected to them
     * @param shortInputs inputs that machines waited for: the factory got too little of them, or they do not get through
     * @param shortItems  items that the factory makes too slowly, with the part of what it needs that it makes; only known after a game that
     *                    starts with items on the belts
     * @param findings    why it stays below the plan, with tiles counted from the corner of the blueprint
     */
    record Report(boolean works, String lacking, Integer startMinutes, boolean isComplete, String gameVersion, Map<String, Integer> notBuilt, int lostPorts, List<String> shortInputs, Map<String, Double> shortItems, List<Finding> findings) {

        Report startingFor(int minutes) {
            return new Report(works, lacking, minutes, isComplete, gameVersion, notBuilt, lostPorts, shortInputs, shortItems, findings);
        }
    }

    /** Part of its plan that the factory reaches with the product that it makes least of; at most 1. */
    double reached() {
        return least(products.stream().mapToDouble(p -> p.measured() / p.planned()));
    }

    /** Tells apart which of two factories is better. Products may still come from the belts while a part of them already runs short. */
    double score() {
        return reached() + (report == null ? 0 : least(report.shortItems().values().stream().mapToDouble(s -> s)));
    }

    /** Everything that is missing, in whole plans. It shrinks from step to step, even while the scarcest product still waits for the last one. */
    double missing() {
        return DoubleStream.concat(products.stream().mapToDouble(p -> p.measured() / p.planned()),
                report == null ? DoubleStream.empty() : report.shortItems().values().stream().mapToDouble(s -> s)).map(s -> 1 - Math.min(1, s)).sum();
    }

    private static double least(DoubleStream shares) {
        return shares.map(s -> Math.min(1, s)).min().orElse(1);
    }

    TrialStatus at(Stage next) {
        return new TrialStatus(id, next, minutes, totalMinutes, products, null, null);
    }

    TrialStatus after(double gameMinutes, List<Product> measured) {
        return new TrialStatus(id, Stage.PLAYING, gameMinutes, totalMinutes, measured, null, null);
    }

    /** The same result, while the second game is played. */
    TrialStatus starting(double gameMinutes) {
        return new TrialStatus(id, Stage.STARTING, gameMinutes, totalMinutes, products, null, report);
    }

    TrialStatus failed(String reason) {
        return new TrialStatus(id, Stage.FAILED, minutes, totalMinutes, products, reason, null);
    }

    TrialStatus done(double gameMinutes, List<Product> measured, Report result) {
        return new TrialStatus(id, Stage.DONE, gameMinutes, totalMinutes, measured, null, result);
    }
}
