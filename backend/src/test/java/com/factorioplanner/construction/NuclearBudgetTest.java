package com.factorioplanner.construction;

import com.factorioplanner.production.MachineSetup;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static com.factorioplanner.support.Datasets.VANILLA_2;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class NuclearBudgetTest {
    @Test
    void leavesNorthDeadEndToFitAllFourChests() {
        var steps = SurplusStorage.steps(new Tile(0, 0), 4, 6,
                t -> (t.x() == 0 && t.y() < 0 && t.y() >= -2) || (t.y() == 0 && t.x() > 0));
        assertThat(steps).containsExactly(Direction.EAST, Direction.EAST, Direction.EAST);
    }

    @Test
    void keepsLongestConnectedPrefixWithinReachAndRespectsBlockedArms() {
        var steps = SurplusStorage.steps(new Tile(0, 0), 5, 4,
                t -> t.x() == 0 && t.y() != -3);
        assertThat(steps).containsExactly(Direction.SOUTH, Direction.SOUTH);
    }

    @Test
    void compactRouteCannotReuseOriginOrLoopThroughOccupiedChests() {
        var steps = SurplusStorage.steps(new Tile(0, 0), 6, 4,
                t -> t.x() >= 0 && t.x() <= 2 && t.y() >= 0 && t.y() <= 2);
        assertThat(steps).containsExactly(Direction.EAST, Direction.SOUTH, Direction.WEST);
    }

    @Test
    void reportsTimeFromActualCapacityWithoutPromisingHoursAtZeroFlow() {
        assertThat(PowerAttachment.storageEstimate(4800, 0)).contains("po rozruchu").doesNotContain("20 h");
        assertThat(PowerAttachment.storageEstimate(4800, 1)).contains("80 min");
        assertThat(PowerAttachment.storageEstimate(4800, 100)).contains("mniej niż minutę");
        assertThat(PowerAttachment.storageEstimate(72000, 1)).contains("20 h");
    }

    @ParameterizedTest
    @CsvSource({"15,0.8333333333333333,16", "30,0.8333333333333333,18", "45,0.8333333333333333,18", "1,5,1"})
    void seedBankUsesAvailableBeltWithoutUnlimitedExpansion(double belt, double ore, int expected) {
        assertThat(KovarexSeedBank.count(belt, ore)).isEqualTo(expected);
    }

    @Test
    void onlyReprocessingIsIdleInTheColdStartupBudget() {
        var energy = VANILLA_2.machine("centrifuge").energy();
        var setup = new MachineSetup("centrifuge", null, List.of(), List.of());
        var processing = new PlacedEntity("centrifuge", 0, 0, 3, 3, Direction.NORTH,
                new PlacedEntity.MachineWork("uranium-processing", false, setup));
        var reprocessing = new PlacedEntity("centrifuge", 4, 0, 3, 3, Direction.NORTH,
                new PlacedEntity.MachineWork("nuclear-fuel-reprocessing", false, setup));
        var latch = new PlacedEntity("decider-combinator", 8, 0, 2, 1, Direction.EAST,
                new PlacedEntity.KovarexStartupLatch());
        var entities = List.of(processing, reprocessing, latch);
        double startup = PowerAttachment.startupWatts(VANILLA_2, entities);
        assertThat(startup).isCloseTo(energy.activeWatts() + 2 * energy.drainWatts() + 1000, within(1e-6));
        assertThat(PowerAttachment.placedWatts(VANILLA_2, entities) - startup).isCloseTo(energy.activeWatts(), within(1e-6));
    }

    @Test
    void overflowStorageAccountsForStackSizeAndTwentyHours() {
        assertThat(PowerAttachment.surplusChests("uranium-238", 0, 100)).isEqualTo(3);
        assertThat(PowerAttachment.surplusChests("uranium-238", 0.2, 100)).isEqualTo(4);
        assertThat(PowerAttachment.surplusChests("uranium-235", 0, 100)).isEqualTo(1);
        assertThat(PowerAttachment.surplusChests("uranium-238", 20, 100)).isEqualTo(16);
    }
}
