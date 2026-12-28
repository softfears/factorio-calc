package com.factorioplanner.gamedata;

/** List entry of a dataset. Technologies are counted neither as items nor as recipes. */
public record DatasetSummary(
        String id, String name, String gameVersion, String variant, DatasetSource source, int items, int recipes, int machines) {

    static DatasetSummary of(DatasetContent c) {
        return new DatasetSummary(c.id(), c.name(), c.gameVersion(), c.variant(), c.source(),
                (int) c.items().stream().filter(i -> !i.isResearch()).count(),
                (int) c.recipes().stream().filter(r -> r.research() == null).count(), c.machines().size());
    }
}
