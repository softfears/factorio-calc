package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintContent.MachineGroup;
import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.LayoutAnalysis;
import com.factorioplanner.factory.LayoutAnalyzer;
import com.factorioplanner.factory.LayoutNode;
import com.factorioplanner.factory.NodeType;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.ModuleSelection;
import com.factorioplanner.production.ProductionPlan;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static com.factorioplanner.support.Datasets.SPACE_AGE;
import static com.factorioplanner.support.Datasets.VANILLA_1;
import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/** The files in {@code blueprints/} are Wube's own, from the tips and tricks of the game. */
class BlueprintImporterTest {

    /** 3 cable assemblers feeding 2 circuit assemblers, in the format before 2.0. */
    private static final String CIRCUITS = """
            {"blueprint": {"item": "blueprint", "label": "Zielone układy", "version": 281479278886912, "entities": [
              {"entity_number": 1, "name": "assembling-machine-2", "position": {"x": 0.5, "y": 0.5}, "recipe": "copper-cable"},
              {"entity_number": 2, "name": "assembling-machine-2", "position": {"x": 3.5, "y": 0.5}, "recipe": "copper-cable"},
              {"entity_number": 3, "name": "assembling-machine-2", "position": {"x": 6.5, "y": 0.5}, "recipe": "copper-cable"},
              {"entity_number": 4, "name": "assembling-machine-2", "position": {"x": 0.5, "y": 5.5}, "recipe": "electronic-circuit"},
              {"entity_number": 5, "name": "assembling-machine-2", "position": {"x": 3.5, "y": 5.5}, "recipe": "electronic-circuit"},
              {"entity_number": 6, "name": "fast-splitter", "position": {"x": 7, "y": 8.5}, "direction": 2}]}}""";

    private final BlueprintDecoder decoder = new BlueprintDecoder();
    private final BlueprintImporter importer = new BlueprintImporter(new LayoutAnalyzer());

