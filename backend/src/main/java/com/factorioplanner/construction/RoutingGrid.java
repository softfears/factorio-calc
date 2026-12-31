package com.factorioplanner.construction;

import com.factorioplanner.logistics.Belt;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Who uses which tile while belts and pipes look for their way. Blocks never move. Tiles are numbered row by row.
 * Everything that belongs together, such as all belts of an item, has a job number from 1. An owner is a job and one
 * of its routes, so that a route can move without the others.
 */
final class RoutingGrid {

    static final int FREE = 0;
    static final int BLOCK = -1;
    private static final int ROUTE_BITS = 16;
    /** A pipe that opens to all four sides. */
    private static final int ALL_SIDES = 15;

    /** What lies on one tile. */
    enum Kind {
        BELT, BELT_ENTRANCE, BELT_EXIT, PIPE, UNDERGROUND_PIPE
    }

    /**
     * @param direction where a belt moves; where an underground pipe opens
     */
    record Piece(int tile, Kind kind, Direction direction, Belt belt) {
    }

    private record Span(int[] tiles, int[] owners) {
    }

    /** Everything that one route has put on the grid. */
    static final class Route {
        final int owner;
        final List<Piece> pieces = new ArrayList<>();
        private final List<Span> spans = new ArrayList<>();
        private final List<Integer> closed = new ArrayList<>();
        /** Tiles where the route enters or leaves the blueprint. */
        final List<Integer> inputs = new ArrayList<>();
        final List<Integer> outputs = new ArrayList<>();
        /** Second tiles of the splitters that connect it to other routes. */
        private final List<Integer> beside = new ArrayList<>();

        Route(int job, int number) {
            owner = job << ROUTE_BITS | number;
        }
    }

    static int job(int owner) {
        return owner >> ROUTE_BITS;
    }

    static int number(int owner) {
        return owner & (1 << ROUTE_BITS) - 1;
    }

    final int width;
    final int height;
    final int[] owner;
    /** Extra cost of tiles that many routes wanted, or that somebody will need. */
    final double[] price;
    /** Tiles where a belt would take items out of a splitter. */
    final int[] closedToBelts;
    private final Map<Integer, List<Integer>> closers = new HashMap<>();
    private final int[] pipeOwner;
    private final int[] pipeOpenings;
    /** Tiles where a pipe would join a machine. */
    private final boolean[] closedToPipes;
    private final int[] beltsBelowRow;
    private final int[] beltsBelowColumn;
    private final int[] pipesBelowRow;
    private final int[] pipesBelowColumn;

    RoutingGrid(int width, int height) {
        this.width = width;
        this.height = height;
        int size = width * height;
        owner = new int[size];
        price = new double[size];
        closedToBelts = new int[size];
        pipeOwner = new int[size];
        pipeOpenings = new int[size];
        closedToPipes = new boolean[size];
        beltsBelowRow = new int[size];
        beltsBelowColumn = new int[size];
        pipesBelowRow = new int[size];
        pipesBelowColumn = new int[size];
    }

    int tile(int x, int y) {
        return y * width + x;
    }

    Tile place(int tile) {
        return new Tile(tile % width, tile / width);
    }

    /** @return -1 beyond the edge */
    int next(int tile, Direction direction) {
        int x = tile % width + direction.dx;
        int y = tile / width + direction.dy;
        return x < 0 || y < 0 || x >= width || y >= height ? -1 : tile(x, y);
    }

    private int[] below(boolean isPipe, Direction direction) {
        if (direction.dx != 0) {
            return isPipe ? pipesBelowRow : beltsBelowRow;
        }
        return isPipe ? pipesBelowColumn : beltsBelowColumn;
    }

    /** @return owner of an underground belt or pipe that would mix with one in this direction */
    int ownerBelow(boolean isPipe, Direction direction, int tile) {
        return below(isPipe, direction)[tile];
    }

    /** Protect underground lines in geometry which was built before this router. */
    void blockUnderground(int tile, boolean isPipe, Direction direction) {
        below(isPipe, direction)[tile] = BLOCK;
    }

    // --- blocks ----------------------------------------------------------------------------------

