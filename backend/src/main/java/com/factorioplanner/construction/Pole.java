package com.factorioplanner.construction;

import com.factorioplanner.machine.Quality;
import com.factorioplanner.power.ElectricPole;

/** The kind of electric pole used in a blueprint, with the reach that its quality gives it. */
record Pole(String id, String qualityId, int size, double wireReach, double supplyDistance) {

    /** Read from the game: every level of quality lengthens wires by two tiles and moves the edges of the supply area by one. */
    private static final int WIRE_PER_LEVEL = 2;
    private static final int SUPPLY_PER_LEVEL = 1;

    static Pole create(ElectricPole kind, Quality quality) {
        return new Pole(kind.id(), quality.level() == 0 ? null : quality.id(), kind.size(), kind.wireReach() + WIRE_PER_LEVEL * quality.level(),
                kind.supplyDistance() + SUPPLY_PER_LEVEL * quality.level());
    }

    /** @param tile the upper left one, when the pole takes more than one */
    PlacedEntity at(Tile tile) {
        return new PlacedEntity(id, tile.x(), tile.y(), size, size, Direction.NORTH, new PlacedEntity.PoleKind(qualityId));
    }

    boolean powers(Tile tile, PlacedEntity entity) {
        double x = tile.x() + size / 2.0;
        double y = tile.y() + size / 2.0;
        return x - supplyDistance < entity.left() + entity.width() && x + supplyDistance > entity.left()
                && y - supplyDistance < entity.top() + entity.height() && y + supplyDistance > entity.top();
    }
}
