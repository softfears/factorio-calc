package com.factorioplanner.construction;

import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.construction.FactoryBuilder.PoleChoice;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.planet.Planet;
import com.factorioplanner.support.Datasets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlantBuilderTest {

    private static final Map<String, GameDataset> DATASETS = Map.of("space-age-2.1", Datasets.SPACE_AGE, "vanilla-2.1", Datasets.VANILLA_2, "vanilla-1.1", Datasets.VANILLA_1);

    private static DesignedPlant build(PlantOrder order) {
        return new PlantBuilder().build(DATASETS.get(order.datasetId()), order);
    }

    private static PlantOrder order(String dataset, String planet, String source, double megawatts, String pole) {
        return new PlantOrder(dataset, planet, source, null, megawatts, null, new PoleChoice(pole, null));
    }

    /** Every source on every planet with every kind of poles, small and large. */
    static Stream<PlantOrder> everyPlant() {
        return DATASETS.entrySet().stream().flatMap(d -> d.getValue().content().planets().stream().filter(PlantBuilder::canBuild)
                .flatMap(planet -> sources(d.getValue(), planet).stream().flatMap(source -> PlantBuilder.poles(source).stream()
                        .flatMap(pole -> Stream.of(5.0, 150.0).map(mw -> order(d.getKey(), planet.id(), source, mw, pole))))));
    }

    private static List<String> sources(GameDataset dataset, Planet planet) {
        return planet.powerSources().isEmpty() ? dataset.content().powerSources().stream().map(s -> s.id()).toList() : planet.powerSources();
    }

    @ParameterizedTest
    @MethodSource("everyPlant")
    void givesWhatWasOrderedFromBuildingsThatFitAndShareOneNetwork(PlantOrder order) {
        DesignedPlant plant = build(order);
        ConstructedFactory factory = plant.factory();

        assertThat(plant.watts()).isGreaterThanOrEqualTo(order.megawatts() * 1e6 * (1 - 1e-6));
        Set<Tile> taken = new HashSet<>();
        for (PlacedEntity e : factory.entities()) {
            for (int x = e.left(); x < e.left() + e.width(); x++) {
                for (int y = e.top(); y < e.top() + e.height(); y++) {
                    assertThat(taken.add(new Tile(x, y))).as("%s at %d, %d", e.name(), x, y).isTrue();
                }
            }
        }
        assertThat(networks(factory)).isEqualTo(1);
    }

    private static long networks(ConstructedFactory factory) {
        Set<Integer> left = new HashSet<>();
        for (int i = 0; i < factory.entities().size(); i++) {
            String name = factory.entities().get(i).name();
            if (name.endsWith("electric-pole") || name.equals("substation")) {
                left.add(i);
            }
        }
        long networks = 0;
        while (!left.isEmpty()) {
            networks++;
            Deque<Integer> open = new ArrayDeque<>(List.of(left.iterator().next()));
            while (!open.isEmpty()) {
                int pole = open.pop();
                if (left.remove(pole)) {
                    factory.wires().stream().filter(w -> w.from() == pole || w.to() == pole).forEach(w -> open.add(w.from() == pole ? w.to() : w.from()));
                }
            }
        }
        return networks;
    }

    @Test
    void steamPlantTakesAsMuchCoalAsItBurns() {
        DesignedPlant plant = build(order("vanilla-2.1", null, "steam", 36, null));
        assertThat(plant.watts()).isEqualTo(36e6);
        assertThat(plant.startsAlone()).isTrue();
        assertThat(plant.supplies()).anySatisfy(s -> {
            assertThat(s.itemId()).isEqualTo("coal");
            assertThat(s.perSecond()).isEqualTo(9);
        });
    }

    @Test
    void aVeryLargePlantIsPastedSeveralTimes() {
        DesignedPlant plant = build(order("space-age-2.1", "nauvis", "solar", 2000, "substation"));
        assertThat(plant.factory().copies()).isGreaterThan(1);
        assertThat(plant.factory().entities()).hasSizeLessThanOrEqualTo(16_000);
    }

    @Test
    void refusesWhatCannotWork() {
        assertThatThrownBy(() -> build(order("space-age-2.1", "vulcanus", "steam", 10, null))).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> build(order("space-age-2.1", "aquilo", "fusion", 10, null))).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> build(new PlantOrder("space-age-2.1", "nauvis", "steam", "tree-seed", 100.0, null, null)))
                .isInstanceOf(InvalidRequestException.class).hasMessageContaining("za mało energii");
    }
}
