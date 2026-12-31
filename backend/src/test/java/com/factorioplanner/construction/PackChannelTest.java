package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.production.LaboratoryPlace;
import com.factorioplanner.production.LaboratoryScheme;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static com.factorioplanner.support.Datasets.SPACE_AGE;
import static org.assertj.core.api.Assertions.assertThat;

/** Belts on which packs from all over a wide factory go to the laboratories. Whether they arrive is up to the export tests. */
class PackChannelTest {

    private static final List<String> PACKS = List.of("automation-science-pack", "logistic-science-pack", "military-science-pack", "chemical-science-pack");
    private static final int PART = 100;

    private final Belt belt = SPACE_AGE.content().belts().getFirst();
    private final Laboratories laboratories = new Laboratories(List.of(), List.of(new PackLine(PACKS.get(0), PACKS.get(1), belt),
            new PackLine(PACKS.get(2), PACKS.get(3), belt)), LaboratoryPlace.DEFAULT, LaboratoryScheme.DIRECT, 0);
    private final BuildingSite site = new BuildingSite();

    /** Three equal parts of a factory with an output for each pack. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void allPartsShareTheSameBelts(boolean isEastward) {
        List<Port> outputs = new ArrayList<>();
        IntStream.range(0, 3 * PACKS.size()).forEach(i -> outputs.add(output(PACKS.get(i % PACKS.size()), i / PACKS.size() * PART + 10 + 2 * (i % PACKS.size()))));
        PackChannel channel = build(outputs, isEastward);

        assertThat(longRows()).hasSize(laboratories.lines().size());
        assertThat(laboratories.lines()).allSatisfy(l -> assertThat(channel.column(l)).matches(x -> isEastward ? x > 2 * PART + 16 : x < 10));
    }

    /** Belts next to each other have no room to turn back, so each one gets its own way. */
    @Test
    void crowdedOutputsStillLeaveTheFactory() {
        PackChannel channel = build(IntStream.range(0, 4).mapToObj(i -> output(PACKS.getFirst(), 10 + i)).toList(), true);
        assertThat(channel.ports()).noneMatch(p -> PACKS.get(0).equals(p.itemId()));
    }

    /** Surplus fluids need not travel to the far side of the laboratory channel. */
    @Test
    void otherOutputsPassBelow() {
        PackChannel channel = build(List.of(output(PACKS.get(0), 10), output("light-oil", 50), output("iron-plate", 60), output(PACKS.get(0), PART)), false);
        assertThat(channel.ports()).filteredOn(p -> !p.isInput()).extracting(Port::itemId).containsExactlyInAnyOrder("light-oil", "iron-plate");
        assertThat(channel.ports()).filteredOn(p -> p.itemId().equals("light-oil"))
                .containsExactly(new Port("light-oil", false, 1, 50, 0));
        assertThat(site.entities()).filteredOn(e -> e.name().equals("pipe") || e.name().equals("pipe-to-ground")).hasSize(1);
    }

    /** A building on an occupied tile would fail right here. */
    private PackChannel build(List<Port> outputs, boolean isEastward) {
        PackChannel channel = new PackChannel(site, SPACE_AGE.content().pipeline().undergroundDistance());
        channel.build(new CompactBuilder.Result(site, outputs, List.of(), Set.of()), laboratories, item -> item.equals("light-oil") ? null : belt, isEastward);
        assertThat(channel.finishLocalFluids()).isTrue();
        return channel;
    }

    private Port output(String item, int x) {
        if (item.equals("light-oil")) {
            site.pipe(new Tile(x, 0));
        } else {
            site.beltTile(belt, new Tile(x, 0), Direction.SOUTH);
        }
        return new Port(item, false, 1, x, 0);
    }

    private Set<Integer> longRows() {
        return site.entities().stream().collect(Collectors.groupingBy(PlacedEntity::top, Collectors.counting())).entrySet().stream()
                .filter(e -> e.getValue() > PART).map(Map.Entry::getKey).collect(Collectors.toSet());
    }
}
