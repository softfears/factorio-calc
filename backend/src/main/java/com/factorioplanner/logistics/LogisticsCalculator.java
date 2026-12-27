package com.factorioplanner.logistics;

import com.factorioplanner.common.WholeUnits;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.item.Item;
import com.factorioplanner.production.LogisticsSettings;

/** Throughput of the belts, inserters and pipelines chosen in the plan. */
public final class LogisticsCalculator {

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

    /** Items per second on a full belt, item stacking included. */
    public double beltCapacity(Belt belt) {
        return belt.itemsPerSecond() * settings.beltStackSize();
    }

    public double pipelineCapacity() {
        return dataset.content().pipeline().perSecond();
    }

    public ItemTransport transport(Item item, double perSecond) {
        if (item.isFluid()) {
            return transport(ItemTransport.Kind.PIPE, null, pipelineCapacity(), perSecond);
        }
        Belt belt = defaultBelt();
        return transport(ItemTransport.Kind.BELT, belt.id(), beltCapacity(belt), perSecond);
    }

    private static ItemTransport transport(ItemTransport.Kind kind, String beltId, double capacity, double perSecond) {
        double required = perSecond / capacity;
        return new ItemTransport(kind, beltId, capacity, required, WholeUnits.toBuild(required));
    }

    /** Items per second moved between two containers: full hand every full turn. */
    public double inserterCapacity() {
        Inserter inserter = inserter();
        InserterCapacityLevel level = dataset.content().inserterCapacityLevels().get(settings.inserterCapacityLevel());
        int hand = (inserter.bulk() ? level.bulkHand() : level.hand()) + inserter.stackSizeBonus();
        return hand * TICKS_PER_SECOND / inserter.cycleTicks();
    }

    /** Inserters needed on one side of a machine that moves this many items per second. */
    public int insertersFor(double itemsPerSecond) {
        return WholeUnits.toBuild(itemsPerSecond / inserterCapacity());
    }
}
