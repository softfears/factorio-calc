package com.factorioplanner.construction;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Finds the cheapest way for a belt or a pipe. A state is a tile about to be used and the direction from which the
 * way enters it. Tiles of other routes can be used at a price; those routes then have to move.
 */
final class PathFinder {

    private static final double IMPOSSIBLE = Double.POSITIVE_INFINITY;
    private static final double TURN = 0.15;
    private static final double DIVE = 1.5;
    private static final Direction[] DIRECTIONS = Direction.values();

    /** @param tile first tile of the way */
    record Start(int tile, Direction heading, double cost, Object origin) {
    }

    /** The way ends when it would enter this tile in this direction. A tile beyond the southern edge is {@code -1 - column}. */
    record Goal(int tile, Direction heading, double cost, Object target) {
    }

    /** @param exit last tile of an underground section, or the same tile on the surface */
    record Step(int tile, int exit, Direction entering, Direction leaving) {

        boolean isUnderground() {
            return tile != exit;
        }
    }

    record Path(Start start, Goal goal, List<Step> steps) {
    }

    private final RoutingGrid grid;
    private final StateQueue queue;
    private final double[] best;
    /** States whose cost was set, to forget them quickly. */
    private int[] touched = new int[1024];
    private int touchedCount;
    private final int[] previous;
    private final int[] exits;
    private final Start[] starts;
    private final Goal[] goals;
    private final boolean[] isForbidden;
    private final List<Integer> forbidden = new ArrayList<>();
    private double conflictCost;

    PathFinder(RoutingGrid grid) {
        this.grid = grid;
        // One more row stands for the southern edge.
        int states = (grid.width * (grid.height + 1)) * 4;
        queue = new StateQueue(states);
        best = new double[states];
        Arrays.fill(best, IMPOSSIBLE);
        isForbidden = new boolean[grid.width * grid.height];
        previous = new int[states];
        exits = new int[states];
        starts = new Start[states];
        goals = new Goal[states];
    }

    /** Nothing may be put on this tile until {@link #allowAll}. */
    void forbid(int tile) {
        forbidden.add(tile);
        isForbidden[tile] = true;
    }

    void allowAll() {
        forbidden.forEach(t -> isForbidden[t] = false);
        forbidden.clear();
    }

    void setConflictCost(double conflictCost) {
        this.conflictCost = conflictCost;
    }

    /** @param reach tiles from an underground entrance to its farthest exit */
    Path find(int job, boolean isPipe, int reach, List<Start> from, List<Goal> to) {
        if (from.isEmpty() || to.isEmpty()) {
            return null;
        }
        for (int i = 0; i < touchedCount; i++) {
            best[touched[i]] = IMPOSSIBLE;
        }
        touchedCount = 0;
        int[] goalStates = new int[to.size()];
        int goalCount = 0;
        int minX = Integer.MAX_VALUE;
        int maxX = 0;
        int minY = Integer.MAX_VALUE;
        int maxY = 0;
        for (Goal goal : to) {
            int tile = goal.tile() < 0 ? grid.height * grid.width - 1 - goal.tile() : goal.tile();
            int state = tile * 4 + goal.heading().ordinal();
            if (goals[state] == null || goal.cost() < goals[state].cost()) {
                goals[state] = goal;
            }
            goalStates[goalCount++] = state;
            minX = Math.min(minX, tile % grid.width);
            maxX = Math.max(maxX, tile % grid.width);
            minY = Math.min(minY, tile / grid.width);
            maxY = Math.max(maxY, tile / grid.width);
        }
        int[] box = {minX, maxX, minY, maxY};
        queue.clear();
        for (Start start : from) {
            int state = start.tile() * 4 + start.heading().ordinal();
            if (start.cost() < best[state]) {
                touch(state);
                best[state] = start.cost();
                previous[state] = -1;
                starts[state] = start;
                queue.addOrDecrease(state, start.cost() + distance(start.tile() % grid.width, start.tile() / grid.width, box));
            }
        }
        Path found = null;
        Goal reached = null;
        double reachedCost = IMPOSSIBLE;
        int reachedState = -1;
        while (!queue.isEmpty()) {
            if (queue.estimate() >= reachedCost) {
                break;
            }
            int state = queue.state();
            double spent = best[state];
            queue.removeFirst();
            if (goals[state] != null && previous[state] != -1) {
                double cost = spent + goals[state].cost();
                if (cost < reachedCost) {
                    reachedCost = cost;
                    reached = goals[state];
                    reachedState = state;
                }
            }
            int tile = state / 4;
            if (tile >= grid.width * grid.height) {
                continue;
            }
            Direction heading = DIRECTIONS[state % 4];
            double cost = cost(job, isPipe, tile);
            if (cost == IMPOSSIBLE) {
                continue;
            }
            int x = tile % grid.width;
            int y = tile / grid.width;
            double onSurface = isPipe ? cost + pipeCost(job, tile) : cost;
            if (onSurface < IMPOSSIBLE) {
                for (int turn = -1; turn <= 1; turn++) {
                    Direction leaving = heading.turned(turn);
                    enter(box, x + leaving.dx, y + leaving.dy, leaving, state, tile, spent + onSurface + (turn == 0 ? 0 : TURN));
                }
            }
            dive(box, job, isPipe, reach, state, x, y, heading, spent + cost);
        }
        if (reached != null) {
            found = trace(reachedState, reached);
        }
        for (int state : goalStates) {
            goals[state] = null;
        }
        return found;
    }

