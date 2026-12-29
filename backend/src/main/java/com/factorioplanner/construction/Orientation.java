package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.production.BusDirection;
import com.factorioplanner.production.LogisticsSettings;
import com.factorioplanner.production.ProductionPlan;

/**
 * How a factory, which is always laid out with its inputs in the north, is turned at the end. Its inputs face the smelting
 * centre when that stands at one end of it: a factory with its furnaces to the right runs from right to left.
 *
 * @param turns  quarter turns, see {@link Direction#LEFT_TURN}
 * @param centre side of the smelting centre before the turns, never the south; {@code null} without a centre
 */
record Orientation(int turns, Edge centre) {

    static Orientation of(ProductionPlan plan, FactoryStyle style) {
        int turns = style == FactoryStyle.MAIN_BUS && plan.logistics().busDirection() == BusDirection.HORIZONTAL ? 1 : 0;
        return switch (plan.smelting()) {
            case INCLUDED, SEPARATE -> new Orientation(turns, null);
            case CENTRE_LEFT -> new Orientation(turns, Edge.WEST);
            case CENTRE_RIGHT -> new Orientation(turns, Edge.EAST);
            case CENTRE_WEST -> facing(turns, Edge.WEST);
            case CENTRE_EAST -> facing(turns, Edge.EAST);
            case CENTRE_NORTH -> facing(turns, Edge.NORTH);
            case CENTRE_SOUTH -> facing(turns, Edge.SOUTH);
        };
    }

    /** @param onMap side of the centre after the turns */
    private static Orientation facing(int turns, Edge onMap) {
        Edge before = Edge.values()[(onMap.ordinal() + turns) % 4];
        return before == Edge.SOUTH ? new Orientation(turns + 2, Edge.NORTH) : new Orientation(turns, before);
    }

    /** The sides of a main bus count on the map, where half a turn exchanges them. */
    ProductionPlan beforeTurns(ProductionPlan plan) {
        LogisticsSettings logistics = plan.logistics();
        return turns < 2 ? plan : plan.withLogistics(logistics.withBusSide(logistics.busSide().opposite()));
    }
}
