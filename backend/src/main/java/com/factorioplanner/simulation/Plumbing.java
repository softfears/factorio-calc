package com.factorioplanner.simulation;

import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.machine.FluidPort;
import com.factorioplanner.recipe.Recipe;
import com.factorioplanner.simulation.TrainStations.Station;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IntSummaryStatistics;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static com.factorioplanner.simulation.BrokenBlueprintException.require;

/** All pipes, pumps and tanks, and the machines connected to them. */
final class Plumbing {

    private static final String PIPE = "pipe";
    private static final String UNDERGROUND = "pipe-to-ground";
    private static final String PUMP = "pump";
    /** Tiles from end to end, since version 2.0. */
    private static final int LARGEST_PIPELINE = 320;

    private final GameDataset dataset;
    private final BlueprintGrid grid;
    private final TrainStations trains;
    private final Map<Tile, PipeNetwork> byTile = new HashMap<>();
    private final List<PipeNetwork> networks = new ArrayList<>();
    /** One tile of each pipe that is too long to work. */
    private final List<Tile> tooLong = new ArrayList<>();

    Plumbing(GameDataset dataset, BlueprintGrid grid, TrainStations trains, boolean limitsLength) {
        this.dataset = dataset;
        this.grid = grid;
        this.trains = trains;
        for (Building building : grid.buildings()) {
            if (building.name().equals(PIPE) || building.name().equals(UNDERGROUND)) {
                Tile at = building.corner();
                if (!byTile.containsKey(at)) {
                    PipeNetwork network = connectedTo(at, true);
                    networks.add(network);
                    network.tiles.forEach(t -> byTile.put(t, network));
                }
            }
        }
        if (limitsLength) {
            findLongPipes();
        }
    }

    /** {@code null} where there is no pipe. */
    PipeNetwork at(Tile tile) {
        return byTile.get(tile);
    }

    Collection<PipeNetwork> networks() {
        return networks;
    }

    List<Tile> tooLong() {
        return tooLong;
    }

    void step(Surroundings outside) {
        for (PipeNetwork network : networks) {
            if (network.isDrain) {
                network.amount -= outside.drain(network.fluid, network.amount);
            }
        }
    }

    /** Pipes without a pump between them work only up to a limited size. In longer ones everything stands still. */
    private void findLongPipes() {
        Set<Tile> seen = new HashSet<>();
        for (Tile at : byTile.keySet()) {
            if (seen.contains(at) || grid.at(at).name().equals(PUMP)) {
                continue;
            }
            Set<Tile> segment = connectedTo(at, false).tiles;
            seen.addAll(segment);
            IntSummaryStatistics columns = segment.stream().mapToInt(Tile::x).summaryStatistics();
            IntSummaryStatistics rows = segment.stream().mapToInt(Tile::y).summaryStatistics();
            if (Math.max(columns.getMax() - columns.getMin(), rows.getMax() - rows.getMin()) >= LARGEST_PIPELINE) {
                tooLong.add(at);
            }
        }
    }

    /** Whether the fluid gets from one tile to the other without a pump between them. */
    boolean areJoined(Tile from, Collection<Tile> others) {
        Set<Tile> segment = connectedTo(from, false).tiles;
        return others.stream().anyMatch(segment::contains);
    }

    /**
     * Walks through the pipes without recursion, as a long pipe would take more calls inside each other than the program has room for.
     *
     * @param isWhole whether to go on behind pumps, and by train to other stations of the same fluid
     */
    private PipeNetwork connectedTo(Tile start, boolean isWhole) {
        PipeNetwork network = new PipeNetwork();
        Deque<Tile> open = new ArrayDeque<>(List.of(start));
        while (!open.isEmpty()) {
            Tile at = open.pop();
            Building building = grid.at(at);
            if (!isWhole && building.name().equals(PUMP) || !network.tiles.add(at)) {
                continue;
            }
            if (building.name().equals(BlueprintGrid.TANK)) {
                addTank(building, network, isWhole, open);
            }
            for (int direction = 0; direction < 4; direction++) {
                if (opens(at, direction) && opens(at.next(direction), Tile.opposite(direction))) {
                    open.push(at.next(direction));
                }
            }
            if (building.name().equals(UNDERGROUND)) {
                open.push(otherEnd(at, building));
            }
        }
        return network;
    }

    private Tile otherEnd(Tile at, Building pipe) {
        int direction = Tile.opposite(pipe.direction());
        Tile other = at;
        for (int i = 1; i <= dataset.content().pipeline().undergroundDistance(); i++) {
            other = other.next(direction);
            Building found = grid.at(other);
            if (found != null && found.name().equals(UNDERGROUND) && found.direction() % 2 == pipe.direction() % 2) {
                require(found.direction() == direction, "underground pipe at " + at + " meets a pipe that faces the same way");
                return other;
            }
        }
        throw new BrokenBlueprintException("underground pipe without another end at " + at);
    }

