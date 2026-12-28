package com.factorioplanner.factory;

import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.gamedata.UnknownReferenceException;
import com.factorioplanner.production.LogisticsSettings;
import com.factorioplanner.production.ProductionPlan;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;

import static com.factorioplanner.support.Datasets.SPACE_AGE;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BeltChangerTest {

    private static final String YELLOW = "transport-belt";
    private static final String BLUE = "express-transport-belt";

    private final BeltChanger changer = new BeltChanger();

    private static FactoryLayout draw(ProductionPlan plan, LayoutArrangement arrangement) {
        return new LayoutGenerator().generate(SPACE_AGE, plan, new ProductionCalculator().calculate(SPACE_AGE, plan), arrangement);
    }

    private static boolean isSolid(String item) {
        return SPACE_AGE.item(item).isSolid();
    }

    private static int belts(FactoryLayout layout) {
        return layout.edges().stream().filter(e -> isSolid(e.itemId())).mapToInt(LayoutEdge::lines).sum()
                + layout.nodes().stream().filter(n -> n.type() == NodeType.BUS && isSolid(n.itemId())).mapToInt(LayoutNode::lines).sum();
    }

    private static FactoryLayout smelter(String beltId, int lines, int furnaces) {
        return new FactoryLayout(List.of(
                new LayoutNode("ore", NodeType.SOURCE, null, "iron-ore", null, null, null, 0, 0),
                new LayoutNode("furnaces", NodeType.MACHINES, "iron-plate", null, furnaces, null, null, 0, 0)),
                List.of(new LayoutEdge("e", "ore", "furnaces", "iron-ore", beltId, lines)), List.of());
    }

    @ParameterizedTest
    @EnumSource(LayoutArrangement.class)
    void fasterBeltsReplaceSeveralSlowOnesAndTheFactoryStillReachesItsTargets(LayoutArrangement arrangement) {
        ProductionPlan plan = plan(SPACE_AGE).perSecond("electronic-circuit", 20).perMinute("plastic-bar", 600).build();
        FactoryLayout yellow = draw(plan, arrangement);

        FactoryLayout blue = changer.change(SPACE_AGE, plan, yellow, BLUE);

        assertThat(blue.edges()).allSatisfy(e -> assertThat(e.beltId()).isEqualTo(isSolid(e.itemId()) ? BLUE : null));
        assertThat(blue.nodes()).filteredOn(n -> n.type() == NodeType.BUS && isSolid(n.itemId())).allMatch(n -> n.beltId().equals(BLUE));
        assertThat(belts(blue)).isLessThan(belts(yellow));
        assertThat(blue.nodes()).extracting(LayoutNode::machineCount).isEqualTo(yellow.nodes().stream().map(LayoutNode::machineCount).toList());
        for (FactoryLayout changed : List.of(blue, changer.change(SPACE_AGE, plan, blue, YELLOW))) {
            assertThat(new LayoutAnalyzer().analyze(SPACE_AGE, plan, changed).targets()).isNotEmpty()
                    .allMatch(t -> t.delivered() > t.demanded() * 0.9999);
        }
    }

    @Test
    void slowerBeltsGetAsManyLinesAsTheStreamNeedsAndNotAsTheOldBeltCouldCarry() {
        ProductionPlan plan = plan(SPACE_AGE).build();
        // Stone furnaces take 0.3125 ore per second each.
        assertThat(changer.change(SPACE_AGE, plan, smelter(BLUE, 1, 64), YELLOW).edges().getFirst().lines()).isEqualTo(2);
        assertThat(changer.change(SPACE_AGE, plan, smelter(BLUE, 1, 10), YELLOW).edges().getFirst().lines()).isEqualTo(1);
    }

    @Test
    void beltsThatAlreadyHaveTheTierKeepTheirNumber() {
        ProductionPlan plan = plan(SPACE_AGE).logistics(new LogisticsSettings(BLUE, null, null, null, null, null, null, null)).build();

        assertThat(changer.change(SPACE_AGE, plan, smelter(null, 3, 10), BLUE)).isEqualTo(smelter(BLUE, 3, 10));
    }

    @Test
    void refusesAnUnknownBelt() {
        assertThatThrownBy(() -> changer.change(SPACE_AGE, plan(SPACE_AGE).build(), smelter(null, 1, 1), "wooden-belt"))
                .isInstanceOf(UnknownReferenceException.class);
    }
}
