package com.factorioplanner.construction;

import com.factorioplanner.construction.PlacedEntity.Details;
import com.factorioplanner.construction.PlacedEntity.SplitterOutput;
import com.factorioplanner.construction.PlacedEntity.UndergroundEnd;
import com.factorioplanner.logistics.Belt;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The grid on which the factory is laid out. Two buildings can never share a tile. */
final class BuildingSite {

    static final String PIPE = "pipe";
    static final String UNDERGROUND_PIPE = "pipe-to-ground";
    static final String PUMP = "pump";

    private final Map<Tile, PlacedEntity> taken = new HashMap<>();
    private final List<PlacedEntity> entities = new ArrayList<>();

    void add(PlacedEntity entity) {
        for (Tile tile : entity.tiles()) {
            PlacedEntity other = taken.put(tile, entity);
            if (other != null) {
                throw new IllegalStateException(entity.name() + " and " + other.name() + " overlap at " + tile);
            }
        }
        entities.add(entity);
    }

    void add(String name, Tile tile, Direction direction, Details details) {
        add(PlacedEntity.small(name, tile, direction, details));
    }

    boolean isFree(Tile tile) {
        return !taken.containsKey(tile);
    }

    List<PlacedEntity> entities() {
        return entities;
    }

    /** Tiles of the smallest rectangle around everything. */
    long area() {
        int left = entities.stream().mapToInt(PlacedEntity::left).min().orElse(0);
        int top = entities.stream().mapToInt(PlacedEntity::top).min().orElse(0);
        int right = entities.stream().mapToInt(e -> e.left() + e.width()).max().orElse(0);
        int bottom = entities.stream().mapToInt(e -> e.top() + e.height()).max().orElse(0);
        return (long) (right - left) * (bottom - top);
    }

    /** A belt through the given corners, both ends included. The last tile keeps the direction of the last section. */
    void belt(Belt belt, Tile... corners) {
        for (int i = 0; i + 1 < corners.length; i++) {
            Direction direction = corners[i].towards(corners[i + 1]);
            for (Tile tile = corners[i]; !tile.equals(corners[i + 1]); tile = tile.next(direction)) {
                beltTile(belt, tile, direction);
            }
        }
        Tile last = corners[corners.length - 1];
        beltTile(belt, last, corners[corners.length - 2].towards(last));
    }

    void beltTile(Belt belt, Tile tile, Direction direction) {
        add(belt.id(), tile, direction, PlacedEntity.PLAIN);
    }

    void undergroundBelt(Belt belt, Tile entrance, Tile exit) {
        Direction direction = entrance.towards(exit);
        add(belt.undergroundId(), entrance, direction, new UndergroundEnd(true));
        add(belt.undergroundId(), exit, direction, new UndergroundEnd(false));
    }

    /** A splitter for a belt that runs north or south. It takes the given tile and the one to the east. */
    void splitter(Belt belt, Tile west, Direction direction, String preferredOutput) {
        add(new PlacedEntity(belt.splitterId(), west.x(), west.y(), 2, 1, direction, new SplitterOutput(preferredOutput)));
    }

    /** A splitter on two neighbouring tiles. */
    void splitter(Belt belt, Tile first, Tile second, Direction direction, String preferredOutput) {
        boolean isUpright = first.x() == second.x();
        add(new PlacedEntity(belt.splitterId(), Math.min(first.x(), second.x()), Math.min(first.y(), second.y()), isUpright ? 1 : 2,
                isUpright ? 2 : 1, direction, new SplitterOutput(preferredOutput)));
    }

    void pipe(Tile tile) {
        add(PIPE, tile, Direction.NORTH, PlacedEntity.PLAIN);
    }

    /** A pair of underground pipes. Their open ends face away from each other. */
    void undergroundPipe(Tile first, Tile second) {
        Direction direction = first.towards(second);
        add(UNDERGROUND_PIPE, first, direction.opposite(), PlacedEntity.PLAIN);
        add(UNDERGROUND_PIPE, second, direction, PlacedEntity.PLAIN);
    }
}
