package com.factorioplanner.construction;

import com.factorioplanner.construction.DirectPairs.Pair;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class GeneratorOptimizationTest {

    @Test
    void twoHandoffsBeatTheBusyMiddleOfAChain() {
        var middle = new Pair<>("B", "C", 100);
        var left = new Pair<>("A", "B", 40);
        var right = new Pair<>("C", "D", 10);
        assertThat(DirectPairs.select(List.of(middle, left, right))).containsExactly(left, right);
        assertThat(DirectPairs.select(List.of(middle, left))).containsExactly(middle);
    }

    @Test
    void cycleWithAnIncomingChainNeverReusesAMachine() {
        var edges = List.of(new Pair<>("A", "B", 5), new Pair<>("B", "C", 4), new Pair<>("C", "A", 3),
                new Pair<>("D", "A", 2), new Pair<>("E", "B", 1), new Pair<>("F", "C", 1));
        assertThat(DirectPairs.select(edges)).extracting(Pair::maker).containsExactly("D", "E", "F");
    }

    @Test
    void cityFitsFifteenBlocksWithoutAnEmptyRailCell() {
        assertThat(CityMap.columnsFor(15, 2)).isEqualTo(5);
        assertThat(CityMap.columnsFor(15, 6)).isEqualTo(6);
        for (int count = 1; count <= 200; count++) {
            for (int stations = 1; stations <= count; stations++) {
                int old = Math.max(stations, (int) Math.ceil(Math.sqrt(count)));
                int width = CityMap.columnsFor(count, stations);
                assertThat(width).isGreaterThanOrEqualTo(stations);
                assertThat(width * Math.ceilDiv(count, width)).isLessThanOrEqualTo(old * Math.ceilDiv(count, old));
            }
        }
    }

    @Test
    void swapDeltaMatchesFullTrainDistanceIncludingVacancies() {
        double[][] traffic = {{0, 3, 0, 0, 0}, {3, 0, 2, 0, 0}, {0, 2, 0, 0.3, 0},
                {0, 0, 0.3, 0, 0}, {0, 0, 0, 0, 0}};
        int[] order = {3, 2, 4, 0, 1};
        for (int a = 0; a < order.length; a++) {
            for (int b = a + 1; b < order.length; b++) {
                int[] after = order.clone();
                after[a] = order[b];
                after[b] = order[a];
                assertThat(CityMap.swapCost(order, traffic, 3, a, b))
                        .isCloseTo(distance(after, traffic) - distance(order, traffic), within(1e-10));
            }
        }
    }

    private static double distance(int[] order, double[][] traffic) {
        double result = 0;
        for (int i = 0; i < order.length; i++) {
            for (int j = 0; j < i; j++) {
                result += traffic[order[i]][order[j]] * (Math.abs(i / 3 - j / 3) + Math.abs(i % 3 - j % 3));
            }
        }
        return result;
    }

    @Test
    void countsSplittersAndPairsOnlyOnce() {
        BuildingSite site = new BuildingSite();
        site.add(new PlacedEntity("fast-splitter", 0, 0, 2, 1, Direction.SOUTH, new PlacedEntity.Plain()));
        site.add(new PlacedEntity("underground-belt", 0, 1, 1, 1, Direction.SOUTH, new PlacedEntity.UndergroundEnd(true)));
        site.add(new PlacedEntity("underground-belt", 0, 4, 1, 1, Direction.SOUTH, new PlacedEntity.UndergroundEnd(false)));
        assertThat(CompactBuilder.transportCost(new CompactBuilder.Result(site, List.of(), List.of(), Set.of()))).isEqualTo(2);
        assertThat(Area.around(site.entities()).tileCount()).isEqualTo(10);
        assertThat(new Area(0, 0, 100000, 100000).tileCount()).isEqualTo(10000000000L);
    }
}
