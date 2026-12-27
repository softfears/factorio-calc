package com.factorioplanner.factory;

/** One item flowing between two elements of a generated layout. */
record ItemStream(String source, String target, String itemId, double perSecond) {

    ItemStream from(String newSource) {
        return new ItemStream(newSource, target, itemId, perSecond);
    }

    ItemStream to(String newTarget, double share) {
        return new ItemStream(source, newTarget, itemId, perSecond * share);
    }
}
