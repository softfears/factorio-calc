package com.factorioplanner.construction;

import com.factorioplanner.construction.InserterChooser.Choice;
import com.factorioplanner.production.BeaconPattern;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * Single laboratories in rings of beacons, which neighbours share.
 *
 * <p>Between a laboratory and its ring there is room for one belt on each side. The first two lines wind up and down through
 * the columns, the other two to and fro through the rows. At the corners of the ring one of them passes below the other in
 * such a way that the slowest underground belt reaches across the beacons.
 *
 * <p>With belts on all four sides nothing larger than one tile fits in. For a large pole one of them dives once more beside
 * the laboratory, and the inserter there takes from the underground belt where it comes up or goes down.
 */
final class LaboratoryRing extends LaboratoryLayout {

    /** From the last tile inside a ring to the inner one of two belts that turn round outside. */
    private static final int TURN = 5;
    /** Rows above the first laboratory's ring that the lines need to enter. */
    private static final int ENTRY = 8;

    /** Hidden tiles of a belt that makes room for a pole, counted from the corner where the other belt passes. */
    private static final int HIDDEN = BeaconPattern.RING_MARGIN + 1;
    private static final int HIDDEN_LENGTH = 2;

    private record Cell(RowTask task, int column, int row) {
    }

    private final List<RowTask> tasks;
    private final int columns;
    private final int rows;
    private final int inside;
    private final int pitch;
    private final int left;
    private final int room;
    /** Belts that make room for poles, by their place in the order. */
    private final Set<Integer> diving = new HashSet<>();
    private final Set<Tile> placed = new HashSet<>();

    LaboratoryRing(Laboratories laboratories, InserterChooser inserters, Pole pole, Beacons beacons, int width, int room) {
        super(laboratories, inserters, pole, beacons);
        this.tasks = laboratories.tasks();
        this.room = room;
        this.pitch = beacons.pattern().pitch();
        this.inside = pitch - beacons.size();
        this.left = lines() > BeaconPattern.BUNDLE ? TURN + 2 : beacons.size();
        int count = tasks.stream().mapToInt(RowTask::machines).sum();
        int best = 1;
        long least = Long.MAX_VALUE;
        for (int number = 1; number <= count; number++) {
            int across = width(number, Math.ceilDiv(count, number));
            long cost = Math.max(across, height(number, Math.ceilDiv(count, number))) + 2L * Math.max(0, across - width);
            if (cost < least) {
                least = cost;
                best = number;
            }
        }
        this.columns = best;
        this.rows = Math.ceilDiv(count, best);
    }

    private int lines() {
        return laboratories.lines().size();
    }

    private int width(int columns, int rows) {
        return left + (columns - 1) * pitch + inside + (lines() > BeaconPattern.BUNDLE && rows > 1 ? TURN + 1 : beacons.size());
    }

    private int height(int columns, int rows) {
        return ENTRY + (rows - 1) * pitch + inside + (columns > 1 ? TURN + 1 : beacons.size());
    }

    @Override
    int width() {
        return width(columns, rows);
    }

    @Override
    int height() {
        return height(columns, rows);
    }

    @Override
    void build(List<PackLine> order) {
        List<Cell> cells = new ArrayList<>();
        for (RowTask task : tasks) {
            for (int i = 0; i < task.machines(); i++) {
                cells.add(new Cell(task, cells.size() % columns, cells.size() / columns));
            }
        }
        cells.forEach(this::addBeacons);
        // Those with the least to carry, as there is room for fewer inserters.
        IntStream.range(0, order.size()).boxed().sorted(Comparator.comparingDouble(i -> tasks.stream().mapToDouble(t -> rate(t, order.get(i))).max().orElse(0)))
                .limit(room).forEach(diving::add);
        for (int i = 0; i < order.size(); i++) {
            boolean isUpright = i < BeaconPattern.BUNDLE;
            boolean isDiving = diving.contains(i);
            layBelt(order.get(i).belt(), isUpright ? upright(i) : level(i), isUpright ? t -> isTakenBelow(t, isDiving) : t -> isTakenBeside(t, isDiving));
        }
        for (Cell cell : cells) {
            addLaboratory(cell.task(), x(cell.column()) + BeaconPattern.RING_MARGIN, y(cell.row()) + BeaconPattern.RING_MARGIN);
            for (int i = 0; i < order.size(); i++) {
                addArms(cell, order.get(i), i);
            }
        }
        for (RowTask task : tasks) {
            double share = IntStream.range(0, order.size()).mapToDouble(i -> choice(task, order.get(i), i).share()).min().orElse(1);
            stations.add(new BuildWarnings.Station(task, share, true));
        }
    }

    private int x(int column) {
        return left + column * pitch;
    }

    private int y(int row) {
        return ENTRY + row * pitch;
    }

    // --- beacons ---------------------------------------------------------------------------------

    private void addBeacons(Cell cell) {
        int size = beacons.size();
        for (int along = -size; along + size <= inside; along += size) {
            addOnce(x(cell.column()) + along, y(cell.row()) - size);
            addOnce(x(cell.column()) + along, y(cell.row()) + inside);
            addOnce(x(cell.column()) - size, y(cell.row()) + along);
            addOnce(x(cell.column()) + inside, y(cell.row()) + along);
        }
        addOnce(x(cell.column()) + inside, y(cell.row()) + inside);
        addOnce(x(cell.column()) + inside, y(cell.row()) - size);
        addOnce(x(cell.column()) - size, y(cell.row()) + inside);
    }

    private void addOnce(int x, int y) {
        if (placed.add(new Tile(x, y))) {
            addBeacon(x, y);
        }
    }

    // --- belts -----------------------------------------------------------------------------------

