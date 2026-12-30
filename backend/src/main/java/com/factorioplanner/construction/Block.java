package com.factorioplanner.construction;

import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.construction.PlacedEntity.InserterFilter;
import com.factorioplanner.construction.PlacedEntity.MachineWork;
import com.factorioplanner.machine.FluidPort;
import com.factorioplanner.machine.Machine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * Machines of one recipe with their inserters and poles, packed as tightly as they go. Belts along the block are open
 * at both ends until something decides which way they run.
 */
final class Block {

    private static final int PUMP_BLOCK_WIDTH = 4;

    /** A set of belts whose directions depend on each other. */
    static final class Flow {
        boolean isReversed;
        /** Another belt relies on the lane that the inserters of this one fill. */
        boolean isFixed;
    }

    /** A belt along the block. Columns count from the left edge of the block. */
    static final class Lane {
        final Block block;
        final BlockDesign.Line line;
        final int west;
        final int east;
        final RowTask task;
        /** Machines beside the belt. */
        final int machines;
        Flow flow;
        boolean isOpposite;

        Lane(Block block, BlockDesign.Line line, RowTask task, int west, int east, int machines) {
            this.block = block;
            this.line = line;
            this.task = task;
            this.west = west;
            this.east = east;
            this.machines = machines;
        }

        boolean movesEast() {
            return flow.isReversed == isOpposite;
        }

        Direction direction() {
            return movesEast() ? Direction.EAST : Direction.WEST;
        }

        void moveEast(boolean isEast) {
            if (movesEast() != isEast) {
                flow.isReversed = !flow.isReversed;
            }
        }

        double plannedRate(String item) {
            return task.plannedRate(item, line.isOutput()) * machines;
        }

        /** Two items meet just outside the block, where both sides of the belt are free. */
        Tile start() {
            int column = line.isShared() ? movesEast() ? -reachOut() : block.width - 1 + reachOut() : movesEast() ? west : east;
            return new Tile(block.left + column, block.top + line.row());
        }

        /** Columns outside the block that a belt with two items needs. A belt beside it that ends there takes one of them. */
        private int reachOut() {
            return block.lanes.stream().anyMatch(l -> Math.abs(l.line.row() - line.row()) == 1 && !l.line.isOutput()
                    && l.movesEast() != movesEast() && (movesEast() ? l.west == 0 : l.east == block.width - 1)) ? 2 : 1;
        }

        Tile end() {
            return new Tile(block.left + (movesEast() ? east : west), block.top + line.row());
        }
    }

    /** A pipe that lies along the block. */
    record Trunk(Block block, RowTask task, String fluid, boolean isOutput, int row, int west, int east) {
    }

    final List<Lane> lanes = new ArrayList<>();
    final List<Trunk> trunks = new ArrayList<>();
    final int height;
    int width;
    int left;
    int top;

    private final List<Shelf> shelves;
    private final List<BlockDesign.Line> lines;
    final List<PlacedEntity> entities = new ArrayList<>();
    /** Tiles beside pipe connections, where a pipe would join the machine. */
    final Set<Tile> connections = new HashSet<>();
    private final Set<String> electricMachines = new HashSet<>();

    private Block(List<Shelf> shelves, List<BlockDesign.Line> lines, List<BlockDesign.Pipe> pipes, int height) {
        this.shelves = shelves;
        this.lines = lines;
        this.height = height;
        shelves.forEach(this::addMachines);
        if (!pipes.isEmpty()) {
            addPipes(shelves.getFirst(), pipes);
        }
        this.width = entities.stream().mapToInt(e -> e.left() + e.width()).max().orElseThrow();
        lines.forEach(l -> addLane(l, shelves));
        joinFlows();
    }

    private Block(int size, int left, int top) {
        this.shelves = List.of();
        this.lines = List.of();
        this.height = size;
        this.width = size;
        this.left = left;
        this.top = top;
    }

    /** A square where nothing gets built for now. */
    static Block empty(int size, int left, int top) {
        return new Block(size, left, top);
    }

