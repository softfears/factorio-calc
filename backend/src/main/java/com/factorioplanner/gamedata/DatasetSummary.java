package com.factorioplanner.gamedata;

/** List entry of a dataset. */
public record DatasetSummary(
        String id, String name, String gameVersion, String variant, DatasetSource source, int items, int recipes, int machines) {

    static DatasetSummary of(DatasetContent c) {
        return new DatasetSummary(c.id(), c.name(), c.gameVersion(), c.variant(), c.source(),
                c.items().size(), c.recipes().size(), c.machines().size());
    }
}