    /** All of the tank, and what trains fill from it or empty into it. */
    private void addTank(Building tank, PipeNetwork network, boolean crossesTrains, Deque<Tile> open) {
        for (int x = 0; x < tank.width(); x++) {
            for (int y = 0; y < tank.height(); y++) {
                open.push(new Tile(tank.left() + x, tank.top() + y));
            }
        }
        Station station = stationOf(tank);
        require(station != null, "tank at " + tank.left() + "," + tank.top() + " belongs to no station");
        fill(network, station.item(), "");
        if (crossesTrains) {
            for (Building other : grid.buildings()) {
                if (other.name().equals(BlueprintGrid.TANK) && !network.tiles.contains(other.corner())) {
                    Station its = stationOf(other);
                    if (its != null && station.item().equals(its.item())) {
                        open.push(other.corner());
                    }
                }
            }
        }
    }

    private Station stationOf(Building tank) {
        return trains.at(tank.left() + 1, tank.top() + 1);
    }

    private static void fill(PipeNetwork network, String fluid, String place) {
        require(network.fluid == null || network.fluid.equals(fluid), "pipe mixes " + network.fluid + " with " + fluid + place);
        network.fluid = fluid;
    }

    /** Whether something at the tile lets fluid through in this direction. */
    boolean opens(Tile at, int direction) {
        Building building = grid.at(at);
        if (building == null) {
            return false;
        }
        return switch (building.name()) {
            case PIPE -> true;
            case UNDERGROUND -> building.direction() == direction;
            case PUMP -> direction % 2 == building.direction() % 2;
            case BlueprintGrid.TANK -> tankOpens(building, at, direction);
            default -> false;
        };
    }

    /** Two opposite corners have two openings each. */
    private static boolean tankOpens(Building tank, Tile at, int direction) {
        boolean isWest = at.x() == tank.left();
        boolean isNorth = at.y() == tank.top();
        boolean isCorner = (isWest || at.x() == tank.left() + 2) && (isNorth || at.y() == tank.top() + 2);
        boolean isFirst = tank.direction() % 2 == 0;
        return isCorner && (isWest == isNorth) == isFirst
                && (direction == (isWest ? Tile.WEST : Tile.EAST) || direction == (isNorth ? Tile.NORTH : Tile.SOUTH));
    }

    /** Finds the pipes for all fluids of the machine's recipe. */
    void attach(Works works) {
        Recipe recipe = works.process().recipe();
        attach(works, recipe.ingredients().stream().filter(i -> dataset.item(i.item()).isFluid()).map(i -> new Connection(i.item(), i.fluidPort())).toList(),
                works.machine.fluidInputs(), true);
        attach(works, recipe.products().stream().filter(p -> dataset.item(p.item()).isFluid()).map(p -> new Connection(p.item(), p.fluidPort())).toList(),
                works.machine.fluidOutputs(), false);
    }

    /** @param port number of the opening that the recipe reserves for the fluid, from 1; {@code null} for any */
    private record Connection(String fluid, Integer port) {
    }

    private void attach(Works works, List<Connection> connections, List<FluidPort> ports, boolean isInput) {
        Set<Integer> used = new HashSet<>();
        connections.forEach(c -> used.add(c.port()));
        int free = 1;
        for (int i = 0; i < connections.size(); i++) {
            Integer number = connections.get(i).port();
            if (number == null && used.stream().allMatch(Objects::isNull)) {
                // Seen in the game: with three connections the first of two fluids gets two of them.
                number = Math.ceilDiv(i * ports.size(), connections.size()) + 1;
            }
            while (number == null) {
                number = used.contains(free) ? null : free;
                free++;
            }
            String fluid = connections.get(i).fluid();
            FluidPort port = ports.get(number - 1).turned(works.building.direction(), works.building.width());
            Tile outside = inFrontOf(works.building, port);
            require(opens(outside, Tile.opposite(port.side().ordinal())), works.process().recipe().id() + ": no pipe for " + fluid + " at " + outside);
            PipeNetwork network = byTile.get(outside);
            fill(network, fluid, " at " + outside);
            if (isInput) {
                works.pipesIn.put(fluid, network);
                works.inlets.put(fluid, outside);
            } else {
                works.pipesOut.put(fluid, network);
            }
        }
    }

    private static Tile inFrontOf(Building building, FluidPort port) {
        Tile inside = switch (port.side()) {
            case NORTH -> new Tile(building.left() + port.offset(), building.top());
            case SOUTH -> new Tile(building.left() + port.offset(), building.top() + building.height() - 1);
            case WEST -> new Tile(building.left(), building.top() + port.offset());
            case EAST -> new Tile(building.left() + building.width() - 1, building.top() + port.offset());
        };
        return inside.next(port.side().ordinal());
    }
}
