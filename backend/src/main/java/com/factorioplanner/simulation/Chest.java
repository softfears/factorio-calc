package com.factorioplanner.simulation;

/** From which robots, trains or the player take. Chests of one station are a single one here. */
final class Chest {

    private int items;
    private int room;
    private boolean returnsToBelt;
    private String contents;
    /** The only item in a chest at a station; {@code null} for an ordinary chest. */
    private final TrainStations.Station station;

    Chest(TrainStations.Station station, int room) {
        this.station = station;
        this.room = room;
    }

    void enableReturn() {
        returnsToBelt = true;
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
    boolean add(String item) {
        if (items >= room) {
            return false;
        }
        if (returnsToBelt) {
            if (items > 0 && !item.equals(contents)) {
                throw new UnverifiedBlueprintException("Bufor z różnymi przedmiotami wymaga sprawdzenia w grze.");
            }
            contents = item;
        }
        items++;
        return true;
    }

    String item() {
        return station != null ? station.item() : contents;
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
