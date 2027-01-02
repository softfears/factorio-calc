package com.factorioplanner.simulation;

import com.factorioplanner.logistics.Belt;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.factorioplanner.simulation.BrokenBlueprintException.require;

/** All belts, underground belts and splitters, joined the way the game joins them. */
final class BeltNetwork {

    /** Slots of both sides of a tile, times ticks in a second. */
    private static final double ITEMS_PER_SECOND_AT_ONE_TILE_PER_TICK = 480;

    private final BlueprintGrid grid;
    private final List<Belt> kinds;
    private final Map<Tile, BeltTile> tiles = new LinkedHashMap<>();
    /** From the ends of the belts to their beginnings, so that items make room for those behind them. */
    private final List<BeltTile> order = new ArrayList<>();

    BeltNetwork(BlueprintGrid grid, List<Belt> kinds) {
        this.grid = grid;
        this.kinds = kinds;
        grid.buildings().forEach(this::read);
        tiles.values().forEach(this::connect);
        sort();
    }

    /** {@code null} where there is no belt. */
    BeltTile at(Tile tile) {
        return tiles.get(tile);
    }

    Collection<BeltTile> tiles() {
        return tiles.values();
    }

    void step(Surroundings outside) {
        for (BeltTile tile : order) {
            tile.step(outside);
        }
    }

    private void read(Building building) {
        for (Belt belt : kinds) {
            boolean isUnderground = building.name().equals(belt.undergroundId());
            if (building.name().equals(belt.id()) || isUnderground) {
                BeltTile tile = add(building.corner(), building.direction(), belt);
                tile.isEntrance = isUnderground && building.json().path("type").asText().equals("input");
                tile.isExit = isUnderground && !tile.isEntrance;
            } else if (building.name().equals(belt.splitterId())) {
                Splitter splitter = new Splitter(building);
                for (int i = 0; i < 2; i++) {
                    Tile at = building.direction() % 2 == 0 ? new Tile(building.left() + i, building.top()) : new Tile(building.left(), building.top() + i);
                    splitter.halves[i] = add(at, building.direction(), belt);
                    splitter.halves[i].splitter = splitter;
                }
            }
        }
    }

    private BeltTile add(Tile at, int direction, Belt belt) {
        BeltTile tile = new BeltTile(at, direction, belt.itemsPerSecond() / ITEMS_PER_SECOND_AT_ONE_TILE_PER_TICK);
        tiles.put(at, tile);
        return tile;
    }

    private void connect(BeltTile tile) {
        if (tile.isEntrance) {
            tile.undergroundExit = undergroundExit(tile);
            // Keep the hidden slots out of the surface index. Belts and inserters above
            // the tunnel must never see them, even where two tunnels cross.
            BeltTile tail = tile;
            for (Tile at = tile.at.next(tile.direction); !at.equals(tile.undergroundExit.at); at = at.next(tile.direction)) {
                tail.next = new BeltTile(at, tile.direction, tile.tilesPerTick);
                tail = tail.next;
            }
            tail.next = tile.undergroundExit;
            return;
        }
        BeltTile next = tiles.get(tile.at.next(tile.direction));
        if (next == null || next.direction == Tile.opposite(tile.direction)) {
            return;
        }
        if (next.direction == tile.direction) {
            require(!next.isExit, "belt runs into the end of an underground belt at " + next.at);
            tile.next = next;
            return;
        }
        // Belts pass by splitters and underground belts sideways without entering in a useful way.
        require(!next.isExit && !next.isEntrance && next.splitter == null, "belt enters from the side at " + next.at);
        tile.next = next;
        boolean isCurve = !feeds(next, next.direction) && !(feeds(next, (next.direction + 1) % 4) && feeds(next, (next.direction + 3) % 4));
        tile.isSideLoading = !isCurve;
        // Moving to the right of the target's direction means coming from its left.
        tile.sideLane = tile.direction == (next.direction + 1) % 4 ? BeltTile.LEFT : BeltTile.RIGHT;
    }

    /** Whether a belt moving in this direction runs into the tile. */
    private boolean feeds(BeltTile target, int direction) {
        BeltTile source = tiles.get(target.at.next(Tile.opposite(direction)));
        return source != null && source.direction == direction && !source.isEntrance;
    }

    private BeltTile undergroundExit(BeltTile entrance) {
        String name = grid.at(entrance.at).name();
        int reach = kinds.stream().filter(b -> name.equals(b.undergroundId())).findFirst().orElseThrow().undergroundDistance();
        Tile at = entrance.at;
        for (int i = 1; i <= reach; i++) {
            at = at.next(entrance.direction);
            BeltTile other = tiles.get(at);
            if (other != null && grid.at(at).name().equals(name) && other.direction == entrance.direction) {
                require(other.isExit, "underground belt at " + entrance.at + " meets another entrance");
                return other;
            }
        }
        throw new BrokenBlueprintException("underground belt without an exit at " + entrance.at);
    }

    private void sort() {
        Set<BeltTile> seen = new HashSet<>();
        for (BeltTile start : tiles.values()) {
            Deque<BeltTile> path = new ArrayDeque<>();
            for (BeltTile tile = start; tile != null && seen.add(tile); tile = tile.next) {
                path.push(tile);
            }
            order.addAll(path);
        }
    }

    /**
     * A belt that ends must feed an inserter or leave the blueprint; anything else is a gap in the layout.
     *
     * @param emptied tiles from which something is taken
     */
    void checkDeadEnds(Set<BeltTile> emptied) {
        Map<BeltTile, List<BeltTile>> sources = new HashMap<>();
        tiles.values().stream().filter(l -> l.next != null).forEach(l -> sources.computeIfAbsent(l.nextOnMap(), n -> new ArrayList<>()).add(l));
        for (BeltTile end : tiles.values()) {
            // One half of a splitter often leads nowhere on purpose.
            if (end.next != null || end.isDrain || end.splitter != null) {
                continue;
            }
            BeltTile at = end;
            while (!emptied.contains(at)) {
                List<BeltTile> before = sources.getOrDefault(at, List.of());
                require(before.size() == 1 && before.getFirst().splitter == null, "belt leads nowhere at " + end.at);
                at = before.getFirst();
            }
        }
    }
}
