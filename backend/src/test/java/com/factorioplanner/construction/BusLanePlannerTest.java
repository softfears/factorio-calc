package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.logistics.Belt;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BusLanePlannerTest {

    @Test
    void onlyIntermediateRatesNeedTwoBranches() {
        ItemNet net = new ItemNet("iron-plate");
        net.belt = new Belt("belt", "Belt", 20, "underground", 5, "splitter", null);
        BusItem item = new BusItem(net);

        assertThat(item.needsTwoBranches(new Port(net.item, true, 7, 0, 0))).isFalse();
        assertThat(item.needsTwoBranches(new Port(net.item, true, 7.01, 0, 0))).isTrue();
        assertThat(item.needsTwoBranches(new Port(net.item, true, 15, 0, 0))).isTrue();
        assertThat(item.needsTwoBranches(new Port(net.item, true, 15.01, 0, 0))).isFalse();
    }

    @Test
    void aFluidPassingThroughTheBusKeepsOneColumnWithoutLocalUsers() {
        ItemNet water = new ItemNet("water");
        water.isSupplied = true;
        water.isDelivered = true;
        water.delivery = 100;
        var planner = new BusLanePlanner(List.of(new ItemNet("unused"), water), false);

        assertThat(planner.plan(List.of())).singleElement().satisfies(item -> {
            assertThat(item.net).isSameAs(water);
            assertThat(item.columns).hasSize(1);
            assertThat(item.demand).isEqualTo(100);
            assertThat(item.tapsLeft()).isZero();
        });
    }
}
