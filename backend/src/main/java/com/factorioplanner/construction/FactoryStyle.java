package com.factorioplanner.construction;

import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.NodeType;

/** How the machines stand on the grid. */
public enum FactoryStyle {
    /** All machines packed together, joined by the shortest belts. */
    COMPACT,
    /** Parallel belts in groups run through the whole factory; production areas beside them take what they need. */
    MAIN_BUS,
    /** Square blocks with streets of tracks between them. Every block makes one product, and trains carry it to the others. */
    CITY_BLOCKS;

    /** A factory drawn with a main bus is built with one. */
    public static FactoryStyle of(FactoryLayout layout) {
        return layout.nodes().stream().anyMatch(n -> n.type() == NodeType.BUS) ? MAIN_BUS : COMPACT;
    }
}
