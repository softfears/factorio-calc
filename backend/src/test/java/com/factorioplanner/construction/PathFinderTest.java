package com.factorioplanner.construction;

import com.factorioplanner.construction.PathFinder.Goal;
import com.factorioplanner.construction.PathFinder.Start;
import com.factorioplanner.construction.PathFinder.Step;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.factorioplanner.construction.Direction.EAST;
import static com.factorioplanner.construction.Direction.SOUTH;
import static org.assertj.core.api.Assertions.assertThat;

class PathFinderTest {

    @Test
    void aBlockedTileCanBeTheDestinationButCannotBeCrossedOnTheSurface() {
        RoutingGrid grid = new RoutingGrid(4, 1);
        grid.owner[1] = RoutingGrid.BLOCK;
        PathFinder finder = new PathFinder(grid);
        var starts = List.of(new Start(0, EAST, 0, null));
        var end = List.of(new Goal(3, EAST, 0, null));

        assertThat(finder.find(1, false, 1, starts, List.of(new Goal(1, EAST, 0, null))).steps())
                .containsExactly(new Step(0, 0, EAST, EAST));
        assertThat(finder.find(1, false, 1, starts, end)).isNull();
        assertThat(finder.find(1, false, 2, starts, end).steps()).containsExactly(new Step(0, 2, EAST, EAST));
    }

    @Test
    void aPipeCanDivePastAnObstacleAndReachTheSouthernEdge() {
        RoutingGrid grid = new RoutingGrid(2, 3);
        PathFinder finder = new PathFinder(grid);
        finder.forbid(grid.tile(1, 1));
        var starts = List.of(new Start(1, SOUTH, 5, "high"), new Start(1, SOUTH, 0, "low"));
        var path = finder.find(1, true, 2, starts, List.of(new Goal(-2, SOUTH, 0, null)));

        assertThat(path.start()).isEqualTo(starts.getLast());
        assertThat(path.steps()).containsExactly(new Step(1, grid.tile(1, 2), SOUTH, SOUTH));
    }
}
