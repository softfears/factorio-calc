package com.factorioplanner.construction;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PowerGridTest {

    private static final int WALL = 40;

    private final Pole pole = new Pole("medium-electric-pole", null, 1, 9, 3.5);
    private final BuildingSite site = new BuildingSite();

    /** Between the old network and the new building everything is built up, so the wires go round. */
    @Test
    void wiresGoRoundWhatStandsInTheWay() {
        site.add(pole.at(new Tile(0, 0)));
        site.add(building(1, -WALL / 2, 12, WALL));
        PlacedEntity roboport = building(20, -2, 4, 4);
        site.add(roboport);

        PowerGrid grid = new PowerGrid(site, pole);
        assertThat(grid.supply(List.of(roboport))).isTrue();

        long poles = site.entities().stream().filter(e -> e.name().equals(pole.id())).count();
        assertThat(poles).isGreaterThan(WALL / 9);
        assertThat(grid.wires()).hasSize((int) poles - 1);
    }

    /** The shortest way leads above the block, where the belts of the bus end. */
    @Test
    void polesStayInTheRowsThatAreMeantForThem() {
        Pole substation = new Pole("substation", null, 2, 18, 9);
        site.add(substation.at(new Tile(0, 0)));
        site.add(building(3, 0, 24, 30));
        site.add(substation.at(new Tile(28, 0)));

        assertThat(new PowerGrid(site, substation, 0, Integer.MAX_VALUE).connect()).isTrue();

        assertThat(site.entities()).hasSizeGreaterThan(4).allMatch(e -> e.top() >= 0);
    }

    private static PlacedEntity building(int left, int top, int width, int height) {
        return new PlacedEntity("building", left, top, width, height, Direction.NORTH, new PlacedEntity.Plain());
    }
}
