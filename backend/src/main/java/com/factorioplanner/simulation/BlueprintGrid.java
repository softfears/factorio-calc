package com.factorioplanner.simulation;

import com.factorioplanner.defence.Defence;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.machine.Beacon;
import com.factorioplanner.machine.Machine;
import com.factorioplanner.power.ElectricPole;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static com.factorioplanner.simulation.BrokenBlueprintException.require;

/** What stands on which tile. Tracks and trains lie across each other, so only their corners are kept. */
final class BlueprintGrid {

    static final String TANK = "storage-tank";

    private final GameDataset dataset;
    private final int directionsPerTurn;
    private final Map<Tile, Building> byTile = new HashMap<>();
    /** In the order of the blueprint. */
    private final List<Building> buildings = new ArrayList<>();
    private final Set<Tile> tracks = new HashSet<>();
    private int left = Integer.MAX_VALUE;
    private int top = Integer.MAX_VALUE;

    BlueprintGrid(GameDataset dataset, JsonNode blueprint, int directionsPerTurn) {
        this.dataset = dataset;
        this.directionsPerTurn = directionsPerTurn;
        blueprint.path("entities").forEach(this::place);
    }

    /** {@code null} on free land. */
    Building at(Tile tile) {
        return byTile.get(tile);
    }

    List<Building> buildings() {
        return buildings;
    }

    boolean hasTrackNear(Tile tile, int distance) {
        return tracks.stream().anyMatch(t -> Math.abs(t.x() - tile.x()) <= distance && Math.abs(t.y() - tile.y()) <= distance);
    }

    /** Leftmost column that a building takes. */
    int left() {
        return left;
    }

    int top() {
        return top;
    }

    private void place(JsonNode json) {
        String name = json.path("name").asText();
        int direction = json.path("direction").asInt() / directionsPerTurn;
        List<Integer> size = sizeOf(name);
        boolean isTurned = direction % 2 == 1;
        int width = size.get(isTurned ? 1 : 0);
        int height = size.get(isTurned ? 0 : 1);
        double x = json.path("position").path("x").asDouble() - width / 2.0;
        double y = json.path("position").path("y").asDouble() - height / 2.0;
        Tile corner = new Tile((int) Math.floor(x), (int) Math.floor(y));
        left = Math.min(left, corner.x());
        top = Math.min(top, corner.y());
        if (TrainStations.isTrackOrTrain(name)) {
            tracks.add(corner);
            return;
        }
        require(x == Math.rint(x) && y == Math.rint(y), name + " is off the grid");
        Building building = new Building(name, corner.x(), corner.y(), width, height, direction, json);
        for (int dx = 0; dx < width; dx++) {
            for (int dy = 0; dy < height; dy++) {
                if (byTile.put(new Tile(corner.x() + dx, corner.y() + dy), building) != null) {
                    throw new BrokenBlueprintException("overlap at " + corner.x() + "," + corner.y());
                }
            }
        }
        buildings.add(building);
    }

    /** Width and height of a building that looks north. The dataset has no sizes of what makes nothing. */
    private List<Integer> sizeOf(String name) {
        if (name.equals("accumulator") || name.equals("power-switch")) {
            return List.of(2, 2);
        }
        if (name.equals(TANK) || name.equals("solar-panel")) {
            return List.of(3, 3);
        }
        if (name.equals("train-stop") || TrainStations.isTrackOrTrain(name)) {
            return List.of(2, 2);
        }
        if (name.equals("pump") || name.endsWith("-combinator")) {
            return List.of(1, 2);
        }
        if (name.endsWith("splitter")) {
            return List.of(2, 1);
        }
        return dataset.findMachine(name).map(Machine::size)
                .or(() -> name.equals("roboport") ? Optional.of(List.of(4, 4)) : Optional.empty())
                .or(() -> dataset.findDefence(name).map(Defence::size))
                .or(() -> findPole(name).map(p -> List.of(p.size(), p.size())))
                .or(() -> dataset.findBeacon(name).map(Beacon::size)).orElse(List.of(1, 1));
    }

    Optional<ElectricPole> findPole(String name) {
        return dataset.content().electricPoles().stream().filter(p -> p.id().equals(name)).findFirst();
    }
}
