package com.factorioplanner.simulation;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;

import static com.factorioplanner.simulation.BrokenBlueprintException.require;

/** Both halves share what arrives at them. */
final class Splitter {

    private static final int NONE = -1;

    final BeltTile[] halves = new BeltTile[2];
    /** Half that gets items first. */
    private final int preferred;
    /** Half whose items go first. */
    private final int preferredInput;
    /** The only item that leaves through the preferred half, which takes nothing else; {@code null} without a filter. */
    private final String filter;
    private final boolean acceptsNormal;
    /** Whose turn it is, by side of the belt. */
    private final int[] turn = new int[2];
    private final int[] inputTurn = new int[2];

    Splitter(Building building) {
        preferred = half(building, "output_priority");
        preferredInput = half(building, "input_priority");
        JsonNode node = building.json().path("filter");
        // Simulated stacks have normal quality. Higher grades take their own exit in the game.
        acceptsNormal = !node.isObject() || node.path("quality").asText("normal").equals("normal");
        filter = node.isObject() ? node.path("name").asText() : node.asText(null);
        require(filter == null || preferred != NONE, "splitter filter without a side at " + building.left() + "," + building.top());
    }

    /** @return index of the half that the setting names */
    private static int half(Building splitter, String setting) {
        String side = splitter.json().path(setting).asText("");
        if (side.isEmpty() || side.equals("none")) {
            return NONE;
        }
        // Left of a belt that moves south is east.
        boolean firstIsLeft = splitter.direction() == Tile.NORTH || splitter.direction() == Tile.EAST;
        return side.equals("left") == firstIsLeft ? 0 : 1;
    }

    /** Halves through which the item can leave. */
    List<BeltTile> exits(String item) {
        return filter == null ? List.of(halves) : List.of(filteredExit(item));
    }

    private BeltTile filteredExit(String item) {
        return halves[acceptsNormal && filter.equals(item) ? preferred : 1 - preferred];
    }

    /**
     * When both halves hold an item but only one of them fits, they take turns unless one has priority.
     *
     * @return whether the first item of this half has left it
     */
    boolean release(BeltTile half, int side) {
        int own = halves[0] == half ? 0 : 1;
        int first = preferredInput != NONE ? preferredInput : inputTurn[side];
        BeltTile other = halves[1 - own];
        if (first != own && other.first(side) != null && pass(side, other.first(side))) {
            other.removeFirst(side);
            inputTurn[side] = own;
        }
        if (pass(side, half.first(side))) {
            inputTurn[side] = 1 - own;
            return true;
        }
        return false;
    }

    private boolean pass(int side, String item) {
        if (filter != null) {
            return filteredExit(item).pass(side, item);
        }
        int first = preferred != NONE ? preferred : turn[side];
        for (int output : new int[]{first, 1 - first}) {
            if (halves[output].pass(side, item)) {
                turn[side] = 1 - output;
                return true;
            }
        }
        return false;
    }
}
