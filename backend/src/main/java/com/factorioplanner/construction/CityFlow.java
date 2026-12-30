package com.factorioplanner.construction;

import com.factorioplanner.construction.CityBlock.Haul;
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
    /** Next to nothing is collected longer, and one train is enough for it. */
    private static final double SLOW = 0.2;
    private static final double SECONDS_PER_SLOW_LOAD = 240;
    /** The machines behind a station can work faster than planned, and inserters must not hold them back. */
    private static final double SPARE_ARMS = 1.3;
    /** The rarer a train comes, the longer it may stand. Fewer inserters then mean fewer chests, in which nothing useful lies. */
    private static final double LEAST_SECONDS_AT_PLATFORM = 20;
    private static final double MOST_SECONDS_AT_PLATFORM = 60;
    private static final double SHARE_AT_PLATFORM = 0.2;
    private static final int WAGON_SLOTS = 40;
    private static final int CHEST_SLOTS = 48;
    /** Wagons and belts are not planned to the brim. */
    private static final double SAFE = 0.9;
    private static final int LARGEST_FLUID_LOAD = 40_000;
    static final int TRAINS = 2;
    private static final int FUEL_SLOTS = 10;
    /** A load is ordered when the rest lasts this long, but at the latest when a whole load is missing to two. So small users do not hoard what others need. */
    private static final double SECONDS_FOR_DELIVERY = 240;
    /** The largest user of an item, and one that uses next to nothing. With one load left the latter is no more urgent than the former when it is empty. */
    private static final int LEAST_URGENCY = 100;
    private static final int MOST_URGENCY = 200;

    private final GameDataset dataset;
    private final InserterChooser inserters;
    private final LogisticsCalculator logistics;
    /** Items of a load. */
    private final Map<String, Integer> lots = new HashMap<>();
    /** Items per second at the station that unloads the most of an item. */
    private final Map<String, Double> mostUsed = new HashMap<>();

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

    /** All stations have to be known before the first one is built. The fastest one that loads an item decides about the size of its loads. */
    void plan(Haul haul) {
        if (haul.kind() == Kind.UNLOAD) {
            mostUsed.merge(haul.item(), haul.perSecond(), Math::max);
        } else {
            load(haul.item(), haul.perSecond());
        }
    }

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
        // The nearest of several empty stations would get every train. A small user needs one only now and then, so it is served first.
        double most = mostUsed.getOrDefault(item, 0.0);
        double share = most > 0 ? Math.min(1, perSecond / most) : 1;
        int urgency = (int) Math.round(MOST_URGENCY - (MOST_URGENCY - LEAST_URGENCY) * share);
        int room = lot + Math.clamp((int) Math.ceil(SECONDS_FOR_DELIVERY * perSecond), 1, lot);
        if (belt == null) {
            return new CityStop(kind, item, name, perSecond, lot, 0, 0, null, null, null, order, trains, room, urgency);
        }
        double perWagon = perSecond / CityYard.WAGONS;
        double lotPerWagon = (double) lot / CityYard.WAGONS;
        double atPlatform = Math.clamp(SHARE_AT_PLATFORM * lot / perSecond, LEAST_SECONDS_AT_PLATFORM, MOST_SECONDS_AT_PLATFORM);
        int stacks = Math.ceilDiv((int) Math.ceil(lotPerWagon * (kind == Kind.LOAD ? 1 : CityYard.WAGONS)), stackSize(item));
        InserterChooser.Choice beside = arms(perWagon * SPARE_ARMS, stacks);
        InserterChooser.Choice atTrain = arms(Math.max(perWagon, lotPerWagon / atPlatform), stacks);
        int chests = Math.clamp(Math.max(Math.max(beside.nearCount(), atTrain.nearCount()), Math.ceilDiv(stacks, CHEST_SLOTS)), 1, CityYard.MOST_CHESTS);
        return new CityStop(kind, item, name, perSecond, lot, chests, Math.min(CHEST_SLOTS, Math.ceilDiv(stacks, chests)), atTrain.near(), beside.near(), belt, order, trains, room, urgency);
    }

    /** A chest holds a whole stack at least. So a few stacks go through a few fast inserters where they can. */
    private InserterChooser.Choice arms(double perSecond, int stacks) {
        InserterChooser.Choice few = inserters.choose(perSecond, 0, Math.clamp(stacks, 1, CityYard.MOST_CHESTS), false);
        return few.share() >= 1 - 1e-9 ? few : inserters.choose(perSecond, 0, CityYard.MOST_CHESTS, false);
    }

    /** Where locomotives get their fuel. */
    CityStop fuelStop(double perSecond) {
        Inserter arm = inserters.choose(1, 0, 1, false).near();
        return new CityStop(Kind.FUEL, fuel(), FUEL_STATION, perSecond, 0, 0, FUEL_SLOTS, arm, arm, logistics.defaultBelt(), null, 0, 0, 0);
    }
}
