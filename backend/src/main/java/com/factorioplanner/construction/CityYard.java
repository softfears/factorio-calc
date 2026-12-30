package com.factorioplanner.construction;

import com.factorioplanner.construction.CityStop.Kind;
import com.factorioplanner.construction.PlacedEntity.Arithmetic;
import com.factorioplanner.construction.PlacedEntity.CargoChest;
import com.factorioplanner.construction.PlacedEntity.RollingStock;
import com.factorioplanner.construction.PlacedEntity.SignalKind;
import com.factorioplanner.construction.PlacedEntity.TrainStop;

import java.util.ArrayList;
import java.util.List;

/**
 * The stations of one city block, one below the other. Each has its own track that leaves the street in the west and joins
 * the one in the east, with room for a train at the platform and another one waiting behind it. Trains keep to the right, so
 * no track ever crosses the oncoming one.
 *
 * <p>The cargo is handled south of the track. Belts and pipes to the machines leave in the west, below the waiting train,
 * and dive below the tracks of the stations between them and where they go.
 */
final class CityYard {

    static final String CHEST = "steel-chest";
    static final String TANK = "storage-tank";
    static final int TANK_CAPACITY = 25_000;
    static final int WAGONS = 2;
    /** Inserters that reach a wagon from one side. */
    static final int MOST_CHESTS = 6;

    /** Middle of the first track. Where it leaves the street, there is room for the signal before the crossing. */
    static final int FIRST_TRACK = 15;
    /** Rows from one track to the next: the track, inserters, chests, inserters, belts, and a row where belts dive. */
    static final int PITCH = 8;
    /** Rows below the middle of a track in which its belts leave. */
    private static final int LEAVING = 6;
    static final int FIRST_COLUMN = 20;
    static final int COLUMN_PITCH = 3;
    /** Tiles from the middle of the stations to the last line, behind the chests of a train. */
    private static final int NEAREST_LINE = 27;

    /** Tiles west of the middle of the station, where the train stops. */
    private static final int LOCOMOTIVE = 3;
    private static final int WAGON_LENGTH = 7;
    private static final int TRAIN = WAGON_LENGTH * (WAGONS + 1);
    private static final int FRONT_WAGON = 8;
    private static final int BACK_WAGON = 15;
    private static final int GAP = 14;
    /** Where another train waits. */
    private static final int WAITING = 22;

    private final CityFrame frame;
    private final RailNet rails;
    private final List<CityStop> stops;
    private final Pole pole;
    private final int pipeReach;
    /** Column of the middle of the stations. */
    private final int platform;
    private final int firstColumn;
    private final boolean isOutward;

    /**
     * @param firstColumn of the lines
     * @param isOutward   whether the lines leave the block across the street in the north, and not to its middle
     */
    CityYard(CityFrame frame, RailNet rails, List<CityStop> stops, int firstColumn, boolean isOutward, Pole pole, int pipeReach) {
        this.isOutward = isOutward;
        this.firstColumn = firstColumn;
        this.frame = frame;
        this.rails = rails;
        this.stops = stops;
        this.pole = pole;
        this.pipeReach = pipeReach;
        this.platform = platform(frame.size());
    }

    private static int platform(int size) {
        return size - RailNet.CROSSING - 3;
    }

    /** First row that is free below so many stations. */
    static int height(int stations) {
        return stations == 0 ? RailNet.CROSSING : track(stations - 1) + LEAVING;
    }

    static int track(int number) {
        return FIRST_TRACK + PITCH * number;
    }

    /** How many stations have room for their belts beside each other and for their tracks. */
    static int mostStations(int size) {
        int columns = (platform(size) - NEAREST_LINE - FIRST_COLUMN) / COLUMN_PITCH + 1;
        // The tracks join the street before the next crossing.
        int tracks = (size - RailNet.CROSSING - 4 - RailShape.TURN - FIRST_TRACK) / PITCH + 1;
        return Math.min(columns, tracks);
    }

    /** Column of the first line when the lines leave as near to the platforms as possible, so that belts are short. */
    static int firstColumn(int stations, int size) {
        return platform(size) - NEAREST_LINE - COLUMN_PITCH * (stations - 1);
    }

