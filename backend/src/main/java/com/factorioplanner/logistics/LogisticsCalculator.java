package com.factorioplanner.logistics;

import com.factorioplanner.common.WholeUnits;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.item.Item;
import com.factorioplanner.production.LogisticsSettings;

/** Throughput of the belts, inserters and pipelines chosen in the plan. */
public final class LogisticsCalculator {

    /** Stands for "no limit" of wires, heat pipes and research; finite, because it is sent to the client. */
    public static final double UNLIMITED = 1e12;
    private static final double TICKS_PER_SECOND = 60;

    private final GameDataset dataset;
    private final LogisticsSettings settings;

    public LogisticsCalculator(GameDataset dataset, LogisticsSettings settings) {
        this.dataset = dataset;
        this.settings = settings;
    }

    public Belt defaultBelt() {
        return settings.beltId() != null ? dataset.belt(settings.beltId()) : dataset.content().belts().getFirst();
    }

    public Inserter inserter() {
        if (settings.inserterId() != null) {
            return dataset.inserter(settings.inserterId());
        }
        return dataset.findInserter("inserter").orElseGet(() -> dataset.content().inserters().getFirst());
    }

    /** The fastest inserter that may stand in for the plan's one; {@code null} for any. */
    public String bestInserterId() {
        return settings.bestInserterId();
    }

    /** Items per second on a full belt, item stacking included. */
    public double beltCapacity(Belt belt) {
        return belt.itemsPerSecond() * settings.beltStackSize();
    }

    public double pipelineCapacity() {
        return dataset.content().pipeline().perSecond();
    }

    /** Units per second of one belt, pipeline or wire. {@code null} belt means the plan's belt. */
    public double lineCapacity(Item item, Belt belt) {
        return switch (item.type()) {
            case ITEM -> beltCapacity(belt == null ? defaultBelt() : belt);
            case FLUID -> pipelineCapacity();
            case ENERGY, RESEARCH -> UNLIMITED;
        };
    }

    public ItemTransport transport(Item item, double perSecond) {
        double capacity = lineCapacity(item, null);
        return switch (item.type()) {
            case ITEM -> transport(ItemTransport.Kind.BELT, defaultBelt().id(), capacity, perSecond);
            case FLUID -> transport(ItemTransport.Kind.PIPE, null, capacity, perSecond);
            case ENERGY, RESEARCH -> transport(ItemTransport.Kind.WIRE, null, capacity, perSecond);
        };
    }

    private static ItemTransport transport(ItemTransport.Kind kind, String beltId, double capacity, double perSecond) {
        double required = perSecond / capacity;
        return new ItemTransport(kind, beltId, capacity, required, WholeUnits.toBuild(required));
    }

    /** Items per second moved by the plan's inserter between two containers. */
    public double inserterCapacity() {
        return inserterCapacity(inserter());
    }

    /**
     * Electric power of the plan's inserters that together move this many items per second. The arm is counted as moving
     * at full power for the whole turn, which is slightly more than it really takes.
     */
    public double inserterWatts(double itemsPerSecond, int inserters) {
        return itemsPerSecond / inserterCapacity() * inserter().activeWatts() + inserters * inserter().drainWatts();
    }

    /** Items per second moved between two containers: full hand every full turn. */
    public double inserterCapacity(Inserter inserter) {
        InserterCapacityLevel level = dataset.content().inserterCapacityLevels().get(settings.inserterCapacityLevel());
        int hand = (inserter.bulk() ? level.bulkHand() : level.hand()) + inserter.stackSizeBonus();
        return hand * TICKS_PER_SECOND / inserter.cycleTicks();
    }

    /** Inserters needed on one side of a machine that moves this many items per second. */
    public int insertersFor(double itemsPerSecond) {
        return WholeUnits.toBuild(itemsPerSecond / inserterCapacity());
    }
}