    private void dive(int[] box, int job, boolean isPipe, int reach, int state, int x, int y, Direction heading, double cost) {
        int exit = state / 4;
        double crossed = below(job, isPipe, heading, exit);
        int stride = heading.dy * grid.width + heading.dx;
        for (int length = 1; length <= reach && crossed < IMPOSSIBLE; length++) {
            x += heading.dx;
            y += heading.dy;
            if (x < 0 || y < 0 || x >= grid.width || y >= grid.height) {
                return;
            }
            exit += stride;
            crossed += below(job, isPipe, heading, exit);
            if (length > 1) {
                double last = cost(job, isPipe, exit);
                if (last < IMPOSSIBLE) {
                    enter(box, x + heading.dx, y + heading.dy, heading, state, exit, cost + crossed + last + length - 1 + DIVE);
                }
            }
        }
    }

    private void enter(int[] box, int x, int y, Direction leaving, int state, int exit, double cost) {
        if (x < 0 || y < 0 || x >= grid.width || y > grid.height || y == grid.height && leaving != Direction.SOUTH) {
            return;
        }
        int tile = y * grid.width + x;
        int next = tile * 4 + leaving.ordinal();
        if (cost < best[next] - 1e-9) {
            // The route may end at a blocked tile without building on it.
            if (goals[next] == null && (y == grid.height || grid.owner[tile] == RoutingGrid.BLOCK || isForbidden[tile])) {
                return;
            }
            touch(next);
            best[next] = cost;
            previous[next] = state;
            exits[next] = exit;
            queue.addOrDecrease(next, cost + distance(x, y, box));
        }
    }

    private void touch(int state) {
        if (best[state] != IMPOSSIBLE) {
            return;
        }
        if (touchedCount == touched.length) {
            touched = Arrays.copyOf(touched, 2 * touchedCount);
        }
        touched[touchedCount++] = state;
    }

    private static double distance(int x, int y, int[] box) {
        return Math.max(0, Math.max(box[0] - x, x - box[1])) + Math.max(0, Math.max(box[2] - y, y - box[3]));
    }

    /** Price of putting something on the tile. */
    double cost(int job, boolean isPipe, int tile) {
        int owner = grid.owner[tile];
        if (isForbidden[tile] || owner == RoutingGrid.BLOCK || RoutingGrid.job(owner) == job) {
            return IMPOSSIBLE;
        }
        double cost = 1 + grid.price[tile] + (owner == RoutingGrid.FREE ? 0 : conflictCost);
        if (!isPipe && grid.closedToBelts[tile] != RoutingGrid.FREE) {
            return grid.closedToBelts[tile] == RoutingGrid.BLOCK || RoutingGrid.job(grid.closedToBelts[tile]) == job ? IMPOSSIBLE : cost + conflictCost;
        }
        return cost;
    }

    private double pipeCost(int job, int tile) {
        int touching = grid.touchingPipe(job, tile);
        return touching == RoutingGrid.FREE ? 0.3 : touching == RoutingGrid.BLOCK ? IMPOSSIBLE : conflictCost;
    }

    private double below(int job, boolean isPipe, Direction direction, int tile) {
        int owner = grid.ownerBelow(isPipe, direction, tile);
        return owner == RoutingGrid.FREE ? 0 : owner == RoutingGrid.BLOCK || RoutingGrid.job(owner) == job ? IMPOSSIBLE : conflictCost;
    }

    private Path trace(int state, Goal goal) {
        List<Step> steps = new ArrayList<>();
        int at = state;
        while (previous[at] != -1) {
            int before = previous[at];
            steps.addFirst(new Step(before / 4, exits[at], DIRECTIONS[before % 4], DIRECTIONS[at % 4]));
            at = before;
        }
        return new Path(starts[at], goal, steps);
    }
}