    /** Column of a line that leaves the block. The lines pass the stations before theirs in the west. */
    static int outwardColumn(int number, int stations, int size) {
        return firstColumn(stations, size) + COLUMN_PITCH * (stations - 1 - number);
    }

    private int column(int number) {
        return firstColumn + COLUMN_PITCH * (isOutward ? stops.size() - 1 - number : number);
    }

    /** Builds everything. The lines go on below {@link #height}, or above the first track. */
    List<CityLine> build() {
        List<CityLine> lines = new ArrayList<>();
        for (int i = 0; i < stops.size(); i++) {
            CityStop stop = stops.get(i);
            int y = track(i);
            layTrack(y);
            CityLine line = new CityLine(frame, stop.belt(), stop.isInward(), pipeReach);
            lines.add(line);
            buildStop(stop, y);
            if (stop.isFluid()) {
                buildTanks(stop, line, y, column(i));
            } else if (stop.kind() == Kind.FUEL) {
                buildFuel(stop, line, y, column(i));
            } else {
                buildChests(stop, line, y, column(i));
            }
            if (isOutward) {
                passNorth(line, i);
            } else {
                passSouth(line, i);
            }
        }
        return lines;
    }

    /** Under the tracks of all stations below. */
    private void passSouth(CityLine line, int number) {
        int column = column(number);
        for (int below = number + 1; below < stops.size(); below++) {
            // Under the next track and on to the one after it.
            Tile exit = new Tile(column, track(below) + 1);
            line.dive(new Tile(column, track(below) - 2), exit);
            if (line.isPipe()) {
                line.pipeBetween(exit, new Tile(column, track(below) + LEAVING), Direction.SOUTH);
            } else {
                for (int row = track(below) + 2; row < track(below) + LEAVING; row++) {
                    line.belt(new Tile(column, row), Direction.SOUTH);
                }
            }
        }
    }

    /** Under its own track and those of all stations above. */
    private void passNorth(CityLine line, int number) {
        int column = column(number);
        // The station has laid the row in which the line turns.
        int bend = track(number) + (line.isPipe() ? LEAVING - 1 : LEAVING - 2);
        for (int above = number; above >= 0; above--) {
            Tile entrance = new Tile(column, track(above) + 1);
            if (line.isPipe()) {
                line.pipeBetween(new Tile(column, bend), entrance, Direction.NORTH);
            } else {
                for (int row = bend - 1; row > entrance.y(); row--) {
                    line.belt(new Tile(column, row), Direction.NORTH);
                }
            }
            bend = track(above) - 2;
            line.dive(entrance, new Tile(column, bend));
        }
    }

    // --- track -----------------------------------------------------------------------------------

    private void layTrack(int y) {
        rails.rightTurn(frame, RailNet.LANE, y + RailShape.TURN, Direction.NORTH);
        rails.straight(frame, RailNet.CROSSING, frame.size() - RailNet.CROSSING, y);
        rails.rightTurn(frame, frame.size() - RailNet.CROSSING, y, Direction.EAST);
        rails.signal(frame, false, RailNet.CROSSING + 2, y, Direction.EAST);
        rails.signal(frame, false, platform - WAITING + 1, y, Direction.EAST);
        rails.signal(frame, true, frame.size() - RailNet.CROSSING, y, Direction.EAST);
    }

    private void buildStop(CityStop stop, int y) {
        Integer limit = stop.kind() == Kind.UNLOAD ? null : 2;
        PlacedEntity station = frame.add(new PlacedEntity("train-stop", platform - 1, y + 1, 2, 2, Direction.EAST, new TrainStop(stop.station(), limit)));
        for (int column : new int[]{platform - WAGON_LENGTH, platform - GAP, platform - TRAIN}) {
            frame.add(pole.at(new Tile(column, y + 2)));
        }
        for (int i = 0; i < stop.trains(); i++) {
            buildTrain(stop, y, platform - LOCOMOTIVE - i * WAITING);
        }
        if (stop.kind() == Kind.UNLOAD) {
            buildCounter(stop, station, y);
        }
    }

    private void buildTrain(CityStop stop, int y, int middle) {
        frame.add(stock("locomotive", middle, y, new RollingStock(stop.order())));
        for (int i = 1; i <= WAGONS; i++) {
            frame.add(stock(stop.isFluid() ? "fluid-wagon" : "cargo-wagon", middle - i * WAGON_LENGTH, y, new RollingStock(null)));
        }
    }