    /**
     * A pump with a pole and a pipe at each end.
     *
     * @param task only stands for the pump in the nets of both pipes
     */
    static Block pump(RowTask task, String fluid, Pole pole) {
        Block block = new Block(1 + pole.size(), 0, 0);
        block.width = PUMP_BLOCK_WIDTH;
        block.electricMachines.add(BuildingSite.PUMP);
        block.entities.add(new PlacedEntity(BuildingSite.PUMP, 1, 0, 2, 1, Direction.EAST, PlacedEntity.PLAIN));
        for (boolean isOutput : new boolean[]{false, true}) {
            int column = isOutput ? PUMP_BLOCK_WIDTH - 1 : 0;
            block.entities.add(PlacedEntity.small(BuildingSite.PIPE, new Tile(column, 0), Direction.NORTH, PlacedEntity.PLAIN));
            block.trunks.add(new Trunk(block, task, fluid, isOutput, 0, column, column));
        }
        if (!block.addPoles(pole, 0)) {
            throw new IllegalStateException("No room for a pole beside a pump");
        }
        return block;
    }

    boolean isEmpty() {
        return entities.isEmpty();
    }

    /** @param machines number of machines, in one or two rows as the design says */
    static Block of(BlockDesign design, int machines, Pole pole) {
        for (int gap = 0; gap >= 0; gap = gap == 0 ? Math.max(1, (int) (2 * pole.supplyDistance() / design.task().width())) : gap == 1 ? -1 : gap - 1) {
            Block block = new Block(shelves(design, machines, gap, pole.size()), design.lines(), design.fluids(), design.height());
            if (gap == 0 && block.addPoles(pole, 0) || block.addPoles(pole, pole.size())) {
                return block;
            }
        }
        throw new InvalidRequestException("Wybrane słupy nie sięgają wszędzie przy recepturze: " + design.task().process().recipe().name()
                + ". Wybierz słupy o większym zasięgu.", List.of());
    }

    /** @return {@code null} without room for poles */
    static Block of(List<Shelf> shelves, List<BlockDesign.Line> lines, Pole pole) {
        int height = Math.max(lines.stream().mapToInt(BlockDesign.Line::row).max().orElse(0) + 1,
                shelves.stream().mapToInt(s -> s.top() + s.task().height()).max().orElseThrow());
        Block block = new Block(shelves, lines, List.of(), height);
        return block.addPoles(pole, 0) || block.addPoles(pole, pole.size()) ? block : null;
    }

    /**
     * @param gap      machines between free columns for poles; 0 without such columns
     * @param gapWidth width of these columns
     */
    private static List<Shelf> shelves(BlockDesign design, int machines, int gap, int gapWidth) {
        RowTask task = design.task();
        boolean besideWest = design.fluids().stream().anyMatch(f -> f.fluid().isBeside() && f.fluid().column(task.width()) < 0);
        boolean besideEast = design.fluids().stream().anyMatch(f -> f.fluid().isBeside() && f.fluid().column(task.width()) >= task.width());
        int perRow = (machines + design.rows().size() - 1) / design.rows().size();
        List<Integer> columns = new ArrayList<>();
        int next = 0;
        for (int i = 0; i < perRow; i++) {
            next += (besideWest ? 1 : 0) + (gap == 1 || gap > 0 && i > 0 && i % gap == 0 ? gapWidth : 0);
            columns.add(next);
            next += task.width() + (besideEast ? 1 : 0);
        }
        List<Shelf> shelves = new ArrayList<>();
        int left = machines;
        for (BlockDesign.Row row : design.rows()) {
            int count = Math.min(left, perRow);
            shelves.add(new Shelf(task, design.quarterTurns(), row.top(), design.share(), columns.subList(0, count).stream().map(c -> new Shelf.Stand(c, row.arms())).toList()));
            left -= count;
        }
        return shelves;
    }

