package com.factorioplanner.simulation;

import com.factorioplanner.production.ProductionPlan;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Map;

import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/** The simulation judges the exported blueprints, so the belt rules that a main bus needs are checked by hand here. A yellow belt moves 15 items a second. */
class GameSimulationTest {

    private static final int EAST = 1;
    private static final int SOUTH = 2;
    private static final int WEST = 3;

    private final ObjectNode blueprint = new ObjectMapper().createObjectNode();
    private final ArrayNode entities = blueprint.putArray("entities");

    private ObjectNode put(String name, double x, double y, int direction) {
        ObjectNode entity = entities.addObject().put("name", name).put("direction", direction * 4);
        entity.putObject("position").put("x", x).put("y", y);
        return entity;
    }

    private void belt(int x, int fromY, int toY) {
        for (int y = fromY; y <= toY; y++) {
            put("transport-belt", x + 0.5, y + 0.5, SOUTH);
        }
    }

    private void underground(int x, int y, String type) {
        put("underground-belt", x + 0.5, y + 0.5, SOUTH).put("type", type);
    }

    private GameSimulation game() {
        put("medium-electric-pole", 20.5, 0.5, 0);
        ProductionPlan plan = plan(VANILLA_2).perMinute("iron-gear-wheel", 60).build();
        return new GameSimulation(VANILLA_2, plan, blueprint);
    }

    @ParameterizedTest
    @CsvSource({"passive-provider-chest,1,50", "passive-provider-chest,2,100", "iron-chest,1,50",
            "passive-provider-chest,-1,2400", "iron-chest,-1,1600", "iron-chest,0,0"})
    void respectsChestSlotsAndOreStackSize(String name, int slots, int capacity) {
        belt(18, 0, 2);
        put("bulk-inserter", 19.5, 2.5, WEST);
        var chest = put(name, 20.5, 2.5, 0);
        if (slots >= 0) chest.put("bar", slots);
        GameSimulation game = game();
        game.supply("iron-ore", 18, 0);
        game.run(0, 2400);
        assertThat(game.stored(20, 2)).isEqualTo(capacity);
    }

    @Test
    void partialStacksOfDifferentProductsNeedSeparateSlots() {
        Chest chest = Chest.local(2, item -> 2);
        assertThat(chest.add("iron-ore")).isTrue();
        assertThat(chest.add("copper-ore")).isTrue();
        assertThat(chest.add("coal")).isFalse();
        assertThat(chest.add("iron-ore")).isTrue();
        assertThat(chest.add("iron-ore")).isFalse();
        chest.makeEndless();
        assertThat(chest.add("coal")).isTrue();
    }

    @Test
    void emptyingTheReturnBufferMakesItsSlotAvailableAgain() {
        Chest chest = Chest.local(1, item -> 2);
        chest.enableReturn();
        assertThat(chest.add("iron-ore")).isTrue();
        assertThat(chest.add("iron-ore")).isTrue();
        assertThat(chest.add("iron-ore")).isFalse();
        assertThat(chest.take()).isTrue();
        assertThat(chest.take()).isTrue();
        assertThat(chest.add("copper-ore")).isTrue();
        assertThat(chest.item()).isEqualTo("copper-ore");
    }

    @Test
    void overflowChestPassesTheOriginalItemToItsOutputBelt() {
        belt(18, 0, 2);
        put("bulk-inserter", 19.5, 2.5, WEST);
        put("passive-provider-chest", 20.5, 2.5, 0);
        put("bulk-inserter", 21.5, 2.5, WEST);
        belt(22, 2, 4);
        GameSimulation game = game();
        game.supply("iron-plate", 18, 0);
        game.collect("iron-plate", 22, 4);
        assertThat(game.run(0, 30).get("iron-plate")).isPositive();
        assertThat(game.arrivedAt(22, 4)).isGreaterThan(30);
    }

    /** Belts 0 and 1 run south through a splitter on row 3. */
    private ObjectNode twoBeltsWithASplitter() {
        belt(0, 0, 2);
        belt(1, 0, 2);
        ObjectNode splitter = put("splitter", 1, 3.5, SOUTH);
        belt(0, 4, 8);
        belt(1, 4, 8);
        return splitter;
    }

