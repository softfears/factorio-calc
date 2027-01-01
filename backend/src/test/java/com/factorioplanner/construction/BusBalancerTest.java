package com.factorioplanner.construction;

import com.factorioplanner.logistics.Belt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BusBalancerTest {
    private static final Belt BELT = new Belt("belt", "Belt", 20, "underground", 5, "splitter", null);

    @ParameterizedTest
    @CsvSource({"30,2,1", "45,3,6", "60,4,6"})
    void passThroughBusUsesOneCompleteBalancer(double rate, int lanes, int splitters) {
        ItemNet net = new ItemNet("iron-plate");
        net.belt = BELT;
        net.isSupplied = true;
        net.isDelivered = true;
        net.supply = rate;
        net.delivery = rate;
        net.beltsAtEnd = lanes;
        var result = new BusBuilder(List.of(net), List.of(net), false, false,
                new Pole("medium-electric-pole", null, 1, 9, 3.5), 10).build(List.of());
        assertThat(result).isNotNull();
        assertThat(result.ports()).filteredOn(ConstructedFactory.Port::isInput).hasSize(lanes);
        assertThat(result.ports()).filteredOn(p -> !p.isInput()).hasSize(lanes);
        assertThat(result.site().entities()).filteredOn(e -> e.name().equals(BELT.splitterId())).hasSize(splitters);
    }

    @Test
    void tapsAndLaneChangesInvalidateACompleteBalance() {
        var net = new ItemNet("iron-plate");
        net.belt = BELT;
        var item = new BusItem(net);
        item.lanes.addAll(List.of(new BusLane(BELT, 0, 0), new BusLane(BELT, 1, 0)));
        assertThat(item.hasCompleteBalance()).isFalse();
        item.markBalanced();
        assertThat(item.hasCompleteBalance()).isTrue();
        item.invalidateBalance();
        assertThat(item.hasCompleteBalance()).isFalse();
        item.markBalanced();
        item.lanes.set(1, new BusLane(BELT, 1, 1));
        assertThat(item.hasCompleteBalance()).isFalse();
        item.lanes.set(1, new BusLane(BELT, 3, 0));
        assertThat(item.hasCompleteBalance()).isFalse();
        item.markBalanced();
        assertThat(item.hasCompleteBalance()).isTrue();
    }

    @Test
    void threeLaneMixerIsReusedOnlyWithHeadroom() {
        var net = new ItemNet("iron-plate");
        net.belt = BELT;
        var item = new BusItem(net);
        item.lanes.addAll(List.of(new BusLane(BELT, 0, 0), new BusLane(BELT, 1, 0), new BusLane(BELT, 2, 0)));
        item.markBalanced();
        item.demand = 45;
        assertThat(item.hasCompleteBalance()).isTrue();
        item.demand = 59;
        assertThat(item.hasCompleteBalance()).isFalse();
        item.demand = 45;
        item.invalidateBalance();
        assertThat(item.hasCompleteBalance()).isFalse();
    }

    @Test
    void endsSearchWhenTheBeltsHaveAlreadyEnded() {
        var site = new BuildingSite();
        var rows = new BusRows(site, 10);
        var left = rows.start(BELT, 0, 0);
        var right = rows.start(BELT, 1, 0);
        left.end(2, Direction.SOUTH);
        right.end(2, Direction.SOUTH);
        assertThatThrownBy(() -> new BusBalancer(site, rows).balance(BELT, List.of(left, right), 3))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("balancer");
    }

    @Test
    void endsSearchWhenCrossingIsPermanentlyBlockedByAPipe() {
        var site = new BuildingSite();
        var rows = new BusRows(site, 10);
        var left = rows.start(BELT, 0, 0);
        var right = rows.start(BELT, 3, 0);
        rows.reserve(1, 0);
        assertThatThrownBy(() -> new BusBalancer(site, rows).balance(BELT, List.of(left, right), 1))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("balancer");
    }
}
