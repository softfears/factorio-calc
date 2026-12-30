package com.factorioplanner.blueprint;

import com.factorioplanner.defence.Defence;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.machine.Machine;

import java.util.List;
import java.util.Map;

/**
 * Size of an entity in tiles, facing north. Machines and beacons come from the dataset. The table covers common
 * buildings outside it and matters only for the preview; anything else counts as one tile.
 */
final class EntityFootprints {

    private static final List<Integer> ONE_TILE = List.of(1, 1);
    private static final Map<String, List<Integer>> OTHERS = Map.ofEntries(
            Map.entry("splitter", List.of(2, 1)), Map.entry("fast-splitter", List.of(2, 1)),
            Map.entry("express-splitter", List.of(2, 1)), Map.entry("turbo-splitter", List.of(2, 1)),
            Map.entry("storage-tank", List.of(3, 3)), Map.entry("pump", List.of(1, 2)),
            Map.entry("big-electric-pole", List.of(2, 2)), Map.entry("substation", List.of(2, 2)),
            Map.entry("roboport", List.of(4, 4)), Map.entry("lab", List.of(3, 3)), Map.entry("radar", List.of(3, 3)),
            Map.entry("steam-engine", List.of(3, 5)), Map.entry("steam-turbine", List.of(3, 5)),
            Map.entry("solar-panel", List.of(3, 3)), Map.entry("accumulator", List.of(2, 2)),
            Map.entry("train-stop", List.of(2, 2)), Map.entry("arithmetic-combinator", List.of(1, 2)),
            Map.entry("decider-combinator", List.of(1, 2)), Map.entry("selector-combinator", List.of(1, 2)),
            Map.entry("straight-rail", List.of(2, 2)), Map.entry("half-diagonal-rail", List.of(2, 2)),
            Map.entry("curved-rail-a", List.of(2, 2)), Map.entry("curved-rail-b", List.of(2, 2)),
            Map.entry("locomotive", List.of(2, 6)), Map.entry("cargo-wagon", List.of(2, 6)), Map.entry("fluid-wagon", List.of(2, 6)),
            Map.entry("artillery-wagon", List.of(2, 6)));

    private EntityFootprints() {
    }

    static List<Integer> of(Blueprint.Entity entity, GameDataset dataset) {
        List<Integer> size = dataset.findMachine(entity.name()).map(Machine::size)
                .or(() -> dataset.findDefence(entity.name()).map(Defence::size))
                .or(() -> dataset.findBeacon(entity.name()).map(b -> b.size()))
                .orElseGet(() -> OTHERS.getOrDefault(entity.name(), ONE_TILE));
        return entity.quarterTurns() % 2 == 0 ? size : List.of(size.get(1), size.get(0));
    }
}
