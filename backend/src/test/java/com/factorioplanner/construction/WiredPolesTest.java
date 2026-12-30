package com.factorioplanner.construction;

import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.RepetitionInfo;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class WiredPolesTest {

    private static final double REACH = 9;
    private static final double RELAY_REACH = 30;

    private final List<PlacedEntity> poles = new ArrayList<>();

    private static double reach(PlacedEntity a, PlacedEntity b) {
        return a.width() == 2 && b.width() == 2 ? RELAY_REACH : REACH;
    }

    private static double distance(PlacedEntity a, PlacedEntity b) {
        return Math.hypot(a.centreX() - b.centreX(), a.centreY() - b.centreY());
    }

    private PlacedEntity pole(Random random, int size) {
        PlacedEntity pole = new PlacedEntity(size == 2 ? PowerGrid.RELAY : "medium-electric-pole", random.nextInt(120) - 60, random.nextInt(120) - 60, size, size,
                Direction.NORTH, PlacedEntity.PLAIN);
        return poles.contains(pole) ? pole(random, size) : pole;
    }

    /** Every pair compared, as it was done before. */
    private List<PlacedEntity> network() {
        List<PlacedEntity> network = new ArrayList<>(List.of(poles.getFirst()));
        Set<PlacedEntity> joined = new HashSet<>(network);
        for (int i = 0; i < network.size(); i++) {
            PlacedEntity from = network.get(i);
            poles.stream().filter(p -> distance(from, p) <= reach(from, p) && joined.add(p)).forEach(network::add);
        }
        return network;
    }

    private static WiredPoles.Gap narrowest(List<PlacedEntity> inside, List<PlacedEntity> outside) {
        WiredPoles.Gap best = null;
        for (PlacedEntity from : inside) {
            for (PlacedEntity to : outside) {
                if (best == null || distance(from, to) < distance(best.from(), best.to())) {
                    best = new WiredPoles.Gap(from, to);
                }
            }
        }
        return best;
    }

    /** Which of two equally near poles comes first decides where new poles stand, so the order counts too. */
    @RepeatedTest(20)
    void findsTheSameAsComparingEveryPair(RepetitionInfo run) {
        Random random = new Random(run.getCurrentRepetition());
        for (int i = 0; i < 60; i++) {
            poles.add(pole(random, i % 5 == 0 ? 2 : 1));
        }
        WiredPoles wired = new WiredPoles(poles, WiredPolesTest::reach, RELAY_REACH);
        for (int i = 0; i < 60; i++) {
            List<PlacedEntity> inside = network();
            List<PlacedEntity> outside = poles.stream().filter(p -> !inside.contains(p)).toList();
            assertThat(wired.isConnected()).isEqualTo(outside.isEmpty());
            assertThat(wired.inside()).isEqualTo(inside);
            assertThat(wired.outside()).isEqualTo(outside);
            if (!outside.isEmpty()) {
                assertThat(wired.narrowestGap()).isEqualTo(narrowest(inside, outside));
            }
            PlacedEntity added = pole(random, 1);
            poles.add(added);
            wired.add(added);
        }
    }
}
