package com.factorioplanner.simulation;

/** From which robots, trains or the player take. Chests of one station are a single one here. */
final class Chest {

    private int items;
    private int room;
    /** The only item in a chest at a station; {@code null} for an ordinary chest. */
    private final TrainStations.Station station;

    Chest(TrainStations.Station station, int room) {
        this.station = station;
        this.room = room;
    }

    TrainStations.Station station() {
        return station;
    }

    boolean isAtStation() {
        return station != null;
    }

    int items() {
        return items;
    }

    void enlarge(int more) {
        room += more;
    }

    void makeEndless() {
        room = Integer.MAX_VALUE;
    }

    /** @return whether there was room for one more item */
    boolean add() {
        if (items >= room) {
            return false;
        }
        items++;
        return true;
    }

    /** @return whether there was an item */
    boolean take() {
        if (items == 0) {
            return false;
        }
        items--;
        return true;
    }

    /** A train brings a whole load at once. */
    void arrive(int lot) {
        items += lot;
    }

    void depart(int lot) {
        items -= lot;
    }
}
