package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.construction.ConstructedFactory.Omission;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.ConstructedFactory.Reason;
import com.factorioplanner.construction.FactoryBuilder;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.LayoutAnalyzer;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.factory.LayoutGenerator;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.production.ModuleSelection;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.recipe.Ingredient;
import com.factorioplanner.recipe.Product;
import com.factorioplanner.recipe.Recipe;
import com.factorioplanner.recipe.RecipeKind;
import com.factorioplanner.support.GameSimulation;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.InflaterInputStream;

import static com.factorioplanner.support.Datasets.SPACE_AGE;
import static com.factorioplanner.support.Datasets.VANILLA_1;
import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Exported blueprints are read back and played by {@link GameSimulation}. */
class BlueprintExporterTest {

    private static final LayoutAnalyzer ANALYZER = new LayoutAnalyzer();
    private final BlueprintExporter exporter = new BlueprintExporter(new FactoryBuilder(ANALYZER), new BlueprintWriter(),
            new BlueprintDecoder(), new BlueprintImporter(ANALYZER));

    private static FactoryLayout layout(GameDataset dataset, ProductionPlan plan, LayoutArrangement arrangement) {
        return new LayoutGenerator().generate(dataset, plan, new ProductionCalculator().calculate(dataset, plan), arrangement);
    }

    private ExportedBlueprint export(GameDataset dataset, ProductionPlan plan, LayoutArrangement arrangement) {
        return exporter.export(dataset, plan, layout(dataset, plan, arrangement), "Test");
    }

