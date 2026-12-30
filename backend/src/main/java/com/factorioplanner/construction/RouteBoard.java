package com.factorioplanner.construction;

import com.factorioplanner.construction.PathFinder.Goal;
import com.factorioplanner.construction.PathFinder.Path;
import com.factorioplanner.construction.PathFinder.Start;
import com.factorioplanner.construction.PathFinder.Step;
import com.factorioplanner.construction.RouteJob.Leg;
import com.factorioplanner.construction.RoutingGrid.Route;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** What the search for ways of belts and pipes shares: the ground, everything laid so far and whoever still waits for a way. */
final class RouteBoard {

    private static final double PRICE_RISE = 1.5;

    final RoutingGrid grid;
    final PathFinder finder;
    final List<RouteJob> jobs = new ArrayList<>();
    final Set<RouteJob> waiting = new LinkedHashSet<>();
    /** Searches left before giving up. */
    int searches;
    private final Tile offset;
    /** Columns in which belts and pipes have to enter, by {@link BeltLine} or {@link ItemNet}. Without one any column will do. */
    private final Map<Object, Integer> entrances;

    /** @param offset where the first tile of the blocks lies on the grid */
    RouteBoard(RoutingGrid grid, Tile offset, Map<Object, Integer> entrances) {
        this.grid = grid;
        this.finder = new PathFinder(grid);
        this.offset = offset;
        this.entrances = entrances;
    }

    int at(Tile tile) {
        int x = tile.x() + offset.x();
        int y = tile.y() + offset.y();
        return x < 0 || y < 0 || x >= grid.width || y >= grid.height ? -1 : grid.tile(x, y);
    }

    boolean isFree(int tile, boolean isPipe) {
        return grid.owner[tile] == RoutingGrid.FREE && (isPipe || grid.closedToBelts[tile] == RoutingGrid.FREE);
    }

    boolean isFree(List<Step> way, int number, boolean isPipe) {
        for (Step step : way) {
            if (!isFree(step.tile(), isPipe) || !isFree(step.exit(), isPipe) || isPipe && !step.isUnderground() && grid.touchingPipe(number, step.tile()) != RoutingGrid.FREE) {
                return false;
            }
            for (int tile = step.tile(); step.isUnderground(); tile = grid.next(tile, step.leaving())) {
                if (grid.ownerBelow(isPipe, step.leaving(), tile) != RoutingGrid.FREE) {
                    return false;
                }
                if (tile == step.exit()) {
                    break;
                }
            }
        }
        return true;
    }

    void removeAll(RouteJob job) {
        List<Route> routes = job.routes().toList();
        routes.forEach(route -> {
            route.pieces.forEach(p -> grid.price[p.tile()] += PRICE_RISE);
            grid.remove(route);
        });
        job.legs.clear();
        job.forgetPipes();
    }

    /** Removes a belt with everything that branches off it or runs into it. */
    void remove(RouteJob job, Leg leg) {
        if (!job.legs.remove(leg)) {
            return;
        }
        grid.remove(leg.route);
        job.legs.stream().filter(l -> l.isConnectedTo(leg.section)).toList().forEach(l -> remove(job, l));
    }

    List<Start> edgeStarts(Object entering) {
        if (entrances.containsKey(entering)) {
            return List.of(new Start(entrances.get(entering), Direction.SOUTH, 0, null));
        }
        List<Start> starts = new ArrayList<>();
        for (int x = 0; x < grid.width; x++) {
            starts.add(new Start(x, Direction.SOUTH, 0, null));
        }
        return starts;
    }

    List<Goal> edgeGoals() {
        List<Goal> goals = new ArrayList<>();
        for (int x = 0; x < grid.width; x++) {
            goals.add(new Goal(-1 - x, Direction.SOUTH, 0, null));
        }
        return goals;
    }

    void markEdges(Route route, Path path) {
        if (path.start().origin() == null) {
            route.inputs.add(path.start().tile());
        }
        if (path.goal().target() == null) {
            route.outputs.add(path.steps().getLast().exit());
        }
    }

    void pushAway(int number, int tile) {
        push(number, tile, grid.owner[tile]);
    }

    void pushAwayBelts(int number, int tile) {
        for (int other = grid.closedToBelts[tile]; other > 0 && RoutingGrid.job(other) != number; other = grid.closedToBelts[tile]) {
            push(number, tile, other);
        }
    }

    void pushAwayBelow(int number, boolean isPipe, Step step) {
        for (int tile = step.tile(); ; tile = grid.next(tile, step.leaving())) {
            push(number, tile, grid.ownerBelow(isPipe, step.leaving(), tile));
            if (tile == step.exit()) {
                return;
            }
        }
    }

    void push(int number, int tile, int other) {
        if (other > 0 && RoutingGrid.job(other) != number) {
            grid.price[tile] += PRICE_RISE;
            RouteJob job = jobs.get(RoutingGrid.job(other) - 1);
            if (job.fluid != null) {
                grid.remove(job.pipes);
                job.forgetPipes();
            } else {
                job.legs.stream().filter(l -> l.route.owner == other).findFirst().ifPresent(l -> remove(job, l));
            }
            waiting.add(job);
        }
    }

    Tile place(int tile) {
        Tile place = grid.place(tile);
        return new Tile(place.x() - offset.x(), place.y() - offset.y());
    }
}
