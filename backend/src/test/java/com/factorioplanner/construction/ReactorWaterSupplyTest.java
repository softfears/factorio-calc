package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Port;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ReactorWaterSupplyTest {
    @Test
    void groupsWaterByPumpCapacityAndCrossesExistingFuelBelts() {
        BuildingSite site = new BuildingSite();
        List<Port> water = new ArrayList<>();
        for (int y : List.of(10, 30, 50, 70)) {
            site.pipe(new Tile(30, y));
            water.add(new Port("water", true, 400, 30, y, Edge.WEST));
        }
        // Every possible collector has to cross a fuel belt, which must stay intact.
        for (int x = 0; x < 36; x++) site.add("transport-belt", new Tile(x, 20), Direction.EAST, PlacedEntity.PLAIN);
        var joined = ReactorWaterSupply.build(site, water, water, 30, 0, 0, 10);
        assertThat(joined.ports()).hasSize(2).allMatch(p -> p.edge() == Edge.NORTH);
        assertThat(joined.ports()).extracting(Port::perSecond).containsExactly(1200.0, 400.0);
        PipeNetwork pipes = new PipeNetwork(joined.site(), null, 10);
        Port first = joined.ports().getFirst();
        Port second = joined.ports().getLast();
        var primary = pipes.reachable(first.ahead(0), null);
        var secondary = pipes.reachable(second.ahead(0), null);
        assertThat(primary).contains(new Tile(30, 10), new Tile(30, 30), new Tile(30, 50)).doesNotContain(new Tile(30, 70));
        assertThat(secondary).contains(new Tile(30, 70)).doesNotContainAnyElementsOf(primary);
        assertThat(joined.site().entities()).filteredOn(e -> e.name().equals("transport-belt")).hasSize(36);
    }
}
