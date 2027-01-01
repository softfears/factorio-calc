package com.factorioplanner.construction;

import com.factorioplanner.construction.PlacedEntity.Details;
import com.factorioplanner.construction.PlacedEntity.SplitterPriority;
import com.factorioplanner.construction.PlacedEntity.UndergroundEnd;
import com.factorioplanner.logistics.Belt;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;

/** The grid on which the factory is laid out. Two buildings can never share a tile. */
final class BuildingSite {

    static final String PIPE = "pipe";
    static final String UNDERGROUND_PIPE = "pipe-to-ground";
    static final String PUMP = "pump";

    private final Map<Tile, PlacedEntity> taken = new HashMap<>();
    private final List<PlacedEntity> entities = new ArrayList<>();
    private final Set<Tile> reserved = new HashSet<>();
    private final List<Area> rooms = new ArrayList<>();
    // Set only after the separate nuclear district has been joined to the main factory.
    // The final outfitter adds the protected electrical connection after all other consumers.
    private Integer nuclearPowerBoundary;

    void nuclearPowerBoundary(int x) {
        nuclearPowerBoundary = x;
    }

    Integer nuclearPowerBoundary() {
        return nuclearPowerBoundary;
    }

    /** A red wire. The outputs of combinators have connections of their own. */
    record RedWire(PlacedEntity from, boolean isFromOutput, PlacedEntity to, boolean isToOutput) {
    }

    private final List<RedWire> redWires = new ArrayList<>();

    void redWire(PlacedEntity from, boolean isFromOutput, PlacedEntity to, boolean isToOutput) {
        redWires.add(new RedWire(from, isFromOutput, to, isToOutput));
    }

    /** The red wires by the positions of what they join in {@link #entities}. */
    List<ConstructedFactory.SignalWire> signalWires() {
        Map<PlacedEntity, Integer> positions = new IdentityHashMap<>();
        for (int i = 0; i < entities.size() && !redWires.isEmpty(); i++) {
            positions.put(entities.get(i), i);
        }
        return redWires.stream().map(w -> new ConstructedFactory.SignalWire(positions.get(w.from()), w.isFromOutput(), positions.get(w.to()), w.isToOutput())).toList();
    }

    BuildingSite copy() {
        BuildingSite copy = new BuildingSite();
        entities.forEach(copy::add);
        copy.rooms.addAll(rooms);
        copy.nuclearPowerBoundary = nuclearPowerBoundary;
        copy.redWires.addAll(redWires);
        return copy;
    }

    /** Everything that stands on another site, with its wires. @param change where it goes from there */
    void addAll(BuildingSite other, UnaryOperator<PlacedEntity> change) {
        Map<PlacedEntity, PlacedEntity> changed = new IdentityHashMap<>();
        for (PlacedEntity entity : other.entities) {
            PlacedEntity placed = change.apply(entity);
            changed.put(entity, placed);
            add(placed);
        }
        other.redWires.forEach(w -> redWires.add(new RedWire(changed.get(w.from()), w.isFromOutput(), changed.get(w.to()), w.isToOutput())));
    }

    void add(PlacedEntity entity) {
        if (entity.details() instanceof PlacedEntity.Rail) {
            addRail(entity);
            return;
        }
        if (entity.details() instanceof PlacedEntity.RollingStock) {
            entities.add(entity);
            return;
        }
        for (Tile tile : entity.tiles()) {
            PlacedEntity other = taken.put(tile, entity);
            // A signal is small enough to stand between tracks that bend.
            if (other != null && !(other.details() instanceof PlacedEntity.Rail && entity.name().equals(RailNet.SIGNAL))) {
                throw new IllegalStateException(entity.name() + " and " + other.name() + " overlap at " + tile);
            }
        }
        entities.add(entity);
    }

    private void addRail(PlacedEntity rail) {
        for (Tile tile : RailShape.tiles(rail)) {
            PlacedEntity other = taken.putIfAbsent(tile, rail);
            if (other != null && !(other.details() instanceof PlacedEntity.Rail)) {
                throw new IllegalStateException("The track runs into " + other.name() + " at " + tile);
            }
        }
        entities.add(rail);
    }

    void add(String name, Tile tile, Direction direction, Details details) {
        add(PlacedEntity.small(name, tile, direction, details));
    }

    void remove(PlacedEntity entity) {
        entity.tiles().forEach(taken::remove);
        entities.remove(entity);
    }

    boolean isFree(Tile tile) {
        return !taken.containsKey(tile) && !reserved.contains(tile);
    }

    /** Tiles that have to stay empty for now, although nothing stands there. */
    void reserve(Collection<Tile> tiles) {
        reserved.addAll(tiles);
    }

    void releaseReserved() {
        reserved.clear();
    }

    /** Free squares meant for roboports. Whoever builds before them should leave these alone. */
    List<Area> rooms() {
        return rooms;
    }

    void reserveRooms() {
        rooms.forEach(room -> reserve(room.tiles().toList()));
    }

    Optional<PlacedEntity> at(Tile tile) {
        return Optional.ofNullable(taken.get(tile));
    }

    List<PlacedEntity> entities() {
        return entities;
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
        add(new PlacedEntity(belt.splitterId(), west.x(), west.y(), 2, 1, direction, new SplitterPriority(null, preferredOutput)));
    }

    /** A splitter on two neighbouring tiles. */
    void splitter(Belt belt, Tile first, Tile second, Direction direction, String preferredOutput) {
        prioritySplitter(belt, first, second, direction, new SplitterPriority(null, preferredOutput));
    }

    /** A splitter on two neighbouring tiles. */
    void prioritySplitter(Belt belt, Tile first, Tile second, Direction direction, SplitterPriority priority) {
        boolean isUpright = first.x() == second.x();
        add(new PlacedEntity(belt.splitterId(), Math.min(first.x(), second.x()), Math.min(first.y(), second.y()), isUpright ? 1 : 2,
                isUpright ? 2 : 1, direction, priority));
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
