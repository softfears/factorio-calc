package com.factorioplanner.construction;

import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Inserter;

import java.util.List;
import java.util.Optional;

/**
 * Inserters that bring fuel. Burner inserters come first: they take their own fuel from the belt, so a plant that ran out
 * of electricity starts again by itself.
 *
 * @param count inserters for one machine
 */
record PlantInserter(Inserter kind, int count) {

    private static final List<String> KINDS = List.of("burner-inserter", "inserter", "fast-inserter");
    private static final double TICKS_PER_SECOND = 60;
    /** Compared with moving from chest to chest, see {@link InserterChooser}. */
    private static final double BELT_EFFICIENCY = 0.7;

    /** @param room places beside the machine */
    static Optional<PlantInserter> find(GameDataset dataset, double itemsPerSecond, int room, boolean fromBelt) {
        return KINDS.stream().flatMap(id -> dataset.findInserter(id).stream()).map(kind -> {
            double each = TICKS_PER_SECOND / kind.cycleTicks() * (fromBelt ? BELT_EFFICIENCY : 1);
            return new PlantInserter(kind, (int) Math.max(1, Math.ceil(itemsPerSecond / each - 1e-9)));
        }).filter(i -> i.count() <= room).findFirst();
    }

    double watts() {
        return count * (kind.activeWatts() + kind.drainWatts());
    }

    boolean isElectric() {
        return kind.activeWatts() > 0;
    }
}
