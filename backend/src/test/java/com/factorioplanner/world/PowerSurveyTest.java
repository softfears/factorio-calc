package com.factorioplanner.world;

import com.factorioplanner.world.PowerNeed.PlaceNeed;
import com.factorioplanner.world.WorldCensus.Capacity;
import com.factorioplanner.world.WorldCensus.Consumer;
import com.factorioplanner.world.WorldCensus.Network;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static com.factorioplanner.support.Datasets.VANILLA_2;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class PowerSurveyTest {

    private static final Map<String, Integer> WORKS = Map.of("working", 100);

    private static PlaceNeed place(Worlds world) {
        return new PowerSurvey().read(VANILLA_2, world.build()).places().getFirst();
    }

    private static Network network(Map<String, Consumer> consumers, Map<String, Capacity> capacity) {
        return new Network(0, 1, 0, 0, 1, Map.of("radar", 300e3 * 600, "accumulator", 5e9), Map.of(), capacity, 0, consumers, 2e6);
    }

    @Test
    void addsUpInstalledPowerAndTheBusiestMomentOfIrregularConsumers() {
        PlaceNeed need = place(new Worlds().network(network(Map.of(
                "radar", new Consumer("radar", 1, 300e3, null),
                "laser-turret", new Consumer("electric-turret", 10, 12e6, 1e6)),
                Map.of("steam-engine", new Capacity("generator", 1, 900e3, 0), "solar-panel", new Capacity("solar-panel", 10, 600e3, 0),
                        "accumulator", new Capacity("accumulator", 5, 0, 25e6)))));
        assertThat(need.fullWatts()).isEqualTo(1.3e6);
        assertThat(need.usedWatts()).as("charging accumulators is not use").isCloseTo(300e3, within(1.0));
        assertThat(need.capacityWatts()).as("panels give 70% of their power on average").isCloseTo(900e3 + 420e3, within(1.0));
        assertThat(need.getMissingWatts()).isZero();
        assertThat(need.busiestWatts()).isEqualTo(2e6);
    }

    @Test
    void freePowerFromTheEditorIsNoPowerPlant() {
        PlaceNeed need = place(new Worlds().network(network(Map.of("radar", new Consumer("radar", 1, 300e3, null)),
                Map.of("electric-energy-interface", new Capacity("electric-energy-interface", 1, 500e9, 0)))));
        assertThat(need.hasFreePower()).isTrue();
        assertThat(need.sources()).isEmpty();
        assertThat(need.getMissingWatts()).isEqualTo(300e3);
    }

    @Test
    void insertersSlowedByWeakPowerWillNeedMore() {
        Worlds world = new Worlds().slowed(1, "assembling-machine-1", "iron-gear-wheel", 0.5)
                .network(network(Map.of("inserter", new Consumer("inserter", 100, 1.36e6, 0.2e6)), Map.of()));
        assertThat(place(world).satisfaction()).isEqualTo(0.5);
        assertThat(place(world).fullWatts()).isCloseTo(0.4e6, within(1.0));
    }

    @Test
    void oldFilesAreEstimatedFromMachines() {
        Worlds world = new Worlds().machines(4, "assembling-machine-1", "iron-gear-wheel", WORKS, Map.of())
                .network(network(Map.of(), Map.of("accumulator", new Capacity("accumulator", 5, 0, 25e6))));
        assertThat(new PowerSurvey().read(VANILLA_2, world.build()).isEstimated()).isTrue();
        assertThat(place(world).fullWatts()).isCloseTo(4 * 77.5e3 + 300e3, within(1.0));
    }

    @Test
    void namesSourcesThatThePlayerHasNotUnlocked() {
        assertThat(place(new Worlds().unlocked("steam-engine", "solar-panel").network(network(Map.of(), Map.of()))).locked())
                .contains("solar", "nuclear").doesNotContain("steam");
    }
}
