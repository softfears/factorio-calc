package com.factorioplanner.blueprint;

import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.construction.ConstructedFactory;
import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.Direction;
import com.factorioplanner.construction.PlacedEntity;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.factorioplanner.support.Datasets.VANILLA_2;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BlueprintPreflightTest {
    private static final PlacedEntity BELT = new PlacedEntity("splitter", -3, 8, 2, 1, Direction.SOUTH, new PlacedEntity.Plain());
    private static final Port INPUT = new Port("uranium-235", true, 0, -2, 8, Edge.NORTH);

    private static ConstructedFactory factory(List<Port> ports, List<ConstructedFactory.Wire> wires) {
        return new ConstructedFactory(List.of(BELT), wires, ports, List.of(), List.of(), 1, null, null, null, List.of());
    }

    @Test
    void allowsZeroRateStarterOnSecondSplitterTile() {
        BlueprintPreflight.check(VANILLA_2, factory(List.of(INPUT), List.of()), List.of(BELT));
    }

    @Test
    void blocksInvalidPortsBeforeWriting() {
        for (var ports : List.of(List.of(INPUT, INPUT), List.of(INPUT.moved(1, 0)),
                List.of(new Port("water", true, 1, -2, 8, Edge.NORTH)),
                List.of(new Port("iron-plate", true, Double.NaN, -2, 8, Edge.NORTH)))) {
            assertThatThrownBy(() -> ExportedGames.exporter().write(VANILLA_2, factory(ports, List.of()), "Test", List.of()))
                    .isInstanceOf(InvalidRequestException.class).hasMessageContaining("(" + ports.getFirst().x() + ", 8)");
        }
    }

    @Test
    void rejectsDanglingWiresEvenWithoutPorts() {
        var broken = factory(List.of(), List.of(new ConstructedFactory.Wire(0, 1)));
        assertThatThrownBy(() -> BlueprintPreflight.check(VANILLA_2, broken, broken.entities()))
                .isInstanceOf(InvalidRequestException.class).hasMessageContaining("Przewód");
    }
}
