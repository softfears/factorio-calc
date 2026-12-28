package com.factorioplanner.production;

/** How the machines for science packs stand in their block at the end of the main bus. */
public enum PackBlockStyle {
    /** Wherever they fit, so that the block is as small as possible. */
    PUZZLE,
    /** One kind below another, all rows across the bus. */
    STACK,
    /** In several columns, about as wide as high. */
    GRID,
    /** One kind beside another, wide and low. */
    LINE,
    /** No block: compact factories beside the bus make the packs, each with its own parts. The bus carries what they share. */
    FACTORIES
}
