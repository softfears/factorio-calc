package com.factorioplanner.construction;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class BeltRouterTest {

    private final RoutingGrid grid = new RoutingGrid(20, 20);
    private final BeltRouter router = new BeltRouter(new RouteBoard(grid, new Tile(0, 0), Map.of()));

    /**
     * A belt went down in a column, turned back above and went down again in the same column. In the game an underground belt
     * finds only the nearest end in its line, so the red circuits for productivity modules stood still.
     */
    @Test
    void undergroundBeltsOfOneWayDoNotOverlap() {
        PathFinder.Step up = below(5, 14, 8, Direction.NORTH);
        PathFinder.Step back = below(5, 5, 11, Direction.SOUTH);

        assertThat(router.crossing(way(up, back))).isEqualTo(grid.tile(5, 5));
    }

    @Test
    void undergroundBeltsMayFollowEachOtherAndCross() {
        PathFinder.Step first = below(5, 14, 11, Direction.NORTH);
        PathFinder.Step second = below(5, 10, 6, Direction.NORTH);
        PathFinder.Step across = below(2, 8, 12, 8);

        assertThat(router.crossing(way(first, second, across))).isEqualTo(-1);
    }

    private PathFinder.Step below(int x, int from, int to, Direction direction) {
        return new PathFinder.Step(grid.tile(x, from), grid.tile(x, to), direction, direction);
    }

    private PathFinder.Step below(int fromX, int fromY, int toX, int toY) {
        return new PathFinder.Step(grid.tile(fromX, fromY), grid.tile(toX, toY), Direction.EAST, Direction.EAST);
    }

    private static PathFinder.Path way(PathFinder.Step... steps) {
        PathFinder.Step last = steps[steps.length - 1];
        return new PathFinder.Path(new PathFinder.Start(steps[0].tile(), steps[0].entering(), 0, null),
                new PathFinder.Goal(last.exit(), last.leaving(), 0, null), List.of(steps));
    }
}