    /** Whether a line is on the far side of the laboratory. They change sides with every turn, as they never cross. */
    private static boolean isFar(int line, int turn) {
        boolean isFirst = line % 2 == 0;
        return (isFirst == line < BeaconPattern.BUNDLE) != (turn % 2 == 1);
    }

    /**
     * At the last tile beside the laboratory, before the belt would run into the next one.
     * One that makes room for a pole may need a tile more to come up, and has it where the next one passes below.
     */
    private int endOf(int line, int turn, int cell, boolean isForward) {
        boolean isLevel = line >= BeaconPattern.BUNDLE;
        int margin = diving.contains(line) && isForward == startsAtCorner(isFar(line, turn), isLevel) ? 1 : BeaconPattern.RING_MARGIN;
        return isForward ? cell + inside - 1 - margin : cell + margin;
    }

    private List<Tile> upright(int line) {
        List<Tile> corners = new ArrayList<>();
        corners.add(new Tile(0, LaboratoryField.HEADER * line));
        for (int column = 0; column < columns; column++) {
            boolean isDown = column % 2 == 0;
            int x = x(column) + (isFar(line, column) ? inside - 1 : 0);
            // The belt that changes from the far side to the near one takes the shorter way.
            int top = column == 0 ? LaboratoryField.HEADER * line : y(0) - TURN - (isFar(line, column) == isDown ? 1 : 0);
            int bottom = y(rows - 1) + inside - 1 + TURN + (isFar(line, column) == isDown ? 0 : 1);
            if (column + 1 == columns) {
                corners.add(new Tile(x, isDown ? top : bottom));
                corners.add(new Tile(x, isDown ? endOf(line, column, y(rows - 1), true) : endOf(line, column, y(0), false)));
            } else {
                corners.add(new Tile(x, isDown ? top : bottom));
                corners.add(new Tile(x, isDown ? bottom : top));
            }
        }
        return corners;
    }

    private List<Tile> level(int line) {
        List<Tile> corners = new ArrayList<>();
        int entry = LaboratoryField.HEADER * line;
        corners.add(new Tile(0, entry));
        for (int row = 0; row < rows; row++) {
            boolean isEast = row % 2 == 0;
            int y = y(row) + (isFar(line, row) ? inside - 1 : 0);
            int west = x(0) - TURN - (isFar(line, row) == isEast ? 1 : 0);
            int east = x(columns - 1) + inside - 1 + TURN + (isFar(line, row) == isEast ? 0 : 1);
            if (row == 0) {
                corners.add(new Tile(west, entry));
            }
            corners.add(new Tile(isEast ? west : east, y));
            corners.add(new Tile(row + 1 == rows ? isEast ? endOf(line, row, x(columns - 1), true) : endOf(line, row, x(0), false) : isEast ? east : west, y));
        }
        return corners;
    }

    /** For belts along the columns: beacons and one corner of the ring, a different one on both sides. */
    private boolean isTakenBelow(Tile tile, boolean isDiving) {
        return isTaken(tile.y() - y(0), rows, tile.x() - x(0), false, isDiving);
    }

    private boolean isTakenBeside(Tile tile, boolean isDiving) {
        // Seen across the diagonal the corners are the other two.
        return isTaken(tile.x() - x(0), columns, tile.y() - y(0), true, isDiving);
    }

    private boolean isTaken(int along, int count, int across, boolean isLevel, boolean isDiving) {
        if (along < -beacons.size() || along >= count * pitch || Math.floorMod(across, pitch) >= inside) {
            return false;
        }
        int tile = Math.floorMod(along, pitch);
        boolean isFarSide = Math.floorMod(across, pitch) == inside - 1;
        int fromCorner = startsAtCorner(isFarSide, isLevel) ? tile : inside - 1 - tile;
        return tile >= inside || along >= 0 && (fromCorner == 0 || isDiving && isHidden(fromCorner));
    }

    /** Whether the corner where a belt passes below another one is the northern or western one. */
    private static boolean startsAtCorner(boolean isFar, boolean isLevel) {
        return isFar == isLevel;
    }

    private static boolean isHidden(int fromCorner) {
        return fromCorner >= HIDDEN && fromCorner < HIDDEN + HIDDEN_LENGTH;
    }

    // --- inserters -------------------------------------------------------------------------------

    private Choice choice(RowTask task, PackLine line, int number) {
        return inserters.choose(Math.max(rate(task, line), 1e-6), 0, task.height() - (diving.contains(number) ? HIDDEN_LENGTH : 0), false);
    }

    private void addArms(Cell cell, PackLine line, int number) {
        boolean isUpright = number < BeaconPattern.BUNDLE;
        boolean isFar = isFar(number, isUpright ? cell.column() : cell.row());
        int across = isFar ? inside - 2 : 1;
        Choice choice = choice(cell.task(), line, number);
        boolean isCornerFirst = startsAtCorner(isFar, !isUpright);
        IntStream beside = IntStream.range(BeaconPattern.RING_MARGIN, inside - BeaconPattern.RING_MARGIN)
                .filter(t -> !diving.contains(number) || !isHidden(isCornerFirst ? t : inside - 1 - t));
        for (int along : beside.limit(choice.nearCount()).toArray()) {
            Tile tile = isUpright ? new Tile(x(cell.column()) + across, y(cell.row()) + along) : new Tile(x(cell.column()) + along, y(cell.row()) + across);
            Direction from = isUpright ? isFar ? Direction.EAST : Direction.WEST : isFar ? Direction.SOUTH : Direction.NORTH;
            addConsumer(PlacedEntity.small(choice.near().id(), tile, from, PlacedEntity.PLAIN));
        }
    }
}
