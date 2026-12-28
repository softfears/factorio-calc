package com.factorioplanner.construction;

import com.factorioplanner.gamedata.GameDataset;

import java.util.List;

/** Chests that robots serve. Their names changed in Factorio 2.0. */
final class LogisticChests {

    private static final List<String> ORDERING = List.of("requester-chest", "logistic-chest-requester");
    private static final List<String> OFFERING = List.of("passive-provider-chest", "logistic-chest-passive-provider");

    private LogisticChests() {
    }

    /** Robots bring to it what it asks for. */
    static String ordering(GameDataset dataset) {
        return known(dataset, ORDERING);
    }

    /** Robots take from it what is needed elsewhere, but never put anything in. */
    static String offering(GameDataset dataset) {
        return known(dataset, OFFERING);
    }

    private static String known(GameDataset dataset, List<String> names) {
        return names.stream().filter(id -> dataset.findItem(id).isPresent()).findFirst().orElseThrow();
    }
}