    /** Seen in the direction of movement, left of a belt that runs south is east. */
    @ParameterizedTest
    @CsvSource({"left, 0, 15", "right, 15, 0", ", 7.5, 7.5"})
    void splitterFillsThePreferredOutputFirst(String priority, double west, double east) {
        ObjectNode splitter = twoBeltsWithASplitter();
        if (priority != null) {
            splitter.put("output_priority", priority);
        }
        GameSimulation game = game();
        game.supply("iron-plate", 0, 0);
        game.collect("iron-plate", 0, 8);
        game.collect("iron-plate", 1, 8);

        game.run(20, 60);

        assertThat(game.arrivedAt(0, 8) / 60.0).isCloseTo(west, within(0.2));
        assertThat(game.arrivedAt(1, 8) / 60.0).isCloseTo(east, within(0.2));
    }

    /** What the preferred output cannot take goes to the other one. */
    @Test
    void fullPreferredOutputLetsTheRestPass() {
        twoBeltsWithASplitter().put("output_priority", "left");
        GameSimulation game = game();
        game.supply("iron-plate", 0, 0);
        game.supply("iron-plate", 1, 0);
        game.collect("iron-plate", 0, 8);
        game.collect("iron-plate", 1, 8);

        assertThat(game.run(20, 60).get("iron-plate")).isCloseTo(30, within(0.3));
    }

    @ParameterizedTest
    @CsvSource({"left, 0, 15", "right, 15, 0", ", 7.5, 7.5"})
    void splitterTakesFromThePreferredInputFirst(String priority, double iron, double copper) {
        belt(0, 0, 2);
        belt(1, 0, 2);
        ObjectNode splitter = put("splitter", 1, 3.5, SOUTH);
        belt(0, 4, 8);
        if (priority != null) {
            splitter.put("input_priority", priority);
        }
        GameSimulation game = game();
        game.supply("iron-plate", 0, 0);
        game.supply("copper-plate", 1, 0);
        game.collect("iron-plate", 0, 8);

        Map<String, Double> made = game.run(20, 60);

        assertThat(made.getOrDefault("iron-plate", 0.0)).isCloseTo(iron, within(0.2));
        assertThat(made.getOrDefault("copper-plate", 0.0)).isCloseTo(copper, within(0.2));
    }

    @Test
    void splitterFilterSortsItems() {
        ObjectNode splitter = twoBeltsWithASplitter().put("output_priority", "left");
        splitter.putObject("filter").put("name", "iron-plate");
        GameSimulation game = game();
        game.supply("iron-plate", 0, 0);
        game.supply("copper-plate", 1, 0);
        game.collect("iron-plate", 0, 8);
        game.collect("copper-plate", 1, 8);

        game.run(20, 10);

        assertThat(game.itemsAt(0, 7)).containsExactly("copper-plate");
        assertThat(game.itemsAt(1, 7)).containsExactly("iron-plate");
    }

    /** A belt from the side fills only the lane on its side: half of a belt. */
    @Test
    void sideLoadingFillsOneLane() {
        belt(2, 0, 8);
        put("transport-belt", 0.5, 3.5, EAST);
        put("transport-belt", 1.5, 3.5, EAST);
        GameSimulation game = game();
        game.supply("iron-plate", 0, 3);
        game.collect("iron-plate", 2, 8);

        assertThat(game.run(20, 60).get("iron-plate")).isCloseTo(7.5, within(0.2));
    }

    @Test
    void beltsFromBothSidesFillBothLanes() {
        belt(2, 3, 8);
        put("transport-belt", 1.5, 3.5, EAST);
        put("transport-belt", 3.5, 3.5, WEST);
        GameSimulation game = game();
        game.supply("iron-plate", 1, 3);
        game.supply("copper-plate", 3, 3);
        game.collect("iron-plate", 2, 8);

        Map<String, Double> made = game.run(20, 60);

        assertThat(made.get("iron-plate")).isCloseTo(7.5, within(0.2));
        assertThat(made.get("copper-plate")).isCloseTo(7.5, within(0.2));
    }

    @Test
    void curveKeepsBothLanes() {
        belt(2, 3, 8);
        put("transport-belt", 1.5, 3.5, EAST);
        GameSimulation game = game();
        game.supply("iron-plate", 1, 3);
        game.collect("iron-plate", 2, 8);

        assertThat(game.run(20, 60).get("iron-plate")).isCloseTo(15, within(0.2));
    }