    private void addMachines(Shelf shelf) {
        RowTask task = shelf.task();
        Machine machine = task.machine();
        // The game leaves the choice of the recipe to furnaces: they take it from what is put into them.
        boolean choosesItself = machine.categories().contains("smelting");
        if (machine.energy().fuelCategories().isEmpty()) {
            electricMachines.add(machine.id());
        }
        MachineWork work = new MachineWork(task.process().recipe().id(), choosesItself, task.process().performance().setup());
        for (Shelf.Stand stand : shelf.stands()) {
            entities.add(new PlacedEntity(machine.id(), stand.column(), shelf.top(), task.width(), task.height(),
                    Direction.NORTH.turned(shelf.quarterTurns()), work));
            for (BlockDesign.Arm arm : stand.arms()) {
                RowInserter inserter = arm.inserter();
                // The game's direction of an inserter points to where it picks up.
                Direction pickup = inserter.isOutput() ? inserter.side().outwards.opposite() : inserter.side().outwards;
                entities.add(PlacedEntity.small(inserter.inserter().id(), new Tile(stand.column() + inserter.offset(), arm.row()), pickup,
                        inserter.filterId() == null ? PlacedEntity.PLAIN : new InserterFilter(List.of(inserter.filterId()))));
            }
            if (!task.fluids().isEmpty()) {
                addConnections(shelf, stand.column());
            }
        }
    }

    private void addConnections(Shelf shelf, int column) {
        RowTask task = shelf.task();
        List<FluidPort> ports = new ArrayList<>(task.machine().fluidInputs());
        ports.addAll(task.machine().fluidOutputs());
        for (FluidPort port : ports) {
            FluidPort turned = port.turned(shelf.quarterTurns(), task.width());
            connections.add(switch (turned.side()) {
                case NORTH -> new Tile(column + turned.offset(), shelf.top() - 1);
                case SOUTH -> new Tile(column + turned.offset(), shelf.top() + task.height());
                case WEST -> new Tile(column - 1, shelf.top() + turned.offset());
                case EAST -> new Tile(column + task.width(), shelf.top() + turned.offset());
            });
        }
    }

    private void addPipes(Shelf shelf, List<BlockDesign.Pipe> pipes) {
        RowTask task = shelf.task();
        List<Integer> columns = shelf.stands().stream().map(Shelf.Stand::column).toList();
        for (BlockDesign.Pipe pipe : pipes) {
            int offset = pipe.fluid().column(task.width());
            for (int column : columns) {
                if (pipe.touchesMachines()) {
                    continue;
                }
                int start = pipe.startRow();
                if (pipe.fluid().isBeside()) {
                    int port = shelf.top() + pipe.fluid().port().offset();
                    entities.add(PlacedEntity.small(BuildingSite.PIPE, new Tile(column + offset, port), Direction.NORTH, PlacedEntity.PLAIN));
                    start = port + pipe.fluid().side().outwards.dy;
                }
                Direction outwards = pipe.fluid().side().outwards;
                entities.add(PlacedEntity.small(BuildingSite.UNDERGROUND_PIPE, new Tile(column + offset, start), outwards.opposite(), PlacedEntity.PLAIN));
                entities.add(PlacedEntity.small(BuildingSite.UNDERGROUND_PIPE, new Tile(column + offset, pipe.exitRow()), outwards, PlacedEntity.PLAIN));
            }
            int west = columns.getFirst() + offset;
            int east = columns.getLast() + offset;
            for (int column = west; column <= east; column++) {
                entities.add(PlacedEntity.small(BuildingSite.PIPE, new Tile(column, pipe.trunkRow()), Direction.NORTH, PlacedEntity.PLAIN));
            }
            trunks.add(new Trunk(this, task, pipe.fluid().fluid(), pipe.fluid().isOutput(), pipe.trunkRow(), west, east));
        }
    }

