package com.factorioplanner.construction;

import com.factorioplanner.simulation.GameSimulation;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class BalancerNetworkTest {
    @ParameterizedTest
    @ValueSource(ints = {2, 3, 4, 5, 6, 7, 8, 9, 10, 12, 16, 20, 32, 63})
    void everyInputReachesEveryOutputInEqualShares(int width) {
        double[][] shares = new double[width][width];
        for (int i = 0; i < width; i++) {
            shares[i][i] = 1;
        }
        for (var stage : BalancerNetwork.stages(width)) {
            Set<Integer> used = new HashSet<>();
            for (var pair : stage) {
                assertThat(used.add(pair.left())).isTrue();
                assertThat(used.add(pair.right())).isTrue();
                for (int i = 0; i < width; i++) {
                    double mean = (shares[pair.left()][i] + shares[pair.right()][i]) / 2;
                    shares[pair.left()][i] = shares[pair.right()][i] = mean;
                }
            }
        }
        for (var output : shares) {
            for (double share : output) {
                assertThat(share).isCloseTo(1.0 / width, within(0.0200001 / width));
            }
        }
    }

    /** Correction stages should stop once the remaining streams are identical. */
    @ParameterizedTest
    @CsvSource({"5,18", "9,39", "10,46", "12,56", "17,89"})
    void limitsTheNumberOfMixers(int width, int limit) {
        int switches = BalancerNetwork.stages(width).stream().mapToInt(List::size).sum();
        assertThat(switches).isLessThanOrEqualTo(limit);
    }

    @ParameterizedTest
    @CsvSource({"5,40", "6,48", "7,73", "8,37", "10,98", "12,137"})
    void keepsCrossingsShortAcrossGroupsOfFour(int width, int lastRow) {
        assertThat(fixture(width).bottom()).isLessThanOrEqualTo(lastRow);
    }

    /** At the topological level any k full inputs can reach any k outputs without sharing a belt segment. */
    @ParameterizedTest
    @ValueSource(ints = {3, 4, 5, 6, 7, 8, 9, 10})
    void noBottleneckInTheSwitchTopology(int width) {
        var stages = BalancerNetwork.stages(width);
        int limit = 1 << width;
        for (int input = 1; input < limit; input++) {
            Set<Integer> reachable = Set.of(input);
            for (var stage : stages) {
                for (var pair : stage) {
                    int mask = (1 << pair.left()) | (1 << pair.right());
                    Set<Integer> next = new HashSet<>(reachable);
                    for (int state : reachable) {
                        if (Integer.bitCount(state & mask) == 1) {
                            next.add(state ^ mask);
                        }
                    }
                    reachable = next;
                }
            }
            int expected = Integer.bitCount(input);
            for (int output = 1; output < limit; output++) {
                if (Integer.bitCount(output) == expected) {
                    assertThat(reachable.contains(output)).as("width %s, input %s, output %s", width, input, output).isTrue();
                }
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"5,1", "5,16", "6,3", "7,64", "8,1", "8,15", "8,128", "10,7", "12,15", "16,255"})
    void generatedBeltsDistributeUnequalInputs(int width, int inputMask) {
        Fixture fixture = fixture(width);
        var game = new GameSimulation(VANILLA_2, plan(VANILLA_2).perMinute("iron-plate", 60).build(), fixture.blueprint);
        for (int i = 0; i < width; i++) {
            if ((inputMask & (1 << i)) != 0) {
                game.supply("iron-plate", fixture.columns.get(i), 0);
            }
            game.collect("iron-plate", fixture.columns.get(i), fixture.bottom);
        }
        int duration = 120;
        double total = Integer.bitCount(inputMask) * 15.0;
        assertThat(game.run(120, duration).get("iron-plate")).isCloseTo(total, within(total * 0.02));
        for (int column : fixture.columns) {
            assertThat(game.arrivedAt(column, fixture.bottom) / (double) duration)
                    .as("width %s, inputMask %s, column %s", width, inputMask, column)
                    .isCloseTo(total / width, within(Math.max(0.15, total / width * 0.05)));
        }
    }

    record Fixture(ObjectNode blueprint, List<Integer> columns, int bottom) {}

    static Fixture fixture(int width) {
        var belt = VANILLA_2.belt("transport-belt");
        var site = new BuildingSite();
        var rows = new BusRows(site, 10);
        List<BusLane> lanes = new ArrayList<>();
        for (int i = 0; i < width; i++) {
            // Real main bus: groups of four separated by two free columns.
            lanes.add(rows.start(belt, i + 2 * (i / 4), 0));
        }
        int below = new BusBalancer(site, rows).balance(belt, lanes, 1);
        int bottom = below + 2;
        lanes.forEach(l -> l.end(bottom, Direction.SOUTH));
        rows.build();
        var blueprint = new ObjectMapper().createObjectNode();
        var entities = blueprint.putArray("entities");
        for (var e : site.entities()) {
            var json = entities.addObject().put("name", e.name()).put("direction", e.direction().ordinal() * 4);
            json.putObject("position").put("x", e.left() + e.width() / 2.0).put("y", e.top() + e.height() / 2.0);
            if (e.details() instanceof PlacedEntity.UndergroundEnd end) {
                json.put("type", end.isEntrance() ? "input" : "output");
            }
        }
        return new Fixture(blueprint, lanes.stream().map(l -> l.x).toList(), bottom);
    }
}
