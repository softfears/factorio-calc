package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintContent.MachineGroup;
import com.factorioplanner.blueprint.BlueprintExporter.BlueprintBook;
import com.factorioplanner.blueprint.BlueprintExporter.BookPart;
import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.construction.ConstructedFactory.Omission;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.ConstructedFactory.Reason;
import com.factorioplanner.construction.FactoryBuilder.PoleChoice;
import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.factory.BeltChanger;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.production.Compactness;
import com.factorioplanner.production.LogisticsSettings;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.production.ModuleSelection;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.ProductionTarget;
import com.factorioplanner.recipe.Ingredient;
import com.factorioplanner.recipe.Product;
import com.factorioplanner.recipe.Recipe;
import com.factorioplanner.recipe.RecipeKind;
import com.factorioplanner.simulation.GameSimulation;
import com.factorioplanner.support.Plans;
import com.fasterxml.jackson.databind.JsonNode;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Objects;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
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
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.within;
import static org.junit.jupiter.api.Assertions.assertTimeout;

/** Exported blueprints are read back and played by {@link GameSimulation}. */
class BlueprintExporterTest {

    private final BlueprintExporter exporter = ExportedGames.exporter();

    private ExportedBlueprint export(ProductionPlan plan, PoleChoice poles) {
        return exporter.export(SPACE_AGE, plan, layout(SPACE_AGE, plan, LayoutArrangement.CHAIN), "Test", poles, FactoryPart.ALL, FactoryStyle.COMPACT);
    }

    private ExportedBlueprint export(GameDataset dataset, ProductionPlan plan, LayoutArrangement arrangement) {
        return exporter.export(dataset, plan, layout(dataset, plan, arrangement), "Test", PoleChoice.DEFAULT, FactoryPart.ALL, FactoryStyle.COMPACT);
    }

    private void assertExportWorks(GameDataset dataset, ProductionPlan plan, LayoutArrangement arrangement, int warmUpSeconds) {
        assertWorks(plan, game(dataset, plan, export(dataset, plan, arrangement)), warmUpSeconds);
    }

    @ParameterizedTest
    @EnumSource(LayoutArrangement.class)
    void circuitFactoryWorks(LayoutArrangement arrangement) {
        assertExportWorks(SPACE_AGE, plan(SPACE_AGE).perMinute("electronic-circuit", 120).build(), arrangement, 300);
    }

    /** Many rows, shared items, fluids both ways and by-products. */
    @ParameterizedTest
    @EnumSource(LayoutArrangement.class)
    void scienceFactoryWorks(LayoutArrangement arrangement) {
        assertExportWorks(VANILLA_2, plan(VANILLA_2).perMinute("automation-science-pack", 30).perMinute("logistic-science-pack", 30)
                .perMinute("chemical-science-pack", 30).build(), arrangement, 2400);
    }

    @Test
    void beltsThatAreNotEnoughPassItemsToEachOther() {
        ProductionPlan plan = plan(SPACE_AGE).perSecond("electronic-circuit", 20).build();
        ExportedBlueprint exported = export(SPACE_AGE, plan, LayoutArrangement.CHAIN);

        assertThat(exported.ports()).filteredOn(p -> p.itemId().equals("copper-ore")).hasSizeGreaterThan(1);
        assertWorks(plan, game(SPACE_AGE, plan, exported), 900);
    }

    /** Changing the tier on the drawing reaches belts, underground belts and splitters of the blueprint. */
    @ParameterizedTest
    @CsvSource({"transport-belt", "fast-transport-belt", "express-transport-belt", "turbo-transport-belt"})
    void chosenBeltsAreInTheBlueprint(String beltId) {
        ProductionPlan plan = plan(SPACE_AGE).perSecond("electronic-circuit", 10).build();
        FactoryLayout layout = new BeltChanger().change(SPACE_AGE, plan, layout(SPACE_AGE, plan, LayoutArrangement.MAIN_BUS), beltId);
        ExportedBlueprint exported = exporter.export(SPACE_AGE, plan, layout, "Test", PoleChoice.DEFAULT, FactoryPart.ALL, FactoryStyle.COMPACT);

        Belt belt = SPACE_AGE.belt(beltId);
        Set<String> used = json(exported).path("entities").findValuesAsText("name").stream()
                .filter(n -> n.contains("belt") || n.contains("splitter")).collect(Collectors.toSet());
        assertThat(used).contains(beltId, belt.undergroundId()).isSubsetOf(beltId, belt.undergroundId(), belt.splitterId());
        assertWorks(plan, game(SPACE_AGE, plan, exported), 600);
    }