    private static PlacedEntity stock(String name, int middle, int y, RollingStock details) {
        return new PlacedEntity(name, middle - 3, y - 1, 6, 2, Direction.EAST, details);
    }

    /**
     * Tells how many whole loads fit in the chests, so that a train only comes when it can be emptied, and sends it first to
     * the station that has the least. Among empty ones the smallest user comes first.
     */
    private void buildCounter(CityStop stop, PlacedEntity station, int y) {
        int room = stop.room();
        SignalKind kind = stop.isFluid() ? SignalKind.FLUID : SignalKind.ITEM;
        PlacedEntity missing = combinator(platform - 6, y, new Arithmetic(stop.itemId(), kind, "-", room, "signal-A"));
        PlacedEntity loads = combinator(platform - 5, y, new Arithmetic("signal-A", SignalKind.VIRTUAL, "/", -stop.lot(), "signal-L"));
        // Combinators only know whole numbers.
        PlacedEntity priority = combinator(platform - 4, y, room <= stop.urgency() ? new Arithmetic("signal-A", SignalKind.VIRTUAL, "*", -(stop.urgency() / room), "signal-P")
                : new Arithmetic("signal-A", SignalKind.VIRTUAL, "/", -Math.ceilDiv(room, stop.urgency()), "signal-P"));
        frame.site().redWire(missing, true, loads, false);
        frame.site().redWire(loads, false, priority, false);
        frame.site().redWire(loads, true, priority, true);
        frame.site().redWire(priority, true, station, false);
        counter = missing;
    }

    private PlacedEntity counter;

    private PlacedEntity combinator(int column, int y, Arithmetic work) {
        return frame.add(new PlacedEntity("arithmetic-combinator", column, y + 3, 1, 2, Direction.NORTH, work));
    }

    // --- solid items -----------------------------------------------------------------------------

    /**
     * Each wagon has its own belt. A splitter mixes the two, and each half of the mixture fills one side of the belt to the
     * machines. So both wagons empty equally even if the machines use one side of the belt only.
     */
    private void buildChests(CityStop stop, CityLine line, int y, int column) {
        PlacedEntity previous = counter;
        for (int first : new int[]{platform - FRONT_WAGON, platform - BACK_WAGON}) {
            for (int i = 0; i < stop.chests(); i++) {
                int x = first - i;
                PlacedEntity chest = frame.add(PlacedEntity.small(CHEST, new Tile(x, y + 2), Direction.NORTH, new CargoChest(stop.slots())));
                Direction from = stop.isInward() ? Direction.NORTH : Direction.SOUTH;
                frame.add(PlacedEntity.small(stop.wagonArm().id(), new Tile(x, y + 1), from, PlacedEntity.PLAIN));
                frame.add(PlacedEntity.small(stop.beltArm().id(), new Tile(x, y + 3), from, PlacedEntity.PLAIN));
                if (stop.isInward()) {
                    frame.site().redWire(previous, false, chest, false);
                    previous = chest;
                }
            }
        }
        int front = platform - FRONT_WAGON;
        int back = platform - BACK_WAGON;
        int last = platform - BACK_WAGON - MOST_CHESTS + 1;
        if (!stop.isInward()) {
            // The belt comes from below. A splitter gives half to each wagon.
            startToStation(line, column, y);
            eastward(stop, column + 1, last - 3, y + 4);
            splitter(stop, last - 2, y + 4, Direction.EAST);
            eastward(stop, last - 1, back, y + 4);
            eastward(stop, last - 1, front - MOST_CHESTS, y + 5);
            tile(stop, front - MOST_CHESTS + 1, y + 5, Direction.NORTH);
            eastward(stop, front - MOST_CHESTS + 1, front, y + 4);
            return;
        }
        eastward(stop, front - MOST_CHESTS + 1, front, y + 4);
        tile(stop, front + 1, y + 4, Direction.SOUTH);
        westward(stop, front + 1, last - 3, y + 5);
        westward(stop, back, last, y + 4);
        // Entering from the side moves the items to the other half of the belt, the one that the front wagon uses.
        tile(stop, last - 1, y + 4, Direction.NORTH);
        tile(stop, last - 1, y + 3, Direction.WEST);
        tile(stop, last - 2, y + 3, Direction.WEST);
        tile(stop, last - 3, y + 3, Direction.SOUTH);
        westward(stop, last - 2, last - 3, y + 4);
        splitter(stop, last - 4, y + 4, Direction.WEST);
        // Both halves enter the belt to the machines from the side.
        tile(stop, last - 5, y + 4, Direction.NORTH);
        tile(stop, last - 5, y + 3, Direction.WEST);
        tile(stop, last - 6, y + 3, Direction.SOUTH);
        tile(stop, last - 5, y + 5, Direction.WEST);
        tile(stop, last - 6, y + 5, Direction.NORTH);
        westward(stop, last - 6, column + 1, y + 4);
        line.belt(new Tile(column, y + 4), isOutward ? Direction.NORTH : Direction.SOUTH);
        if (!isOutward) {
            line.belt(new Tile(column, y + 5), Direction.SOUTH);
        }
    }

