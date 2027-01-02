package com.factorioplanner.simulation;

import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.simulation.TrainStations.Kind;
import com.factorioplanner.simulation.TrainStations.Station;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Chests, and the trains that carry items between those at stations. */
final class Storage {

    private static final int PROVIDER_SLOTS = 48;
    private static final int IRON_SLOTS = 32;
    /** Fallback for an unknown stack size. */
    private static final int STACK = 100;

    /** All chests at the stations that load an item. Trains wait at them, and the way does not take any time. */
    static final class Pool {
        private final Chest chest;
        /** Stations to which trains bring a whole load at once, first to the most urgent one. */
        private final Map<Station, Chest> outlets = new LinkedHashMap<>();

        private Pool(Station station) {
            this.chest = new Chest(station, 0);
        }

        Chest chest() {
            return chest;
        }

        Collection<Chest> outlets() {
            return outlets.values();
        }

        private void sendTrains() {
            while (!outlets.isEmpty() && chest.items() >= outlets.keySet().iterator().next().lot()) {
                Chest target = outlets.values().stream().filter(o -> o.items() + o.station().lot() <= o.station().room())
                        .max(Comparator.comparingDouble(Pool::urgency)).orElse(null);
                if (target == null) {
                    return;
                }
                chest.depart(target.station().lot());
                target.arrive(target.station().lot());
            }
        }

        private static double urgency(Chest outlet) {
            return Math.floor(outlet.station().urgency() * (outlet.station().room() - outlet.items()));
        }
    }

    private final GameDataset dataset;
    private final Map<Building, Chest> chests = new HashMap<>();
    private final Map<String, Pool> pools = new LinkedHashMap<>();

    Storage(GameDataset dataset, BlueprintGrid grid, TrainStations trains) {
        this.dataset = dataset;
        for (Building building : grid.buildings()) {
            Station station = building.name().equals("steel-chest") ? trains.at(building.left(), building.top()) : null;
            if (station != null) {
                addAtStation(building, station);
            } else if (isOffering(building)) {
                chests.put(building, local(building, PROVIDER_SLOTS));
            } else if (building.name().equals("iron-chest")) {
                chests.put(building, local(building, IRON_SLOTS));
            }
        }
    }

    private Chest local(Building building, int slots) {
        int open = Math.clamp(building.json().path("bar").asInt(slots), 0, slots);
        return Chest.local(open, item -> dataset.findItem(item).map(i -> i.stackSize()).filter(size -> size > 0).orElse(STACK));
    }

    private void addAtStation(Building building, Station station) {
        String item = station.item();
        Pool pool = pools.computeIfAbsent(item == null ? station.name() : item, i -> new Pool(station));
        if (station.kind() == Kind.UNLOAD) {
            chests.put(building, pool.outlets.computeIfAbsent(station, s -> new Chest(s, 0)));
            return;
        }
        int stackSize = item == null ? STACK : Objects.requireNonNullElse(dataset.item(item).stackSize(), STACK);
        pool.chest.enlarge(bar(building) * stackSize);
        chests.put(building, pool.chest);
    }

    /** Stacks for which the chest is open. */
    private static int bar(Building chest) {
        return chest.json().path("bar").asInt();
    }

    /** Whether robots take from it. */
    private static boolean isOffering(Building building) {
        return building.name().contains("passive-provider");
    }

    /** {@code null} for anything that is not a chest beside a train. */
    Chest atStation(Building building) {
        Chest chest = at(building);
        return chest != null && chest.isAtStation() ? chest : null;
    }

    /** {@code null} for anything that is not a chest for products. */
    Chest at(Building building) {
        return building == null ? null : chests.get(building);
    }

    Collection<Pool> pools() {
        return pools.values();
    }

    /** As if the player took everything out of the chests again and again. */
    void makeEndless() {
        chests.values().stream().filter(c -> !c.isAtStation()).forEach(Chest::makeEndless);
    }

    void step() {
        pools.values().forEach(Pool::sendTrains);
    }
}