    /** @param offset tile of the grid where the site has its origin */
    void add(Block block, Tile offset) {
        if (block.isEmpty()) {
            block.ground().moved(offset.x(), offset.y()).tiles().forEach(t -> owner[tile(t.x(), t.y())] = BLOCK);
        }
        for (PlacedEntity entity : block.entities) {
            for (Tile tile : entity.tiles()) {
                owner[at(block, tile, offset)] = BLOCK;
            }
            // Others must not join the pipe right beside a machine.
            if (entity.name().equals(BuildingSite.PIPE)) {
                int tile = at(block, new Tile(entity.left(), entity.top()), offset);
                pipeOwner[tile] = BLOCK;
                pipeOpenings[tile] = ALL_SIDES;
            }
        }
        for (Block.Lane lane : block.lanes) {
            for (Tile tile = lane.start(); ; tile = tile.next(lane.direction())) {
                int number = tile(tile.x() + offset.x(), tile.y() + offset.y());
                owner[number] = BLOCK;
                closedToBelts[number] = BLOCK;
                if (tile.equals(lane.end())) {
                    break;
                }
            }
            if (!lane.line.isOutput()) {
                // The belt ends here, but it would push its items onto any other belt in front of it.
                Tile behind = lane.end().next(lane.direction());
                closedToBelts[tile(behind.x() + offset.x(), behind.y() + offset.y())] = BLOCK;
            }
        }
        for (Tile tile : block.connections) {
            closedToPipes[at(block, tile, offset)] = true;
        }
        PlacedEntity entrance = null;
        for (PlacedEntity entity : block.entities) {
            if (!entity.name().equals(BuildingSite.UNDERGROUND_PIPE)) {
                continue;
            }
            if (entrance != null) {
                int column = entity.left();
                for (int row = Math.min(entity.top(), entrance.top()); row <= Math.max(entity.top(), entrance.top()); row++) {
                    pipesBelowColumn[at(block, new Tile(column, row), offset)] = BLOCK;
                }
            }
            entrance = entrance == null ? entity : null;
        }
    }

    private int at(Block block, Tile tile, Tile offset) {
        return tile(block.left + tile.x() + offset.x(), block.top + tile.y() + offset.y());
    }

    /** Lets the pipe along a block belong to a job, so that others keep their distance. */
    void addTrunk(int tile, int job) {
        pipeOwner[tile] = job << ROUTE_BITS;
        pipeOpenings[tile] = ALL_SIDES;
    }

    // --- routes ----------------------------------------------------------------------------------

    void put(Route route, Piece piece) {
        route.pieces.add(piece);
        owner[piece.tile()] = route.owner;
        if (piece.kind() == Kind.PIPE || piece.kind() == Kind.UNDERGROUND_PIPE) {
            pipeOwner[piece.tile()] = route.owner;
            pipeOpenings[piece.tile()] = piece.kind() == Kind.PIPE ? ALL_SIDES : 1 << piece.direction().ordinal();
        }
    }

    /** Takes the tile beside a belt for the splitter that connects this route to it. */
    void split(Route route, int beside) {
        owner[beside] = route.owner;
        route.beside.add(beside);
    }

    /** Several routes may close the same tile. It stays closed until the last of them has gone. */
    void close(Route route, int tile) {
        if (closedToBelts[tile] != BLOCK) {
            closedToBelts[tile] = route.owner;
            route.closed.add(tile);
            closers.computeIfAbsent(tile, t -> new ArrayList<>()).add(route.owner);
        }
    }

    private void open(Route route, int tile) {
        List<Integer> owners = closers.get(tile);
        owners.remove((Integer) route.owner);
        closedToBelts[tile] = owners.isEmpty() ? FREE : owners.getLast();
    }

    void dig(Route route, boolean isPipe, Direction direction, int from, int to) {
        int[] owners = below(isPipe, direction);
        List<Integer> tiles = new ArrayList<>();
        for (int tile = from; ; tile = next(tile, direction)) {
            owners[tile] = route.owner;
            tiles.add(tile);
            if (tile == to) {
                break;
            }
        }
        route.spans.add(new Span(tiles.stream().mapToInt(Integer::intValue).toArray(), owners));
    }

    void remove(Route route) {
        for (Piece piece : route.pieces) {
            owner[piece.tile()] = FREE;
            pipeOwner[piece.tile()] = FREE;
            pipeOpenings[piece.tile()] = 0;
        }
        route.beside.forEach(t -> owner[t] = FREE);
        route.spans.forEach(s -> Arrays.stream(s.tiles()).forEach(t -> s.owners()[t] = FREE));
        route.closed.forEach(t -> open(route, t));
    }

    /**
     * @param sides openings of the pipe to be placed
     * @return owner of a pipe that would touch it: {@link #FREE} for nobody, {@link #BLOCK} when it can never lie here
     */
    int touching(int job, int tile, int sides) {
        if (closedToPipes[tile] && sides == ALL_SIDES) {
            return BLOCK;
        }
        for (Direction direction : Direction.values()) {
            int beside = next(tile, direction);
            if (beside >= 0 && (sides >> direction.ordinal() & 1) != 0 && pipeOwner[beside] != FREE && job(pipeOwner[beside]) != job
                    && (pipeOpenings[beside] >> direction.opposite().ordinal() & 1) != 0) {
                return owner[beside] == BLOCK ? BLOCK : pipeOwner[beside];
            }
        }
        return FREE;
    }

    int touchingPipe(int job, int tile) {
        return touching(job, tile, ALL_SIDES);
    }
}
