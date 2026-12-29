package com.factorioplanner.world;

import com.factorioplanner.world.BuildingSite.Site;
import com.factorioplanner.world.WorldCensus.Place;
import com.factorioplanner.world.WorldCensus.Terrain;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class BuildingSiteTest {

    private static final Map<String, Integer> WORKS = Map.of("working", 100);

    private static BuildingSite land(String... rows) {
        return new BuildingSite(new Terrain(0, -80, -40, 8, List.of(rows)));
    }

    @Test
    void takesTheNearestFreeRectangleWithRoomForBelts() {
        BuildingSite land = land("..........b.........", "..........b.........", "..........b...w.....", "..........b...w.....", "..........b...w.....");
        Site site = land.nearest(20, 20, new Place(0, 0));
        assertThat(site).isEqualTo(new Site(-30, -30, true, true));
        assertThat(land.at(20, 20, site.x(), site.y())).isEqualTo(site);
    }

    @Test
    void prefersLandThatThePlayerHasSeen() {
        BuildingSite land = land("uuuuub.....", "uuuuub.....", "uuuuub.....", "uuuuub.....", "uuuuub.....");
        assertThat(land.nearest(20, 20, new Place(-60, -20)).isExplored()).isTrue();
        assertThat(land("uuuuub", "uuuuub", "uuuuub", "uuuuub", "uuuuub").nearest(20, 20, new Place(-60, -20)).isExplored()).isFalse();
    }

    @Test
    void findsNothingWhereNothingFits() {
        assertThat(land("..w..", "..w..").nearest(20, 20, new Place(0, 0))).isNull();
        assertThat(land("..").nearest(500, 20, new Place(0, 0))).isNull();
    }

    @Test
    void saysWhatStandsAtAChosenPlace() {
        BuildingSite land = land("....", ".o..", "....");
        assertThat(land.at(8, 8, -80, -40).isFree()).isTrue();
        assertThat(land.at(9, 9, -80, -40).isFree()).isFalse();
        assertThat(land.at(8, 8, 5000, 0).isFree()).as("outside the known land").isFalse();
    }

    @Test
    void standsNearTheLaboratoriesAndNotNearTheDrills() {
        WorldCensus census = new Worlds().drills(20, "iron-ore", 1000, 1).labs(3, null, WORKS, Map.of()).build();
        assertThat(BuildingSite.centre(census, 0).x()).isBetween(60.0, 70.0);
    }
}