    /** Four tiles fit between the ends of a yellow underground belt, and another belt crosses there. */
    @Test
    void undergroundBeltPassesBelowOthers() {
        belt(2, 0, 0);
        underground(2, 1, "input");
        for (int x = 0; x < 5; x++) {
            put("transport-belt", x + 0.5, 3.5, EAST);
        }
        underground(2, 6, "output");
        belt(2, 7, 8);
        GameSimulation game = game();
        game.supply("iron-plate", 2, 0);
        game.supply("copper-plate", 0, 3);
        game.collect("iron-plate", 2, 8);
        game.collect("copper-plate", 4, 3);

        Map<String, Double> made = game.run(20, 60);

        assertThat(made.get("iron-plate")).isCloseTo(15, within(0.2));
        assertThat(made.get("copper-plate")).isCloseTo(15, within(0.2));
    }

    @Test
    void tunnelTakesAsLongAsAnEqualLengthSurfaceBelt() {
        belt(0, 0, 5);
        underground(2, 0, "input");
        underground(2, 5, "output");
        GameSimulation game = game();
        game.supply("iron-plate", 0, 0);
        game.supply("copper-plate", 2, 0);
        game.collect("iron-plate", 0, 5);
        game.collect("copper-plate", 2, 5);

        game.run(0, 3);
        assertThat(game.arrivedAt(2, 5)).isZero();
        assertThat(game.itemsAt(2, 2)).isEmpty();
        assertThat(game.ladenBelts()).noneMatch(side -> side.x() == 2 && side.y() > 0 && side.y() < 5);
        game.run(0, 2);
        assertThat(game.arrivedAt(2, 5)).isPositive().isEqualTo(game.arrivedAt(0, 5));
    }

    @Test
    void blockedTunnelStoresItemsAlongBothLanes() {
        underground(2, 0, "input");
        underground(2, 5, "output");
        GameSimulation game = game();
        game.supply("iron-plate", 2, 0);
        game.collect("iron-plate", 2, 5);
        game.limitUse("iron-plate", 0);
        game.run(0, 10);
        assertThat(game.enteredAt(2, 0)).isEqualTo(6 * 2 * 4);
        game.limitUse("iron-plate", 15);
        assertThat(game.run(1, 10).get("iron-plate")).isCloseTo(15, within(0.2));
    }

    @Test
    void refusesAnUndergroundBeltThatIsTooLong() {
        underground(2, 1, "input");
        underground(2, 7, "output");

        assertThatThrownBy(this::game).isInstanceOf(BrokenBlueprintException.class).hasMessageContaining("without an exit");
    }

    /** A bus belt has to end where its last user takes the rest. */
    @Test
    void refusesABeltThatLeadsNowhere() {
        twoBeltsWithASplitter();
        GameSimulation game = game();
        game.supply("iron-plate", 0, 0);
        game.collect("iron-plate", 0, 8);

        assertThatThrownBy(() -> game.run(0, 1)).isInstanceOf(BrokenBlueprintException.class).hasMessageContaining("nowhere at 1,8");
    }

    /** Users who come later do not pay back what was taken away before. */
    @Test
    void aLimitCountsFromTheMomentItIsSet() {
        belt(0, 0, 8);
        GameSimulation game = game();
        game.supply("iron-plate", 0, 0);
        game.collect("iron-plate", 0, 8);
        game.run(20, 60);

        game.limitUse("iron-plate", 5);
        int before = game.arrivedAt(0, 8);
        game.run(0, 60);

        assertThat((game.arrivedAt(0, 8) - before) / 60.0).isCloseTo(5, within(0.1));
    }

    @Test
    void returnsTheRateOfTheCurrentMeasurementButKeepsCumulativeTileCounters() {
        belt(0, 0, 8);
        GameSimulation game = game();
        game.supply("iron-plate", 0, 0);
        game.collect("iron-plate", 0, 8);

        assertThat(game.run(20, 60).get("iron-plate")).isCloseTo(15, within(0.2));
        int before = game.arrivedAt(0, 8);
        game.limitUse("iron-plate", 5);

        assertThat(game.run(10, 60).get("iron-plate")).isCloseTo(5, within(0.2));
        assertThat((game.arrivedAt(0, 8) - before) / 60.0).isCloseTo(5, within(0.2));
    }

    /** A walk through the pipes that calls itself for every tile runs out of room for calls. */
    @Test
    void aPipeOfAnyLengthCanBeFollowed() {
        for (int x = 0; x < 30_000; x++) {
            put("pipe", x + 0.5, 30.5, 0);
        }

        assertThat(game().brokenConnections()).extracting(ConnectionFault::kind).containsExactly(ConnectionFault.Kind.PIPE_TOO_LONG);
    }
}
