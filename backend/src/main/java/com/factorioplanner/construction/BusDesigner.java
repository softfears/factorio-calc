package com.factorioplanner.construction;

import com.factorioplanner.production.BusCompactness;
import com.factorioplanner.production.BusSide;

import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.IntStream;

/** Designs the areas of a factory with a main bus, arranges them along it in several ways and keeps the smallest factory. */
final class BusDesigner {

    private static final int FAILURES_ACCEPTED = 40;
    private static final int MARGIN = 30;
    /** Arrangements for each depth. */
    private static final int ATTEMPTS = 8;
    /** Tiles that a row of machines may take even in a small area. */
    private static final int AREA_ROW = 12;
    /** Longer rows for packs, so that each kind usually gets two of them and the areas look alike. */
    private static final int PACK_ROW = 30;

    private final RowDesigner designer;
    private final Pole pole;
    private final int pipeReach;
    private final BusSide side;
    private final BusCompactness compactness;
    private final BusModulePlanner planner;
    private final List<ItemNet> nets;
    private final List<PackLine> packLines;
    private final List<String> packs;

    /**
     * @param packLines pairs of packs that share a belt to the laboratories
     * @param packs     science packs, in the order in which they stand at the end of the bus
     */
    BusDesigner(RowDesigner designer, Collection<RowTask> tasks, List<ItemNet> nets, List<PackLine> packLines, List<String> packs, Pole pole, int pipeReach,
                BusSide side, BusCompactness compactness) {
        this.compactness = compactness;
        this.designer = designer;
        this.nets = nets;
        this.packLines = packLines;
        this.packs = packs;
        this.pole = pole;
        this.pipeReach = pipeReach;
        this.side = side;
        this.planner = new BusModulePlanner(tasks, nets, packs);
    }

    /** @return {@code null} when some area cannot be connected */
    CompactBuilder.Result build() {
        List<BusModule> modules = connectedModules();
        if (modules == null) {
            return null;
        }
        List<ItemNet> shared = planner.nets.stream().filter(planner::isShared).toList();
        return Arrays.stream(depths()).boxed()
                .flatMap(depth -> {
                    BusSchedule schedule = new BusSchedule(modules, shared, packs, side, depth);
                    return IntStream.range(0, ATTEMPTS).mapToObj(schedule::bands);
                }).toList().parallelStream()
                .map(bands -> new BusBuilder(shared, nets, packLines, compactness == BusCompactness.LOOSE, pole, pipeReach).build(bands))
                .filter(Objects::nonNull).min(Comparator.comparingLong(BusDesigner::room)).orElse(null);
    }

    /** Columns beside the bus that areas may take one behind another. Every level also tries what the one before it does. */
    private int[] depths() {
        return switch (compactness) {
            case LOOSE, NORMAL -> new int[]{0};
            case TIGHT -> new int[]{0, 50, 60, 70};
            case TIGHTEST -> new int[]{0, 50, 60, 70, 80, 90, 100};
        };
    }

    /** Area with a strip around it, so of two factories that are equally large the less elongated one wins. */
    private static long room(CompactBuilder.Result result) {
        List<PlacedEntity> entities = result.site().entities();
        int left = entities.stream().mapToInt(PlacedEntity::left).min().orElse(0);
        int right = entities.stream().mapToInt(e -> e.left() + e.width()).max().orElse(0);
        int bottom = entities.stream().mapToInt(e -> e.top() + e.height()).max().orElse(0);
        return (long) (right - left + MARGIN) * (bottom + MARGIN);
    }

    private List<BusModule> connectedModules() {
        Map<String, CompactBuilder.Result> known = new HashMap<>();
        for (int failures = 0; failures < FAILURES_ACCEPTED; failures++) {
            List<BusModule> modules = planner.modules();
            modules.stream().filter(m -> !known.containsKey(m.key())).toList().parallelStream().forEach(m -> m.result =
                    new CompactBuilder(designer, m.tasks, m.nets, pole, pipeReach, m.rank(packs) >= 0 ? PACK_ROW : AREA_ROW).build());
            modules.forEach(m -> {
                if (m.result != null) {
                    known.put(m.key(), m.result);
                }
                m.result = known.get(m.key());
            });
            List<BusModule> failed = modules.stream().filter(m -> m.result == null).toList();
            if (failed.isEmpty()) {
                return modules;
            }
            for (BusModule module : failed) {
                if (!planner.simplify(module)) {
                    return null;
                }
            }
        }
        return null;
    }
}
