package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Port;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PlantWaterTest {
    @Test
    void externalWaterRouteLeavesClearanceOutsideTurbineFootprint() {
        BuildingSite site = new BuildingSite();
        site.pipe(new Tile(0, 0));
        site.pipe(new Tile(30, 0));
        var turbine = new PlacedEntity("steam-turbine", 14, -9, 3, 5, Direction.NORTH, PlacedEntity.PLAIN);
        site.add(turbine);
        Area turbineArea = Area.around(List.of(turbine));
        List<Area> areas = List.of(new Area(0, 0, 1, 1), new Area(30, 0, 1, 1), turbineArea);
        var joined = PlantWater.join(site, areas, List.of(
                new Port("water", true, 10, 0, 0, Edge.NORTH),
                new Port("water", true, 40, 30, 0, Edge.WEST)), 10);
        assertThat(joined).isNotNull();
        assertThat(joined.ports()).hasSize(1);
        Area clearance = new Area(turbineArea.x() - 1, turbineArea.y() - 1,
                turbineArea.width() + 2, turbineArea.height() + 2);
        assertThat(joined.site().entities()).filteredOn(e -> e.name().equals(BuildingSite.PIPE))
                .noneMatch(e -> e.tiles().stream().anyMatch(clearance::contains));
    }
}
