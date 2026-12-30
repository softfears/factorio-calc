package com.factorioplanner.construction;

import com.factorioplanner.construction.PathFinder.Goal;
import com.factorioplanner.construction.PathFinder.Path;
import com.factorioplanner.construction.PathFinder.Start;
import com.factorioplanner.construction.PathFinder.Step;
import com.factorioplanner.construction.RoutingGrid.Kind;
import com.factorioplanner.construction.RoutingGrid.Piece;
import com.factorioplanner.construction.RoutingGrid.Route;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Joins everything that uses one fluid with a single net of pipes. */
final class PipeRouter {

    private final RouteBoard board;
    private final RoutingGrid grid;
    private final List<Block> blocks;
    private final int pipeReach;

    PipeRouter(RouteBoard board, List<Block> blocks, int pipeReach) {
        this.board = board;
        this.grid = board.grid;
        this.blocks = blocks;
        this.pipeReach = pipeReach;
    }

    List<Block.Trunk> trunks(ItemNet net) {
        return blocks.stream().flatMap(b -> b.trunks.stream()).filter(t -> BlockPlacer.belongs(net, t)).toList();
    }

    List<Integer> tiles(Block.Trunk trunk) {
        List<Integer> tiles = new ArrayList<>();
        for (int column = trunk.west(); column <= trunk.east(); column++) {
            tiles.add(board.at(new Tile(trunk.block().left + column, trunk.block().top + trunk.row())));
        }
        return tiles;
    }

    boolean connect(RouteJob job) {
        int number = job.number;
        Route route = new Route(number, 0);
        job.forgetPipes();
        job.pipes = route;
        ItemNet net = job.fluid;
        List<List<Integer>> open = new ArrayList<>();
        trunks(net).forEach(t -> open.add(tiles(t)));
        if (open.isEmpty()) {
            return passThrough(job);
        }
        List<Integer> joined = new ArrayList<>(open.removeFirst());
        boolean isSupplied = net.isSupplied;
        boolean isDelivered = net.isDelivered;
        while (!open.isEmpty() || isSupplied || isDelivered) {
            List<Goal> goals = new ArrayList<>();
            for (List<Integer> trunk : open) {
                for (int tile : trunk) {
                    for (Direction heading : Direction.values()) {
                        goals.add(new Goal(tile, heading, 0, trunk));
                    }
                }
            }
            boolean isInput = open.isEmpty() && isSupplied;
            if (open.isEmpty()) {
                if (isSupplied) {
                    for (int tile : joined) {
                        for (Direction heading : Direction.values()) {
                            goals.add(new Goal(tile, heading, 0, joined));
                        }
                    }
                } else {
                    goals.addAll(board.edgeGoals());
                }
            }
            board.searches--;
            Path path = board.finder.find(number, true, pipeReach, isInput ? board.edgeStarts(net) : pipeStarts(joined), goals);
            if (path == null || !isClear(route, path)) {
                return false;
            }
            lay(number, route, path, joined);
            job.pipePaths.add(path);
            if (path.goal().target() instanceof List<?> reached && reached != joined) {
                List<Integer> trunk = open.stream().filter(t -> t == reached).findFirst().orElseThrow();
                joined.addAll(trunk);
                open.removeIf(t -> t == reached);
            } else if (isInput) {
                isSupplied = false;
            } else {
                isDelivered = false;
            }
        }
        return true;
    }

    /** Leads a fluid that no machine here uses from one edge to the other. */
    private boolean passThrough(RouteJob job) {
        board.searches--;
        Path path = board.finder.find(job.number, true, pipeReach, board.edgeStarts(job.fluid), board.edgeGoals());
        if (path == null || !isClear(job.pipes, path)) {
            return false;
        }
        lay(job.number, job.pipes, path, new ArrayList<>());
        job.pipePaths.add(path);
        return true;
    }

    /** The search does not remember its own way, so a pipe can come back to a tile where it already goes underground. */
    private static boolean isClear(Route route, Path path) {
        Set<Integer> used = new HashSet<>();
        route.pieces.forEach(p -> used.add(p.tile()));
        return path.steps().stream().allMatch(s -> used.add(s.tile()) && (!s.isUnderground() || used.add(s.exit())));
    }

    private List<Start> pipeStarts(List<Integer> joined) {
        List<Start> starts = new ArrayList<>();
        for (int tile : joined) {
            for (Direction direction : Direction.values()) {
                int first = grid.next(tile, direction);
                if (first >= 0) {
                    starts.add(new Start(first, direction, 0, joined));
                }
            }
        }
        return starts;
    }

    void lay(int number, Route route, Path path, List<Integer> joined) {
        for (Step step : path.steps()) {
            board.pushAway(number, step.tile());
            if (step.isUnderground()) {
                board.pushAway(number, step.exit());
                board.pushAwayBelow(number, true, step);
                grid.put(route, new Piece(step.tile(), Kind.UNDERGROUND_PIPE, step.leaving().opposite(), null));
                grid.put(route, new Piece(step.exit(), Kind.UNDERGROUND_PIPE, step.leaving(), null));
                grid.dig(route, true, step.leaving(), step.tile(), step.exit());
            } else {
                for (int other = grid.touchingPipe(number, step.tile()); other > 0; other = grid.touchingPipe(number, step.tile())) {
                    board.push(number, step.tile(), other);
                }
                grid.put(route, new Piece(step.tile(), Kind.PIPE, Direction.NORTH, null));
                joined.add(step.tile());
            }
        }
        board.markEdges(route, path);
    }
}
