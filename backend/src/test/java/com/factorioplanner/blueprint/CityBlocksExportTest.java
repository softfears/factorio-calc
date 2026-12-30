package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintContent.MachineGroup;
import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.FactoryBuilder.PoleChoice;
import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.defence.Defence;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.DefenceSettings;
import com.factorioplanner.production.LogisticsSettings;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.RobotNetwork;
import com.factorioplanner.simulation.GameSimulation;
import com.factorioplanner.support.Plans;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.factorioplanner.blueprint.ExportedGames.assertWorks;
import static com.factorioplanner.blueprint.ExportedGames.game;
import static com.factorioplanner.blueprint.ExportedGames.json;
import static com.factorioplanner.blueprint.ExportedGames.layout;
import static com.factorioplanner.support.Datasets.SPACE_AGE;
import static com.factorioplanner.support.Datasets.VANILLA_1;
import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Cities are read back and played by {@link GameSimulation}, for which all stations of an item are one large chest. Whether
 * the trains get along can only be seen in the real game: docs/budowa-fabryk.md.
 */
class CityBlocksExportTest {

    private static final Set<String> VEHICLES = Set.of("locomotive", "cargo-wagon", "fluid-wagon");

    private final BlueprintExporter exporter = ExportedGames.exporter();

    private ExportedBlueprint export(GameDataset dataset, ProductionPlan plan, FactoryPart part) {
        return exporter.export(dataset, plan, layout(dataset, plan, LayoutArrangement.CHAIN), "Test", PoleChoice.DEFAULT, part, FactoryStyle.CITY_BLOCKS);
    }

    private ExportedBlueprint export(GameDataset dataset, ProductionPlan plan) {
        return export(dataset, plan, FactoryPart.ALL);
    }

    private static Plans twoPacks(GameDataset dataset, Integer blockSize) {
        return plan(dataset).perMinute("automation-science-pack", 60).perMinute("logistic-science-pack", 60)
                .logistics(LogisticsSettings.DEFAULT.withCityBlockSize(blockSize));
    }

    private static Stream<JsonNode> entities(JsonNode blueprint, String name) {
        return blueprint.path("entities").valueStream().filter(e -> e.path("name").asText().equals(name));
    }

    // --- production ------------------------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(ints = {96, 128, 160})
    void everySizeOfBlocksWorks(int size) {
        ProductionPlan plan = twoPacks(VANILLA_2, size).build();
        assertWorks(plan, game(VANILLA_2, plan, export(VANILLA_2, plan)), 3600);
    }

    @Test
    void oilTravelsByTrain() {
        ProductionPlan plan = plan(SPACE_AGE).perMinute("chemical-science-pack", 30).logistics(LogisticsSettings.DEFAULT.withCityBlockSize(96)).build();
        ExportedBlueprint exported = export(SPACE_AGE, plan);

        assertThat(entities(json(exported), "fluid-wagon")).isNotEmpty();
        assertWorks(plan, game(SPACE_AGE, plan, exported), 3600);
    }

    @Test
    void laboratoriesHaveTheirOwnBlock() {
        ProductionPlan plan = plan(VANILLA_2).perMinute("laboratories:60:automation+logistic+military", 30).logistics(LogisticsSettings.DEFAULT.withCityBlockSize(96)).build();
        ExportedBlueprint exported = export(VANILLA_2, plan);

        assertThat(exported.ports()).filteredOn(p -> !p.isInput()).isEmpty();
        assertThat(entities(json(exported), "train-stop").map(s -> s.path("station").asText())).contains("[item=military-science-pack] Rozładunek");
        assertWorks(plan, game(VANILLA_2, plan, exported), 3600);
    }

    @Test
    void platesCanComeFromElsewhere() {
        ProductionPlan plan = twoPacks(VANILLA_2, 96).separateSmelting().build();
        ExportedBlueprint exported = export(VANILLA_2, plan, FactoryPart.WITHOUT_SMELTING);

        assertThat(exported.content().machines()).extracting(MachineGroup::machineId).isNotEmpty().doesNotContain("stone-furnace");
        assertThat(exported.ports()).filteredOn(p -> p.isInput() && !p.itemId().equals("coal")).extracting(Port::itemId).containsOnly("iron-plate", "copper-plate");
        assertWorks(plan, game(VANILLA_2, plan, exported), 1800);
    }

    /** Everything that stands around other factories fits around a city too. */
    @Test
    void cityCanBeDefendedPavedAndRepaired() {
        ProductionPlan plan = twoPacks(SPACE_AGE, 96).robots(RobotNetwork.WORKSHOP).withFlooring("concrete")
                .defendedBy(new DefenceSettings(SPACE_AGE.content().defences().stream().map(Defence::id).toList(), null, null)).build();
        ExportedBlueprint exported = export(SPACE_AGE, plan);

        assertThat(exported.defence()).isNotNull();
        assertThat(exported.robots()).isNotNull();
        game(SPACE_AGE, plan, exported);
    }