    private static String file(String name) {
        try (InputStream in = BlueprintImporterTest.class.getResourceAsStream("/blueprints/" + name + ".txt")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private BlueprintContent read(GameDataset dataset, String text) {
        return importer.read(dataset, decoder.decode(text)).getFirst();
    }

    private FactoryLayout place(GameDataset dataset, String text, Map<String, String> recipes) {
        ProductionPlan empty = plan(dataset).build();
        FactoryLayout layout = importer.place(dataset, empty, decoder.decode(text).getFirst(), recipes).layout();
        LayoutAnalysis analysis = new LayoutAnalyzer().analyze(dataset, empty, layout);
        assertThat(analysis.violations()).isEmpty();
        assertThat(analysis.targets()).allSatisfy(t -> assertThat(t.delivered() / t.demanded()).isCloseTo(1, within(1e-6)));
        return layout;
    }

    @Test
    void readsMachinesOfABlueprintFromTheGame() {
        BlueprintContent content = read(VANILLA_2, file("small-assembly"));

        // One of the machines on the drawing has no recipe set.
        assertThat(content.machines()).extracting(MachineGroup::recipeId)
                .containsExactlyInAnyOrder("firearm-magazine", "iron-gear-wheel", "copper-cable", null);
        assertThat(content.machines()).allMatch(m -> m.count() == 1);
        assertThat(content.drawing()).hasSize(11).allMatch(d -> d.x() >= 0 && d.y() >= 0);
        assertThat(content.warnings()).isEmpty();
    }

    @Test
    void readsModulesOfFactorio2() {
        assertThat(read(SPACE_AGE, file("gears-with-quality-modules")).machines())
                .filteredOn(m -> "iron-gear-wheel".equals(m.recipeId())).isNotEmpty()
                .anySatisfy(m -> assertThat(m.setup().modules()).containsExactly(new ModuleSelection("quality-module-3", null, 4)));
    }

    @Test
    void findsBeaconsThatReachTheMachine() {
        MachineGroup silo = read(SPACE_AGE, file("rocket-silo-with-beacons")).machines().stream()
                .filter(m -> m.machineId().equals("rocket-silo")).findFirst().orElseThrow();

        assertThat(silo.setup().beacons()).singleElement().satisfies(b -> {
            assertThat(b.count()).isEqualTo(16);
            assertThat(b.modules()).containsExactly(new ModuleSelection("speed-module-3", null, 2));
        });
    }

    @Test
    void connectsMachinesByTheirRecipes() {
        FactoryLayout layout = place(VANILLA_1, CIRCUITS, Map.of());

        assertThat(layout.nodes()).filteredOn(n -> n.type() == NodeType.SOURCE).extracting(LayoutNode::itemId)
                .containsExactlyInAnyOrder("iron-plate", "copper-plate");
        // 2 machines at speed 0.75, half a second per circuit
        assertThat(layout.nodes()).filteredOn(n -> n.type() == NodeType.SINK).singleElement().satisfies(n -> {
            assertThat(n.itemId()).isEqualTo("electronic-circuit");
            assertThat(n.ratePerSecond()).isCloseTo(3, within(1e-6));
        });
        assertThat(layout.edges()).filteredOn(e -> !e.itemId().equals("copper-cable")).allMatch(e -> e.beltId().equals("fast-transport-belt"));
    }

    @Test
    void foundryWithMoltenMetalWorksOnThePlan() {
        assertThat(place(SPACE_AGE, file("foundry"), Map.of()).nodes()).filteredOn(n -> n.type() == NodeType.MACHINES)
                .extracting(LayoutNode::recipeId).contains("molten-iron-from-lava", "casting-iron");
    }

    @Test
    void furnacesNeedARecipeFromTheUser() {
        String furnaces = """
                {"blueprint": {"entities": [{"name": "stone-furnace", "position": {"x": 1, "y": 1}}, {"name": "stone-furnace", "position": {"x": 3, "y": 1}}]}}""";
        MachineGroup group = read(VANILLA_2, furnaces).machines().getFirst();
        assertThat(group.recipeId()).isNull();
        assertThat(group.count()).isEqualTo(2);

        assertThatThrownBy(() -> place(VANILLA_2, furnaces, Map.of())).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> place(VANILLA_2, furnaces, Map.of(group.id(), "copper-cable"))).isInstanceOf(InvalidRequestException.class);
        assertThat(place(VANILLA_2, furnaces, Map.of(group.id(), "iron-plate")).nodes())
                .anyMatch(n -> "iron-plate".equals(n.recipeId()) && n.machineCount() == 2);
    }

    @Test
    void renamedAndUnknownModulesAreHandled() {
        String modules = """
                {"blueprint": {"entities": [{"name": "assembling-machine-3", "position": {"x": 1.5, "y": 1.5}, "recipe": "iron-gear-wheel",
                  "items": {"effectivity-module-2": 2, "mod-super-module": 1}}]}}""";
        BlueprintContent content = read(VANILLA_2, modules);

        assertThat(content.machines().getFirst().setup().modules()).containsExactly(new ModuleSelection("efficiency-module-2", null, 2));
        assertThat(content.warnings()).singleElement().asString().contains("mod-super-module");
    }

    @Test
    void recipeFromAnotherGameVersionIsReported() {
        BlueprintContent content = read(VANILLA_1, """
                {"blueprint": {"entities": [{"name": "assembling-machine-3", "position": {"x": 1.5, "y": 1.5}, "recipe": "tungsten-plate"}]}}""");

        assertThat(content.machines().getFirst().recipeId()).isNull();
        assertThat(content.warnings()).singleElement().asString().contains("tungsten-plate");
    }

    @Test
    void booksAreFlattened() {
        String book = "{\"blueprint_book\": {\"label\": \"Baza\", \"blueprints\": [" + CIRCUITS
                + ", {\"index\": 1, \"blueprint_book\": {\"label\": \"Reszta\", \"blueprints\": [" + CIRCUITS + "]}}]}}";

        assertThat(importer.read(VANILLA_1, decoder.decode(book))).extracting(BlueprintContent::book)
                .containsExactly(List.of("Baza"), List.of("Baza", "Reszta"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"hello", "0", "0eNqV", "{}", "[1]", "0!!!!", "{\"upgrade_planner\": {}}", "{\"blueprint\""})
    void rejectsAnythingElse(String text) {
        assertThatThrownBy(() -> decoder.decode(text)).isInstanceOf(InvalidRequestException.class).hasMessageMatching("(?s).{20,}");
    }
}