    private static ProductionPlan science(Compactness compactness) {
        return plan(SPACE_AGE).perMinute("automation-science-pack", 30).perMinute("logistic-science-pack", 30).perMinute("chemical-science-pack", 30)
                .logistics(new LogisticsSettings(null, null, null, null, null, compactness, null, null)).build();
    }

    @ParameterizedTest
    @EnumSource(Compactness.class)
    void factoryWorksWithEveryCompactness(Compactness compactness) {
        assertExportWorks(SPACE_AGE, science(compactness), LayoutArrangement.CHAIN, 2400);
    }

    /** The first layout, with a row for every recipe, took 5400 tiles for the first factory and 19400 for the second. */
    @Test
    void factoriesAreCompact() {
        // The extra red and green assemblers and their supply now fit the old footprint at 45 SPM.
        assertThat(area(plan(SPACE_AGE).perMinute("automation-science-pack", 45).perMinute("logistic-science-pack", 45).build())).isLessThan(1450);
        assertThat(area(plan(SPACE_AGE).perMinute("automation-science-pack", 60).perMinute("logistic-science-pack", 60).build())).isLessThan(1800);
        assertThat(area(science(Compactness.LOOSE))).isGreaterThan(area(science(Compactness.NORMAL)));
        assertThat(area(science(Compactness.NORMAL))).isGreaterThan(area(science(Compactness.TIGHT)));
        assertThat(area(science(Compactness.TIGHT))).isLessThan(3300);
    }

    private int area(ProductionPlan plan) {
        return area(export(SPACE_AGE, plan, LayoutArrangement.CHAIN));
    }

    private static int area(ExportedBlueprint exported) {
        List<Integer> size = ExportedGames.size(exported);
        return size.getFirst() * size.getLast();
    }

    /** Once took over a minute, so that the web server gave up waiting. */
    @Test
    void allSciencePacksOfNauvisFitIntoOneBlueprint() {
        Plans plans = plan(SPACE_AGE);
        for (String pack : List.of("automation", "logistic", "military", "chemical", "production", "utility")) {
            plans = plans.perMinute(pack + "-science-pack", 60);
        }
        ProductionPlan plan = plans.build();
        ExportedBlueprint exported = assertTimeout(Duration.ofSeconds(60), () -> export(SPACE_AGE, plan, LayoutArrangement.MAIN_BUS));

        assertThat(exported.warnings()).isEmpty();
        assertThat(area(exported)).isLessThan(42_000);
        assertBookHoldsEverything(exported);
        assertThat(exported.ports()).filteredOn(p -> !p.isInput()).extracting(Port::itemId).containsAll(plan.targets().stream().map(ProductionTarget::itemId).toList());
        // Checks the power, the pipes and what every inserter reaches; the first packs would take far too long.
        game(SPACE_AGE, plan, exported).run(10, 1);
    }

