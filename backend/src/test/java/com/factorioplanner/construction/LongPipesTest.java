package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Port;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static com.factorioplanner.support.Datasets.VANILLA_2;
import static org.assertj.core.api.Assertions.assertThat;

class LongPipesTest {

    private static final int REACH = 10;
    private static final Pole POLE = Pole.create(VANILLA_2.content().electricPoles().stream().filter(p -> p.id().equals("medium-electric-pole")).findFirst().orElseThrow(),
            VANILLA_2.findQuality(null).orElseThrow());

    private final BuildingSite site = new BuildingSite();

    /** Water goes in at one end of a row and out at the other one. */
    private boolean divide(int length, Edge from) {
        Port west = new Port("water", from == Edge.WEST, 100, 0, 0, Edge.WEST);
        Port east = new Port("water", from == Edge.EAST, 100, length - 1, 0, Edge.EAST);
        return new LongPipes(site, List.of(), List.of(west, east), POLE, REACH).build();
    }

    private void pipes(int length) {
        IntStream.range(0, length).forEach(x -> site.pipe(new Tile(x, 0)));
    }

    private List<PlacedEntity> pumps() {
        return site.entities().stream().filter(e -> e.name().equals(BuildingSite.PUMP)).toList();
    }

    private void assertDivided(int pumps) {
        assertThat(pumps()).hasSize(pumps).allSatisfy(pump -> assertThat(site.entities()).filteredOn(e -> e.name().equals(POLE.id()))
                .anyMatch(p -> POLE.powers(new Tile(p.left(), p.top()), pump)));
        PipeNetwork network = new PipeNetwork(site, POLE, REACH);
        assertThat(network.tiles()).allSatisfy(t -> assertThat(LongPipes.length(network.reachable(t, null))).isLessThanOrEqualTo(LongPipes.LONGEST));
        assertThat(new PowerGrid(site, POLE).connect()).isTrue();
    }

    @Test
    void aPipeOfTheLongestAllowedLengthStaysAsItIs() {
        site.add(POLE.at(new Tile(10, 3)));
        pipes(LongPipes.LONGEST);

        assertThat(divide(LongPipes.LONGEST, Edge.WEST)).isTrue();
        assertThat(pumps()).isEmpty();
    }

    @Test
    void theOnlyPoleIsFarFromTheMiddle() {
        site.add(POLE.at(new Tile(10, 3)));
        pipes(400);

        assertThat(divide(400, Edge.WEST)).isTrue();
        assertDivided(1);
        assertThat(pumps().getFirst().direction()).isEqualTo(Direction.EAST);
    }

    @Test
    void pumpsPushFromTheInputToTheOutput() {
        site.add(POLE.at(new Tile(200, 3)));
        pipes(400);

        assertThat(divide(400, Edge.EAST)).isTrue();
        assertDivided(1);
        assertThat(pumps().getFirst().direction()).isEqualTo(Direction.WEST);
    }

    @Test
    void aVeryLongUndergroundPipeGetsSeveralPumps() {
        site.add(POLE.at(new Tile(10, 3)));
        for (int x = 0; x < 1100; x += REACH + 1) {
            site.undergroundPipe(new Tile(x, 0), new Tile(x + REACH, 0));
        }

        assertThat(divide(1100, Edge.WEST)).isTrue();
        assertDivided(3);
        assertThat(pumps()).extracting(PlacedEntity::direction).containsOnly(Direction.EAST);
    }

    /** A pump moves 1200/s. Each branch takes less, so the pumps stand behind the place where they part. */
    @Test
    void whatIsTooMuchForOnePumpIsSharedByTheBranches() {
        site.add(POLE.at(new Tile(148, 3)));
        IntStream.range(0, 340).forEach(x -> site.pipe(new Tile(x, 0)));
        IntStream.range(1, 100).forEach(y -> site.pipe(new Tile(150, y)));
        IntStream.range(151, 340).forEach(x -> site.pipe(new Tile(x, 50)));
        List<Port> ports = List.of(new Port("water", true, 1600, 0, 0, Edge.WEST), new Port("water", false, 300, 339, 0, Edge.EAST),
                new Port("water", false, 300, 339, 50, Edge.EAST), new Port("water", false, 1000, 150, 99, Edge.SOUTH));

        LongPipes pipes = new LongPipes(site, List.of(), ports, POLE, REACH);

        assertThat(pipes.build()).isTrue();
        assertThat(pipes.isSlowed()).isFalse();
        assertDivided(2);
        assertThat(pumps()).allMatch(p -> p.left() > 150 && p.direction() == Direction.EAST);
    }

    @Test
    void withoutRoomForAPumpNothingChanges() {
        site.add(POLE.at(new Tile(10, 3)));
        pipes(400);
        // Every second tile is needed by something, so no pump fits between them.
        List<Port> ports = IntStream.range(0, 200).mapToObj(i -> new Port("water", i == 0, 1, 2 * i, 0, Edge.NORTH)).toList();
        List<PlacedEntity> before = List.copyOf(site.entities());

        assertThat(new LongPipes(site, List.of(), ports, POLE, REACH).build()).isFalse();
        assertThat(site.entities()).containsExactlyInAnyOrderElementsOf(before);
    }
}
