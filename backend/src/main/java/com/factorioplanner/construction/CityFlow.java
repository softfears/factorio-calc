package com.factorioplanner.construction;

import com.factorioplanner.construction.CityStop.Kind;
import com.factorioplanner.construction.PlacedEntity.TrainOrder;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.logistics.Inserter;
import com.factorioplanner.logistics.LogisticsCalculator;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * How much of an item a station handles, how much a train brings, and what a station needs for it. All stations of an item
 * agree about the size of a load.
 */
final class CityFlow {

    static final String FUEL_STATION = "Tankowanie";
    private static final String FUEL = "coal";
    private static final String OTHER_FUEL = "solid-fuel";

    /** A train comes for a load about this often. Two trains drive for every station that loads. */
    private static final double SECONDS_PER_LOAD = 150;
    /** With this many seconds between two loads the trains still keep up. */
    private static final double FEWEST_SECONDS_PER_LOAD = 107;
    /** Slow streams are collected longer, and one train is enough for them. */
    private static final double SLOW = 0.5;
    private static final double SECONDS_PER_SLOW_LOAD = 300;
    private static final double SECONDS_AT_PLATFORM = 20;
    private static final int WAGON_SLOTS = 40;
    private static final int CHEST_SLOTS = 48;
    /** Wagons and belts are not planned to the brim. */
    private static final double SAFE = 0.9;
    private static final int LARGEST_FLUID_LOAD = 40_000;
    static final int TRAINS = 2;
    private static final int FUEL_SLOTS = 10;

    private final GameDataset dataset;
    private final InserterChooser inserters;
    private final LogisticsCalculator logistics;
    /** Items of a load. */
    private final Map<String, Integer> lots = new HashMap<>();

    CityFlow(GameDataset dataset, InserterChooser inserters, LogisticsCalculator logistics) {
        this.dataset = dataset;
        this.inserters = inserters;
        this.logistics = logistics;
    }

    String fuel() {
        return dataset.findItem(FUEL).isPresent() ? FUEL : OTHER_FUEL;
    }

    private int stackSize(String item) {
        return Objects.requireNonNullElse(dataset.item(item).stackSize(), 1);
    }

    private double largestLoad(String item) {
        return dataset.item(item).isFluid() ? LARGEST_FLUID_LOAD : SAFE * CityYard.WAGONS * WAGON_SLOTS * stackSize(item);
    }

    /** What one station handles per second at most. */
    double capacity(String item, Belt belt) {
        double byTrain = largestLoad(item) / FEWEST_SECONDS_PER_LOAD;
        return belt == null ? byTrain : Math.min(SAFE * belt.itemsPerSecond(), byTrain);
    }

    /** Tells how fast one station loads the item. The fastest one decides about the size of the loads. */
    void load(String item, double perSecond) {
        int lot = (int) Math.ceil(Math.min(largestLoad(item), perSecond * (perSecond <= SLOW ? SECONDS_PER_SLOW_LOAD : SECONDS_PER_LOAD)));
        lots.merge(item, Math.max(1, lot), Math::max);
    }

    private String station(String item, String what) {
        return "[" + (dataset.item(item).isFluid() ? "fluid" : "item") + "=" + item + "] " + what;
    }

    /** @param belt {@code null} for a fluid */
    CityStop stop(Kind kind, String item, double perSecond, Belt belt) {
        String load = station(item, "Załadunek");
        String unload = station(item, "Rozładunek");
        int lot = lots.get(item);
        TrainOrder order = new TrainOrder(item, belt == null, load, unload, lot, FUEL_STATION, fuel());
        int trains = kind == Kind.UNLOAD ? 0 : perSecond <= SLOW ? 1 : TRAINS;
        String name = kind == Kind.LOAD ? load : unload;
        if (belt == null) {
            return new CityStop(kind, item, name, perSecond, lot, 0, 0, null, null, null, order, trains);
        }
        double perWagon = perSecond / CityYard.WAGONS;
        double lotPerWagon = (double) lot / CityYard.WAGONS;
        InserterChooser.Choice beside = inserters.choose(perWagon, 0, CityYard.MOST_CHESTS, false);
        InserterChooser.Choice atTrain = inserters.choose(Math.max(perWagon, lotPerWagon / SECONDS_AT_PLATFORM), 0, CityYard.MOST_CHESTS, false);
        int stacks = Math.ceilDiv((int) Math.ceil(lotPerWagon * (kind == Kind.LOAD ? 1 : CityYard.WAGONS)), stackSize(item));
        int chests = Math.clamp(Math.max(Math.max(beside.nearCount(), atTrain.nearCount()), Math.ceilDiv(stacks, CHEST_SLOTS)), 1, CityYard.MOST_CHESTS);
        return new CityStop(kind, item, name, perSecond, lot, chests, Math.min(CHEST_SLOTS, Math.ceilDiv(stacks, chests)), atTrain.near(), beside.near(), belt, order, trains);
    }

    /** Where locomotives get their fuel. */
    CityStop fuelStop(double perSecond) {
        Inserter arm = inserters.choose(1, 0, 1, false).near();
        return new CityStop(Kind.FUEL, fuel(), FUEL_STATION, perSecond, 0, 0, FUEL_SLOTS, arm, arm, logistics.defaultBelt(), null, 0);
    }
}