    /** Every building is in exactly one square, and the squares put side by side give the whole factory again. */
    private static void assertBookHoldsEverything(ExportedBlueprint exported) {
        BlueprintBook book = exported.book();
        List<Blueprint> squares = new BlueprintDecoder().decode(book.text());
        assertThat(squares).hasSize(book.parts().size()).hasSizeGreaterThan(1).allSatisfy(square -> assertThat(square.entities()).isNotEmpty()
                .allMatch(e -> e.x() >= 0 && e.x() < book.size() && e.y() >= 0 && e.y() < book.size()));
        List<Blueprint.Entity> together = IntStream.range(0, squares.size()).boxed().flatMap(i -> {
            BookPart part = book.parts().get(i);
            assertThat(squares.get(i).label()).startsWith(i + 1 + " z " + squares.size() + ": ");
            return squares.get(i).entities().stream().map(e -> moved(e, part.column() * book.size(), part.row() * book.size()));
        }).toList();
        List<Blueprint.Entity> whole = new BlueprintDecoder().decode(exported.text()).getFirst().entities();
        double left = smallest(whole, Blueprint.Entity::x) - smallest(together, Blueprint.Entity::x);
        double top = smallest(whole, Blueprint.Entity::y) - smallest(together, Blueprint.Entity::y);
        assertThat(together.size()).isEqualTo(whole.size());
        assertThat(Set.copyOf(together)).isEqualTo(whole.stream().map(e -> moved(e, -left, -top)).collect(Collectors.toSet()));
    }

    private static Blueprint.Entity moved(Blueprint.Entity e, double x, double y) {
        return new Blueprint.Entity(e.name(), e.x() + x, e.y() + y, e.quarterTurns(), e.recipeId(), e.qualityId(), e.requests(), e.isExit(), e.track());
    }

    private static double smallest(List<Blueprint.Entity> entities, ToDoubleFunction<Blueprint.Entity> coordinate) {
        return entities.stream().mapToDouble(coordinate).min().orElseThrow();
    }

    /** Two equal halves with a common power network. */
    @Test
    void hugeFactoryIsMadeOfEqualModules() {
        ProductionPlan plan = plan(SPACE_AGE).perSecond("electronic-circuit", 120).build();
        ExportedBlueprint exported = assertTimeout(Duration.ofSeconds(60), () -> export(SPACE_AGE, plan, LayoutArrangement.CHAIN));

        assertThat(exported.ports()).filteredOn(p -> !p.isInput()).hasSizeGreaterThan(1);
        assertThat(exported.ports().stream().filter(p -> !p.isInput()).mapToDouble(Port::perSecond).sum()).isCloseTo(120, within(0.1));
        assertWorks(plan, game(SPACE_AGE, plan, exported), 900);
    }

    @Test
    void samePlanGivesTheSameBlueprint() {
        ProductionPlan plan = plan(SPACE_AGE).perMinute("logistic-science-pack", 60).build();

        assertThat(export(SPACE_AGE, plan, LayoutArrangement.CHAIN).text()).isEqualTo(export(SPACE_AGE, plan, LayoutArrangement.CHAIN).text());
    }

    /** Cables go straight from their machines into the ones that make circuits. */
    @Test
    void inserterPassesCablesOnWithoutABelt() {
        ProductionPlan plan = plan(SPACE_AGE).perSecond("electronic-circuit", 20).build();
        JsonNode blueprint = json(export(SPACE_AGE, plan, LayoutArrangement.CHAIN));
        GameSimulation game = new GameSimulation(SPACE_AGE, plan, blueprint);

        assertThat(game.handsOver("copper-cable", "electronic-circuit")).isTrue();
    }

    /** The simulation checks that every machine and inserter has power and that wires are not too long. */
    @ParameterizedTest
    @CsvSource({"small-electric-pole,", "substation,", "medium-electric-pole,legendary", "small-electric-pole,rare"})
    void playerChoosesThePoles(String poleId, String qualityId) {
        ProductionPlan plan = plan(SPACE_AGE).perMinute("automation-science-pack", 60).perMinute("logistic-science-pack", 60).build();
        ExportedBlueprint exported = export(plan, new PoleChoice(poleId, qualityId));

        assertThat(json(exported).path("entities")).filteredOn(e -> e.path("name").asText().endsWith("pole") || e.path("name").asText().equals("substation"))
                .isNotEmpty().allMatch(e -> e.path("name").asText().equals(poleId) && Objects.equals(e.path("quality").asText(null), qualityId));
        assertWorks(plan, game(SPACE_AGE, plan, exported), 2400);
    }