    /**
     * Fewest poles that power everything, on tiles that nothing else needs.
     *
     * @param extra free columns to the right of the block that poles may use
     * @return whether it worked; if not, nothing has changed
     */
    private boolean addPoles(Pole pole, int extra) {
        Set<Tile> taken = new HashSet<>(connections);
        entities.forEach(e -> taken.addAll(e.tiles()));
        for (BlockDesign.Line line : lines) {
            IntStream.range(0, width + extra).forEach(column -> taken.add(new Tile(column, line.row())));
        }
        List<Tile> free = new ArrayList<>();
        for (int row = 0; row + pole.size() <= height; row++) {
            for (int column = 0; column + pole.size() <= width + extra; column++) {
                Tile tile = new Tile(column, row);
                if (pole.at(tile).tiles().stream().noneMatch(taken::contains)) {
                    free.add(tile);
                }
            }
        }
        List<PlacedEntity> poles = new ArrayList<>();
        List<PlacedEntity> dark = new ArrayList<>(entities.stream().filter(this::needsPower).toList());
        while (!dark.isEmpty()) {
            Tile best = free.stream().max(Comparator.comparingLong((Tile t) -> dark.stream().filter(e -> pole.powers(t, e)).count())
                    .thenComparingInt(t -> -t.x())).orElse(null);
            if (best == null || dark.stream().noneMatch(e -> pole.powers(best, e))) {
                return false;
            }
            PlacedEntity placed = pole.at(best);
            poles.add(placed);
            free.removeIf(t -> pole.at(t).tiles().stream().anyMatch(placed.tiles()::contains));
            dark.removeIf(e -> pole.powers(best, e));
        }
        entities.addAll(poles);
        width = Math.max(width, poles.stream().mapToInt(p -> p.left() + p.width()).max().orElse(0));
        return true;
    }

    private boolean needsPower(PlacedEntity entity) {
        return entity.name().endsWith("inserter") || electricMachines.contains(entity.name());
    }

    private void addLane(BlockDesign.Line line, List<Shelf> shelves) {
        int west = Integer.MAX_VALUE;
        int east = Integer.MIN_VALUE;
        int served = 0;
        RowTask task = null;
        for (Shelf shelf : shelves) {
            for (Shelf.Stand stand : shelf.stands()) {
                List<Integer> beside = stand.arms().stream().filter(a -> a.reachedRow() == line.row())
                        .map(a -> stand.column() + a.inserter().offset()).toList();
                for (int column : beside) {
                    west = Math.min(west, column);
                    east = Math.max(east, column);
                    task = shelf.task();
                }
                served += beside.isEmpty() ? 0 : 1;
            }
        }
        if (served > 0) {
            lanes.add(new Lane(this, line, task, west, east, served));
        }
    }

    /** Where two items meet, the belt next to it has to come from the other end. */
    private void joinFlows() {
        for (Lane lane : lanes) {
            Lane neighbour = lanes.stream().filter(l -> l.flow != null && Math.abs(l.line.row() - lane.line.row()) == 1
                    && (l.line.isShared() || lane.line.isShared())).findFirst().orElse(null);
            lane.flow = neighbour == null ? new Flow() : neighbour.flow;
            // An output has to leave where the other belt ends, so both move the same way.
            lane.isOpposite = neighbour != null && neighbour.isOpposite == (neighbour.line.isOutput() != lane.line.isOutput());
        }
    }

    /** Free columns needed beside the block, where two items meet. */
    int paddingWest() {
        return lanes.stream().filter(l -> l.line.isShared() && l.movesEast()).mapToInt(Lane::reachOut).max().orElse(0);
    }

    int paddingEast() {
        return lanes.stream().filter(l -> l.line.isShared() && !l.movesEast()).mapToInt(Lane::reachOut).max().orElse(0);
    }

    /** The block with the columns beside it that its belts need. */
    Area ground() {
        return new Area(left - paddingWest(), top, paddingWest() + width + paddingEast(), height);
    }

    /** How well the machines are served, by task. */
    List<BuildWarnings.Station> stations() {
        return shelves.stream().map(shelf -> {
            RowTask task = shelf.task();
            double share = shelf.share();
            for (Lane lane : lanes) {
                if (lane.task == task) {
                    for (String item : lane.line.items()) {
                        share = Math.min(share, lane.line.itemLimit() / (task.fullRate(item, lane.line.isOutput()) * lane.machines));
                    }
                }
            }
            return new BuildWarnings.Station(task, share);
        }).toList();
    }

    void build(BuildingSite site) {
        for (PlacedEntity e : entities) {
            site.add(new PlacedEntity(e.name(), left + e.left(), top + e.top(), e.width(), e.height(), e.direction(), e.details()));
        }
        for (Lane lane : lanes) {
            Tile end = lane.end();
            for (Tile tile = lane.start(); ; tile = tile.next(lane.direction())) {
                site.beltTile(lane.line.belt(), tile, lane.direction());
                if (tile.equals(end)) {
                    break;
                }
            }
        }
    }
}
