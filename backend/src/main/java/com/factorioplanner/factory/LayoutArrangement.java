package com.factorioplanner.factory;

/** How a generated factory passes items between its stages. */
public enum LayoutArrangement {
    /** Every producer is connected straight to its consumers. */
    CHAIN,
    /** Common items run along one bus and production blocks branch off it. */
    MAIN_BUS
}
