package com.factorioplanner.simulation;

import java.util.HashMap;
import java.util.Map;
import java.util.function.ToIntFunction;

/** From which robots, trains or the player take. Chests of one station are a single one here. */
final class Chest {

    private int items;
    private int room;
    private Inventory inventory;
    private boolean returnsToBelt;
    private String contents;
    /** The only item in a chest at a station; {@code null} for an ordinary chest. */
    private final TrainStations.Station station;

    Chest(TrainStations.Station station, int room) {
        this.station = station;
        this.room = room;
    }

    /** Local chests share slots between item types. Train pools already count capacity in items. */
    static Chest local(int slots, ToIntFunction<String> stackSize) {
        Chest chest = new Chest(null, Integer.MAX_VALUE);
        chest.inventory = new Inventory(slots, stackSize);
        return chest;
    }

    private static final class Inventory {
        private final Map<String, Integer> counts = new HashMap<>();
        private final ToIntFunction<String> stackSize;
        private int freeSlots;

        Inventory(int slots, ToIntFunction<String> stackSize) {
            freeSlots = slots;
            this.stackSize = stackSize;
        }

        boolean add(String item) {
            int count = counts.getOrDefault(item, 0);
            if (count % stackSize.applyAsInt(item) == 0) {
                if (freeSlots == 0) return false;
                freeSlots--;
            }
            counts.put(item, count + 1);
            return true;
        }

        void remove(String item) {
            int left = counts.get(item) - 1;
            if (left % stackSize.applyAsInt(item) == 0) freeSlots++;
            counts.put(item, left);
        }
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
        inventory = null;
        room = Integer.MAX_VALUE;
    }

    /** @return whether there was room for one more item */
    boolean add(String item) {
        if (items >= room) {
            return false;
        }
        if (returnsToBelt && items > 0 && !item.equals(contents)) {
            throw new UnverifiedBlueprintException("Bufor z różnymi przedmiotami wymaga sprawdzenia w grze.");
        }
        if (inventory != null && !inventory.add(item)) return false;
        if (returnsToBelt) contents = item;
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
        if (inventory != null) inventory.remove(contents);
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