    private static JsonNode json(ExportedBlueprint exported) {
        try (InflaterInputStream in = new InflaterInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(exported.text().substring(1))))) {
            return new ObjectMapper().readTree(in.readAllBytes()).path("blueprint");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static GameSimulation game(GameDataset dataset, ProductionPlan plan, ExportedBlueprint exported) {
        JsonNode blueprint = json(exported);
        int left = Integer.MAX_VALUE;
        int top = Integer.MAX_VALUE;
        for (JsonNode entity : blueprint.path("entities")) {
            // The outermost buildings are belts and pipes, one tile large.
            left = Math.min(left, (int) Math.floor(entity.path("position").path("x").asDouble()));
            top = Math.min(top, (int) Math.floor(entity.path("position").path("y").asDouble()));
        }
        GameSimulation game = new GameSimulation(dataset, plan, blueprint);
        for (Port port : exported.ports()) {
            if (port.isInput()) {
                game.supply(port.itemId(), port.x() + left, port.y() + top);
            } else {
                game.collect(port.itemId(), port.x() + left, port.y() + top);
            }
        }
        return game;
    }

    /** Plays the blueprint and compares what leaves it with the plan. */
    private static void assertWorks(ProductionPlan plan, GameSimulation game, int warmUpSeconds) {
        Map<String, Double> made = game.run(warmUpSeconds, 120);
        plan.targets().forEach(t -> assertThat(made.getOrDefault(t.itemId(), 0.0) / t.perSecond())
                .as(t.itemId() + " " + game.crafts(120)).isGreaterThan(0.95));
    }

    private void assertWorks(GameDataset dataset, ProductionPlan plan, LayoutArrangement arrangement, int warmUpSeconds) {
        assertWorks(plan, game(dataset, plan, export(dataset, plan, arrangement)), warmUpSeconds);
    }

    @ParameterizedTest
    @EnumSource(LayoutArrangement.class)
    void circuitFactoryWorks(LayoutArrangement arrangement) {
        assertWorks(SPACE_AGE, plan(SPACE_AGE).perMinute("electronic-circuit", 120).build(), arrangement, 300);
    }

    /** Many rows, shared items, fluids both ways and by-products. */
    @ParameterizedTest
    @EnumSource(LayoutArrangement.class)
    void scienceFactoryWorks(LayoutArrangement arrangement) {
        assertWorks(VANILLA_2, plan(VANILLA_2).perMinute("automation-science-pack", 30).perMinute("logistic-science-pack", 30)
                .perMinute("chemical-science-pack", 30).build(), arrangement, 2400);
    }

    @Test
    void beltsThatAreNotEnoughPassItemsToEachOther() {
        ProductionPlan plan = plan(SPACE_AGE).perSecond("electronic-circuit", 20).build();
        ExportedBlueprint exported = export(SPACE_AGE, plan, LayoutArrangement.CHAIN);

        assertThat(exported.ports()).filteredOn(p -> p.itemId().equals("copper-ore")).hasSizeGreaterThan(1);
        assertWorks(plan, game(SPACE_AGE, plan, exported), 900);
    }

    /** Surplus leaves only after the long belts of the loop are full, so this looks at the machines instead. */
    @Test
    void closedLoopFeedsItself() {
        ProductionPlan plan = plan(SPACE_AGE).perMinute("uranium-235", 5).recipe("uranium-235", "kovarex-enrichment-process").build();
        ExportedBlueprint exported = export(SPACE_AGE, plan, LayoutArrangement.CHAIN);
        GameSimulation game = game(SPACE_AGE, plan, exported);
        game.start("uranium-235", 80);
        game.run(7200, 600);

        assertThat(exported.warnings()).anyMatch(w -> w.startsWith("Obieg zamknięty") && w.contains("Uranium-235"));
        assertThat(game.crafts(600).get("kovarex-enrichment-process") * 60).isGreaterThan(4.5);
    }

    @Test
    void oldGameGetsItsOwnFormat() {
        ProductionPlan plan = plan(VANILLA_1).perMinute("advanced-circuit", 30).build();
        ExportedBlueprint exported = export(VANILLA_1, plan, LayoutArrangement.CHAIN);

        assertThat(json(exported).path("version").asLong() >>> 48).isEqualTo(1);
        assertThat(json(exported).has("wires")).isFalse();
        assertWorks(plan, game(VANILLA_1, plan, exported), 900);
    }

    @Test
    void modulesReachTheMachines() {
        MachineSetup setup = new MachineSetup("assembling-machine-3", null, List.of(new ModuleSelection("productivity-module", null, 4)), List.of());
        ProductionPlan plan = plan(SPACE_AGE).perMinute("electronic-circuit", 60).recipeSetup("electronic-circuit", setup).build();

        BlueprintContent content = export(SPACE_AGE, plan, LayoutArrangement.CHAIN).content();

        assertThat(content.machines()).filteredOn(m -> "electronic-circuit".equals(m.recipeId())).singleElement()
                .satisfies(m -> assertThat(m.setup().modules()).containsExactly(new ModuleSelection("productivity-module", null, 4)));
        assertThat(content.warnings()).isEmpty();
    }

    @Test
    void saysWhatThePlayerHasToAdd() {
        ProductionPlan plan = plan(SPACE_AGE).perMinute("iron-plate", 60).build();

        ExportedBlueprint exported = export(SPACE_AGE, plan, LayoutArrangement.CHAIN);

        assertThat(exported.omissions()).extracting(Omission::recipeId).containsExactlyInAnyOrder("mine:iron-ore", "mine:coal");
        assertThat(exported.omissions()).allMatch(o -> o.reason() == Reason.NEEDS_PLACE);
        assertThat(exported.ports()).extracting(Port::itemId).containsExactlyInAnyOrder("iron-ore", "coal", "iron-plate");
    }

    @Test
    void refusesAPlanWithoutMachinesToLayOut() {
        ProductionPlan plan = plan(SPACE_AGE).perMinute("iron-ore", 60).build();

        assertThatThrownBy(() -> export(SPACE_AGE, plan, LayoutArrangement.CHAIN)).isInstanceOf(InvalidRequestException.class);
    }

    static Stream<GameDataset> datasets() {
        return Stream.of(SPACE_AGE, VANILLA_2, VANILLA_1);
    }

    /** Whatever the recipe, its machines must have room, power, pipes and complete belts. */
    @ParameterizedTest
    @MethodSource("datasets")
    void everyRecipeFitsOnTheGrid(GameDataset dataset) {
        SoftAssertions.assertSoftly(softly -> {
            for (Recipe recipe : dataset.recipes()) {
                // Eight solid ingredients do not fit beside one row.
                if (recipe.kind() != RecipeKind.CRAFTING || recipe.id().equals("spidertron")) {
                    continue;
                }
                Product made = recipe.products().stream().max(Comparator.comparingDouble(p -> p.amount() - p.catalyst())).orElseThrow();
                String product = made.item();
                double perMachine = made.amount() / recipe.seconds();
                ProductionPlan plan = plan(dataset).perSecond(product, 3 * perMachine).recipe(product, recipe.id())
                        .imported(recipe.ingredients().stream().map(Ingredient::item).filter(i -> !i.equals(product)).toArray(String[]::new)).build();
                softly.assertThatCode(() -> {
                    ExportedBlueprint exported = export(dataset, plan, LayoutArrangement.CHAIN);
                    game(dataset, plan, exported).run(0, 1);
                    assertThat(exported.omissions()).noneMatch(o -> o.reason() == Reason.TOO_MANY_ITEMS);
                }).as(dataset.id() + " " + recipe.id()).doesNotThrowAnyException();
            }
        });
    }
}