    @Test
    void oldGameHasOtherTracks() {
        ProductionPlan plan = twoPacks(VANILLA_1, null).build();
        assertThatThrownBy(() -> export(VANILLA_1, plan)).isInstanceOf(InvalidRequestException.class).hasMessageContaining("2.0");
    }

    // --- trains ----------------------------------------------------------------------------------

    /** A loaded train at a station for fuel could find all its destinations full, and then nobody would get fuel any more. */
    @Test
    void onlyEmptyTrainsRefuel() {
        ProductionPlan plan = twoPacks(VANILLA_2, 96).build();
        JsonNode schedules = json(export(VANILLA_2, plan)).path("schedules");

        assertThat(schedules).isNotEmpty().allSatisfy(entry -> {
            List<String> conditions = entry.at("/schedule/interrupts/0/conditions").valueStream()
                    .map(c -> (c.path("compare_type").asText().equals("or") ? "|" : "&") + c.path("type").asText()).toList();
            assertThat(String.join("", conditions).split("\\|")).filteredOn(group -> !group.isEmpty()).allMatch(group -> group.startsWith("empty&fuel_item_count_any"));
        });
    }

    @Test
    void everyLoadingStationHasRoomForItsTrains() {
        ProductionPlan plan = twoPacks(VANILLA_2, 96).build();
        JsonNode blueprint = json(export(VANILLA_2, plan));
        Map<String, Integer> room = new HashMap<>();
        entities(blueprint, "train-stop").filter(s -> s.has("manual_trains_limit")).forEach(s -> room.merge(s.path("station").asText(), s.path("manual_trains_limit").asInt(), Integer::sum));
        Map<String, Long> trains = blueprint.path("schedules").valueStream()
                .collect(Collectors.groupingBy(s -> s.at("/schedule/records/0/station").asText(), Collectors.counting()));

        assertThat(trains).isNotEmpty().allSatisfy((station, count) -> assertThat(room.get(station)).as(station).isGreaterThanOrEqualTo(count.intValue()));
    }

    // --- parts -----------------------------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(ints = {96, 128, 160})
    void partsKeepTrainsAndCircuitsWhole(int size) {
        ProductionPlan plan = twoPacks(VANILLA_2, size).build();
        ExportedBlueprint exported = export(VANILLA_2, plan);
        assertPartsAreWhole(json(exported), BlueprintTextTest.decode(exported.book().text()));
    }

    /** The same when it is placed beside the player's base. */
    @Test
    void placedCityKeepsItsTrains() {
        ProductionPlan plan = twoPacks(VANILLA_2, 128).build();
        ExportedBlueprint exported = export(VANILLA_2, plan);
        BlueprintText.Written written = BlueprintText.write(List.of(BlueprintText.read(exported.text(), 300, 40)), List.of(), "Test", "", true);

        JsonNode whole = BlueprintTextTest.decode(written.whole()).path("blueprint");
        assertThat(whole.path("schedules")).hasSameSizeAs(json(exported).path("schedules"));
        assertThat(written.cutWires()).isZero();
        assertPartsAreWhole(whole, BlueprintTextTest.decode(written.book()));
    }

    private static void assertPartsAreWhole(JsonNode whole, JsonNode book) {
        int trains = 0;
        long wires = 0;
        int entities = 0;
        for (JsonNode page : book.at("/blueprint_book/blueprints")) {
            JsonNode part = page.path("blueprint");
            entities += part.path("entities").size();
            wires += circuits(part);
            trains += part.path("schedules").size();
            Set<Integer> coupled = new HashSet<>();
            part.path("stock_connections").forEach(c -> coupled.add(c.path("stock").asInt()));
            assertThat(part.path("entities").valueStream().filter(e -> VEHICLES.contains(e.path("name").asText())).map(e -> e.path("entity_number").asInt()))
                    .containsExactlyInAnyOrderElementsOf(coupled);
            assertThat(coupled).hasSize(3 * part.path("schedules").size());
            // Tracks stand on every second tile of the map, and so do the parts.
            Set<Double> places = entities(part, "straight-rail").map(e -> Math.abs(e.at("/position/x").asDouble() + part.at("/position-relative-to-grid/x").asDouble()) % 2)
                    .collect(Collectors.toSet());
            assertThat(places).hasSizeLessThanOrEqualTo(1);
        }
        assertThat(entities).isEqualTo(whole.path("entities").size());
        assertThat(trains).isEqualTo(whole.path("schedules").size());
        assertThat(wires).isEqualTo(circuits(whole));
    }

    private static long circuits(JsonNode blueprint) {
        return blueprint.path("wires").valueStream().filter(w -> w.get(1).asInt() < 5).count();
    }
}
