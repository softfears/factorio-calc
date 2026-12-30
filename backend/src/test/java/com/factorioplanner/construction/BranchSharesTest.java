package com.factorioplanner.construction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Red circuits of a factory with 37.5 packs of each kind per minute, whose electric furnaces got 80% of them for over an hour. */
class BranchSharesTest {

    private static final double MADE = 3.75;
    private static final double PACKS = 0.9;

    private final BusModule modules = area();
    private final BusModule processors = area();
    private final BusModule furnaces = area();

    private static BusModule area() {
        return new BusModule(List.of(), List.of());
    }

    private static BranchShares circuits() {
        BranchShares shares = new BranchShares(15);
        shares.bring(MADE);
        shares.end(BranchShares.QUARTER, PACKS);
        return shares;
    }

    @Test
    void theLastOfThreeHalvesStarves() {
        BranchShares shares = circuits();
        shares.branch(modules, BranchShares.HALF, 0.9, 1.35);
        shares.branch(processors, BranchShares.HALF, 0.72, 0.8);
        shares.branch(furnaces, BranchShares.FIRST, 0.9, 1.25);

        assertThat(shares.worst()).isCloseTo((MADE * 3 / 4 - 1.35 - 0.7313) / 0.9, within(1e-3));
    }

    @Test
    void aQuarterForTheSmallestAreaLeavesEnoughForTheOthers() {
        BranchShares shares = circuits();
        shares.branch(processors, BranchShares.QUARTER, 0.72, 0.8);
        shares.branch(modules, BranchShares.HALF, 0.9, 1.35);
        shares.branch(furnaces, BranchShares.FIRST, 0.9, 1.25);

        assertThat(shares.worst()).isGreaterThan(0.97);
    }

    @Test
    void aBranchTakesWhatTheOthersCannotUse() {
        BranchShares shares = new BranchShares(15);
        shares.bring(10);
        shares.branch(modules, BranchShares.HALF, 8, 9);
        shares.branch(furnaces, BranchShares.FIRST, 1, 1.5);

        assertThat(shares.worst()).isEqualTo(1);
    }

    @Test
    void theEndOfTheBusGetsWhatIsLeft() {
        BranchShares shares = new BranchShares(15);
        shares.bring(4);
        shares.branch(modules, BranchShares.HALF, 1, 3);
        shares.end(BranchShares.FIRST, 4);

        assertThat(shares.worst()).isEqualTo(0.5);
    }

    @Test
    void twoBranchesToOneAreaCountTogether() {
        BranchShares shares = new BranchShares(4);
        shares.bring(8);
        shares.branch(modules, BranchShares.HALF, 2, 3);
        shares.branch(modules, BranchShares.FIRST, 2, 3);
        shares.branch(furnaces, BranchShares.FIRST, 2, 2);

        assertThat(shares.worst()).isEqualTo(1);
    }
}
