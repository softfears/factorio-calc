package com.factorioplanner.world;

import java.util.List;

/**
 * How much electricity a factory from the game needs, and what it has now.
 *
 * @param datasetId   data of the game in which the world was saved
 * @param isEstimated whether the world was read by a version of the mod that did not count all buildings
 */
public record PowerNeed(String datasetId, boolean isEstimated, List<PlaceNeed> places) {

    /**
     * One planet or platform. Power is in watts.
     *
     * @param index         number of the surface
     * @param planetId      planet of the dataset; {@code null} when it does not know this place
     * @param usedWatts     average while the factory was watched
     * @param busiestWatts  the busiest moment of the last hour before the save; {@code null} when it is not known
     * @param fullWatts     when everything works at the same time
     * @param capacityWatts what the present power plants could give on average, day and night
     * @param satisfaction  share of the needed electricity that the machines got; 1 when there was enough
     * @param consumers     buildings by their part in {@code fullWatts}, the largest first
     * @param hasFreePower  whether a source from the editor feeds it, which is not in {@code capacityWatts}
     * @param locked        power sources that the player has not unlocked yet
     */
    public record PlaceNeed(int index, String name, String planetId, boolean platform, double usedWatts, Double busiestWatts, double fullWatts,
                            double capacityWatts, double satisfaction, List<Consumer> consumers, List<Source> sources, boolean hasFreePower, List<String> locked) {

        /** What to build beside the present power plants, so that everything can work at the same time. */
        public double getMissingWatts() {
            return Math.max(0, fullWatts - capacityWatts);
        }
    }

    /**
     * @param count  zero when it is not known
     * @param bursts whether it uses power in bursts, so that {@code watts} is the highest use seen and not what it could take
     */
    public record Consumer(String id, int count, double watts, boolean bursts) {
    }

    public record Source(String id, int count, double watts) {
    }
}
