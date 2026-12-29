package com.factorioplanner.world;

import com.factorioplanner.world.WorldCensus.Place;

import java.util.List;

/**
 * How well a factory works and what to change first.
 *
 * @param missingMods   mods of the save that were not there while it was read, so their buildings are missing too
 * @param score         0 to 100; {@code null} when there is nothing to judge
 */
public record WorldReview(
        String datasetId, String gameVersion, List<String> missingMods, double playedHours, double watchedMinutes, Integer score,
        List<SurfaceReview> surfaces, String currentResearch, double researchProgress, int trains) {

    /** @param planetId planet of the dataset; {@code null} for a surface it does not know */
    public record SurfaceReview(
            int index, String name, String planetId, boolean platform, Integer score, List<Mark> marks, List<Finding> findings,
            List<Group> groups, List<ItemFlow> items, Power power, List<OreField> ores, double researchPerMinute, int machines, int ghosts) {
    }

    /** The parts of the score. */
    public enum Subject {
        /** Machine time not lost for lack of ingredients. */
        SUPPLY(35),
        /** Machine time not lost for lack of electricity. */
        POWER(25),
        /** Working time of laboratories, or of as many of them as the factory can supply. */
        SCIENCE(20),
        /** How long the ore will last, up to ten hours. */
        ORE(10),
        /** Machines that are set up and connected. */
        ORDER(10);

        final int weight;

        Subject(int weight) {
            this.weight = weight;
        }
    }

    /** @param value 0 to 100 */
    public record Mark(Subject subject, int value, int weight) {
    }

    /**
     * Machines doing the same work.
     *
     * @param working  share of the time; the shares add up to 1
     * @param blocked  output full: nobody takes the product
     * @param starved  waiting for ingredients
     * @param noPower  without electricity or fuel, or slowed down by low power
     * @param idle     switched off, without a recipe or without ore
     * @param missing  what they wait for, most often missing first
     * @param emptySlots places for modules that are not used
     */
    public record Group(String recipeId, List<Count> machines, int count, double working, double blocked, double starved, double noPower,
                        double idle, List<Share> missing, int emptySlots) {
    }

    public record Count(String id, int count) {
    }

    public record Share(String itemId, double share) {
    }

    /**
     * Units per minute.
     *
     * @param capacity   what all machines making it could do together
     * @param demand     what all machines using it could take
     * @param hourMade   average of the last hour before the save
     * @param shortage   what machines would take in addition, if they got it
     */
    public record ItemFlow(String itemId, double made, double used, double capacity, double demand, double hourMade, double hourUsed, double shortage) {
    }

    /**
     * All electric networks of a surface together.
     *
     * @param capacityWatts what the power plants can give all the time
     * @param satisfaction  share of the needed electricity that machines got
     */
    public record Power(double usedWatts, double capacityWatts, double satisfaction, int networks, List<Count> sources, double accumulatorJoules,
                        double chargeJoules) {
    }

    /** @param hoursLeft {@code null} for oil and for a field nobody mines at the moment */
    public record OreField(String recipeId, int drills, double left, double minedPerMinute, Double hoursLeft, Double yieldPercent, Place place) {
    }

    public enum Severity {
        CRITICAL, WARNING, INFO
    }

    public enum FindingKind {
        /** Machines need items that nothing on this surface makes. */
        NOT_PRODUCED,
        /** Machines making the item work all the time and it is still not enough. */
        TOO_FEW_MACHINES,
        /** The item is made and lies in full machines, while others wait for it. */
        NOT_DELIVERED,
        /** Production stopped because another product of the same recipe has no outlet. */
        BY_PRODUCT_BLOCKED,
        /** Production in a circle that lacks the items to start. */
        LOOP_EMPTY,
        LOW_POWER,
        /** Low power although the power plant is big enough: it lacks steam, fuel or sunlight. */
        GENERATORS_STARVED,
        POWER_NEAR_LIMIT,
        NO_POWER,
        NO_FUEL,
        NO_RECIPE,
        NO_RESEARCH,
        /** Laboratories wait only because they could use more of every pack than the factory was built to make. */
        LABS_TOO_FAST,
        ORE_DEPLETED,
        ORE_RUNNING_OUT,
        TRAINS_LOST,
        BUILDING_FAULT,
        EMPTY_MODULE_SLOTS,
        /** Beacons take electricity and have nothing to share. */
        EMPTY_BEACONS,
        GHOSTS
    }

    /**
     * One problem with its cause and a way to solve it. Fields that do not apply are {@code null} or empty.
     *
     * @param items       items it is about, the most important first
     * @param recipeId    recipe that needs more machines
     * @param buildingId  building it is about
     * @param status      state of the building in the words of the game
     * @param count       buildings it concerns
     * @param lost        how many machines stand still because of it, counted in whole machine time
     * @param perMinute   units of the first item that are missing every minute; for too fast laboratories, what they get
     * @param stopsScience whether laboratories wait because of it
     * @param affected    recipes that wait, those closest to the cause first
     * @param steps       what to build, in this order
     * @param spare       items the new machines can take from what the factory makes today
     * @param upgrade     another way: faster machines instead of more of them
     */
    public record Finding(
            FindingKind kind, Severity severity, List<String> items, String recipeId, String buildingId, String status, Integer count, Double lost,
            Double perMinute, boolean stopsScience, List<String> affected, List<Step> steps, List<String> spare, Upgrade upgrade, Double hoursLeft,
            Double watts, Double capacityWatts, List<Place> places) {
    }

    /** Machines to add. {@code recipeId} is {@code null} for a power plant. */
    public record Step(String recipeId, String machineId, int count, double perMinute) {
    }

    /** @param count how many of the present machines to replace */
    public record Upgrade(String machineId, int count) {
    }
}