    /** The first tiles of a line that brings items to the station. */
    private void startToStation(CityLine line, int column, int y) {
        line.belt(new Tile(column, y + 4), Direction.WEST);
        if (!isOutward) {
            line.belt(new Tile(column, y + 5), Direction.SOUTH);
        }
    }

    private void buildFuel(CityStop stop, CityLine line, int y, int column) {
        startToStation(line, column, y);
        int front = platform - LOCOMOTIVE - 1;
        eastward(stop, column + 1, front, y + 4);
        for (int x = front; x > front - 3; x--) {
            frame.add(PlacedEntity.small(CHEST, new Tile(x, y + 2), Direction.NORTH, new CargoChest(stop.slots())));
            frame.add(PlacedEntity.small(stop.wagonArm().id(), new Tile(x, y + 1), Direction.SOUTH, PlacedEntity.PLAIN));
            frame.add(PlacedEntity.small(stop.beltArm().id(), new Tile(x, y + 3), Direction.SOUTH, PlacedEntity.PLAIN));
        }
    }

    private void tile(CityStop stop, int x, int y, Direction direction) {
        frame.add(PlacedEntity.small(stop.belt().id(), new Tile(x, y), direction, PlacedEntity.PLAIN));
    }

    private void eastward(CityStop stop, int from, int to, int y) {
        for (int x = from; x <= to; x++) {
            tile(stop, x, y, Direction.EAST);
        }
    }

    private void westward(CityStop stop, int from, int to, int y) {
        for (int x = from; x >= to; x--) {
            tile(stop, x, y, Direction.WEST);
        }
    }

    private void splitter(CityStop stop, int x, int y, Direction direction) {
        frame.add(new PlacedEntity(stop.belt().splitterId(), x, y, 1, 2, direction, new PlacedEntity.SplitterPriority(null, null)));
    }

    // --- fluids ----------------------------------------------------------------------------------

    /** A tank with a pump for each wagon. The openings of a tank are above its western column and below its eastern one. */
    private void buildTanks(CityStop stop, CityLine line, int y, int column) {
        PlacedEntity previous = counter;
        int[] openings = {platform - FRONT_WAGON - 1, platform - BACK_WAGON - 1};
        for (int opening : openings) {
            PlacedEntity tank = frame.add(new PlacedEntity(TANK, opening - 2, y + 3, 3, 3, Direction.NORTH, PlacedEntity.PLAIN));
            frame.add(new PlacedEntity(BuildingSite.PUMP, opening - 2, y + 1, 1, 2, stop.isInward() ? Direction.SOUTH : Direction.NORTH, PlacedEntity.PLAIN));
            if (stop.isInward()) {
                frame.site().redWire(previous, false, tank, false);
                previous = tank;
            }
        }
        int below = y + LEAVING;
        line.pipe(new Tile(openings[0], below));
        line.pipeBetween(new Tile(openings[0], below), new Tile(openings[1], below), Direction.WEST);
        line.pipe(new Tile(openings[1], below));
        line.pipeBetween(new Tile(openings[1], below), new Tile(column + 1, below), Direction.WEST);
        line.pipe(new Tile(column + 1, below));
        line.pipe(new Tile(column + 1, below - 1));
        line.pipe(new Tile(column, below - 1));
    }
}