    @Test
    void refusesUnknownPoles() {
        ProductionPlan plan = plan(SPACE_AGE).perMinute("automation-science-pack", 60).build();

        assertThatThrownBy(() -> export(plan, new PoleChoice("wooden-stick", null))).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> export(plan, new PoleChoice(null, "shiny"))).isInstanceOf(InvalidRequestException.class);
    }

    /** The game never says what a furnace smelts, but its belts lead to machines that need something. */
    @Test
    void readingBackFindsOutWhatFurnacesSmelt() {
        ProductionPlan plan = plan(SPACE_AGE).perMinute("automation-science-pack", 30).perMinute("logistic-science-pack", 30)
                .perMinute("chemical-science-pack", 30).build();

        BlueprintContent content = export(SPACE_AGE, plan, LayoutArrangement.CHAIN).content();

        assertThat(content.machines()).allMatch(m -> m.recipeId() != null || m.suggestedRecipeId() != null);
        assertThat(content.machines()).filteredOn(m -> m.recipeId() == null).extracting(MachineGroup::suggestedRecipeId)
                .containsExactlyInAnyOrder("iron-plate", "copper-plate", "steel-plate");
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

    /** Together the two parts are the whole factory, and what one of them gives away is what the other one takes. */
    @ParameterizedTest
    @EnumSource(LayoutArrangement.class)
    void smeltingCanHaveItsOwnBlueprint(LayoutArrangement arrangement) {
        ProductionPlan plan = plan(VANILLA_2).perMinute("logistic-science-pack", 30).perMinute("rail", 30).separateSmelting().build();
        FactoryLayout layout = layout(VANILLA_2, plan, arrangement);
        ExportedBlueprint furnaces = exporter.export(VANILLA_2, plan, layout, "Test", PoleChoice.DEFAULT, FactoryPart.SMELTING, FactoryStyle.COMPACT);
        ExportedBlueprint rest = exporter.export(VANILLA_2, plan, layout, "Test", PoleChoice.DEFAULT, FactoryPart.WITHOUT_SMELTING, FactoryStyle.COMPACT);

        assertThat(machines(furnaces)).containsOnly("stone-furnace");
        assertThat(machines(rest)).isNotEmpty().doesNotContain("stone-furnace");
        assertThat(items(furnaces, true)).containsExactlyInAnyOrder("iron-ore", "copper-ore", "coal");
        assertThat(items(furnaces, false)).containsExactlyInAnyOrder("iron-plate", "copper-plate", "steel-plate");
        assertThat(items(rest, true)).containsExactlyInAnyOrder("iron-plate", "copper-plate", "steel-plate", "stone");
        assertThat(items(rest, false)).containsExactlyInAnyOrder("logistic-science-pack", "rail");
        for (String plate : List.of("iron-plate", "copper-plate", "steel-plate")) {
            assertThat(perSecond(furnaces, plate)).as(plate).isCloseTo(perSecond(rest, plate), within(1e-6));
        }
        assertThat(furnaces.omissions()).extracting(Omission::recipeId).contains("mine:iron-ore", "mine:copper-ore").doesNotContain("mine:stone");
        assertThat(rest.omissions()).extracting(Omission::recipeId).containsExactly("mine:stone");
        assertWorks(plan, game(VANILLA_2, plan, rest), 900);
        Map<String, Double> smelted = game(VANILLA_2, plan, furnaces).run(900, 120);
        assertThat(smelted.get("steel-plate") / perSecond(furnaces, "steel-plate")).isGreaterThan(0.95);
    }

    private static List<String> machines(ExportedBlueprint exported) {
        return exported.content().machines().stream().map(MachineGroup::machineId).toList();
    }

    private static Set<String> items(ExportedBlueprint exported, boolean isInput) {
        return exported.ports().stream().filter(p -> p.isInput() == isInput).map(Port::itemId).collect(Collectors.toSet());
    }

    private static double perSecond(ExportedBlueprint exported, String item) {
        return exported.ports().stream().filter(p -> p.itemId().equals(item)).mapToDouble(Port::perSecond).sum();
    }

    @Test
    void refusesASmeltingBlueprintWithoutFurnaces() {
        ProductionPlan plan = plan(SPACE_AGE).perMinute("iron-gear-wheel", 60).imported("iron-plate").build();
        FactoryLayout layout = layout(SPACE_AGE, plan, LayoutArrangement.CHAIN);

        assertThatThrownBy(() -> exporter.export(SPACE_AGE, plan, layout, "Test", PoleChoice.DEFAULT, FactoryPart.SMELTING, FactoryStyle.COMPACT))
                .isInstanceOf(InvalidRequestException.class).hasMessageContaining("nie ma pieców");
    }

    /** Two modules in every electric furnace: they change its speed, the ore it takes and the inserters it needs. */
    @ParameterizedTest
    @CsvSource({"speed-module-3, normal, normal", "speed-module-3, legendary, legendary", "productivity-module-3, normal, rare"})
    void furnacesWithModulesWork(String module, String moduleQuality, String furnaceQuality) {
        ModuleSelection modules = new ModuleSelection(module, moduleQuality, 2);
        ProductionPlan plan = plan(SPACE_AGE).perMinute("electronic-circuit", 240).perMinute("steel-plate", 60)
                .machine("smelting", "electric-furnace")
                .machineSetup("electric-furnace", new MachineSetup(null, furnaceQuality, List.of(modules), null)).build();

        ExportedBlueprint exported = export(SPACE_AGE, plan, LayoutArrangement.CHAIN);

        assertThat(exported.content().machines()).filteredOn(m -> "electric-furnace".equals(m.machineId())).isNotEmpty()
                .allSatisfy(m -> assertThat(m.setup().modules()).extracting(ModuleSelection::moduleId, ModuleSelection::count)
                        .containsExactly(tuple(module, 2)));
        assertThat(json(exported).path("entities")).filteredOn(e -> e.path("name").asText().equals("electric-furnace"))
                .allSatisfy(e -> {
                    assertThat(e.path("quality").asText()).isEqualTo(furnaceQuality);
                    assertThat(e.path("items")).allSatisfy(i -> assertThat(i.path("id").path("quality").asText()).isEqualTo(moduleQuality));
                });
        assertWorks(plan, game(SPACE_AGE, plan, exported), 900);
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

    /** In the game bricks become a tile with another name, and 1.1 knows the same grounds. */
    @ParameterizedTest
    @CsvSource({"stone-brick, stone-path", "concrete, concrete", "refined-hazard-concrete, refined-hazard-concrete-left"})
    void flooringCoversTheWholeFactory(String itemId, String tile) {
        for (GameDataset dataset : List.of(SPACE_AGE, VANILLA_2, VANILLA_1)) {
            Plans plans = plan(dataset).perMinute("automation-science-pack", 30);
            ExportedBlueprint bare = export(dataset, plans.build(), LayoutArrangement.CHAIN);
            ExportedBlueprint paved = export(dataset, plans.withFlooring(itemId).build(), LayoutArrangement.CHAIN);

            Set<String> positions = json(paved).path("tiles").valueStream().peek(t -> assertThat(t.path("name").asText()).isEqualTo(tile))
                    .map(t -> t.path("position").path("x").asInt() + "," + t.path("position").path("y").asInt()).collect(Collectors.toSet());
            assertThat(json(paved).path("entities").valueStream().map(e -> e.path("position"))
                    .map(p -> (int) Math.floor(p.path("x").asDouble()) + "," + (int) Math.floor(p.path("y").asDouble()))).allMatch(positions::contains);
            assertThat(paved.content()).isEqualTo(bare.content());
            assertThat(paved.flooring().itemId()).isEqualTo(itemId);
            assertThat(paved.flooring().count()).isEqualTo(positions.size()).isEqualTo(bare.content().width() * bare.content().height());
            assertThat(bare.flooring()).isNull();
            assertThat(json(bare).has("tiles")).isFalse();
        }
    }

    @Test
    void unknownFlooringIsRejected() {
        ProductionPlan plan = plan(SPACE_AGE).perMinute("automation-science-pack", 30).withFlooring("landfill").build();

        assertThatThrownBy(() -> export(SPACE_AGE, plan, LayoutArrangement.CHAIN)).isInstanceOf(InvalidRequestException.class);
    }
}
