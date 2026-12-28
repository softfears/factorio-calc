package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintContent.MachineGroup;
import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.construction.ConstructedFactory.Omission;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.ConstructedFactory.Reason;
import com.factorioplanner.construction.FactoryBuilder;
import com.factorioplanner.construction.FactoryBuilder.PoleChoice;
import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.factory.BeltChanger;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.LayoutAnalyzer;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.factory.LayoutGenerator;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.production.ModuleSelection;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.ProductionTarget;
import com.factorioplanner.recipe.Ingredient;
import com.factorioplanner.recipe.Product;
import com.factorioplanner.recipe.Recipe;
import com.factorioplanner.recipe.RecipeKind;
import com.factorioplanner.support.GameSimulation;
import com.factorioplanner.support.Plans;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.InflaterInputStream;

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

    private static final LayoutAnalyzer ANALYZER = new LayoutAnalyzer();
    private final BlueprintExporter exporter = new BlueprintExporter(new FactoryBuilder(ANALYZER), new BlueprintWriter(),
            new BlueprintDecoder(), new BlueprintImporter(ANALYZER));

    private static FactoryLayout layout(GameDataset dataset, ProductionPlan plan, LayoutArrangement arrangement) {
        return new LayoutGenerator().generate(dataset, plan, new ProductionCalculator().calculate(dataset, plan), arrangement);
    }

    private ExportedBlueprint export(ProductionPlan plan, PoleChoice poles) {
        return exporter.export(SPACE_AGE, plan, layout(SPACE_AGE, plan, LayoutArrangement.CHAIN), "Test", poles, FactoryPart.ALL);
    }

    private ExportedBlueprint export(GameDataset dataset, ProductionPlan plan, LayoutArrangement arrangement) {
        return exporter.export(dataset, plan, layout(dataset, plan, arrangement), "Test", PoleChoice.DEFAULT, FactoryPart.ALL);
    }

    private static JsonNode json(ExportedBlueprint exported) {
        try (InflaterInputStream in = new InflaterInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(exported.text().substring(1))))) {
            return new ObjectMapper().readTree(in.readAllBytes()).path("blueprint");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static GameSimulation game(GameDataset dataset, ProductionPlan plan, ExportedBlueprint exported) {
        GameSimulation game = new GameSimulation(dataset, plan, json(exported));
        int left = game.left();
        int top = game.top();
        for (Port port : exported.ports()) {
            if (port.isInput()) {
                game.supply(port.itemId(), port.x() + left, port.y() + top);
            } else {
                game.collect(port.itemId(), port.x() + left, port.y() + top);
            }
        }
        return game;
    }

    /** Plays the blueprint and compares what leaves it with the plan. Slow machines deliver in bursts, so large factories count longer. */
    private static void assertWorks(ProductionPlan plan, GameSimulation game, int warmUpSeconds) {
        int countedSeconds = Math.max(120, warmUpSeconds / 5);
        Map<String, Double> made = game.run(warmUpSeconds, countedSeconds);
        plan.targets().forEach(t -> assertThat(made.getOrDefault(t.itemId(), 0.0) / t.perSecond())
                .as(t.itemId() + " " + game.crafts(countedSeconds)).isGreaterThan(0.95));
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

    /** Changing the tier on the drawing reaches belts, underground belts and splitters of the blueprint. */
    @ParameterizedTest
    @CsvSource({"transport-belt", "fast-transport-belt", "express-transport-belt", "turbo-transport-belt"})
    void chosenBeltsAreInTheBlueprint(String beltId) {
        ProductionPlan plan = plan(SPACE_AGE).perSecond("electronic-circuit", 10).build();
        FactoryLayout layout = new BeltChanger().change(SPACE_AGE, plan, layout(SPACE_AGE, plan, LayoutArrangement.MAIN_BUS), beltId);
        ExportedBlueprint exported = exporter.export(SPACE_AGE, plan, layout, "Test", PoleChoice.DEFAULT, FactoryPart.ALL);

        Belt belt = SPACE_AGE.belt(beltId);
        Set<String> used = json(exported).path("entities").findValuesAsText("name").stream()
                .filter(n -> n.contains("belt") || n.contains("splitter")).collect(Collectors.toSet());
        assertThat(used).contains(beltId, belt.undergroundId()).isSubsetOf(beltId, belt.undergroundId(), belt.splitterId());
        assertWorks(plan, game(SPACE_AGE, plan, exported), 600);
    }

    /** The first layout, with a row for every recipe, took 5400 tiles for the first factory and 19400 for the second. */
    @Test
    void factoriesAreCompact() {
        BlueprintContent small = export(SPACE_AGE, plan(SPACE_AGE).perMinute("automation-science-pack", 60)
                .perMinute("logistic-science-pack", 60).build(), LayoutArrangement.CHAIN).content();
        BlueprintContent large = export(SPACE_AGE, plan(SPACE_AGE).perMinute("automation-science-pack", 30).perMinute("logistic-science-pack", 30)
                .perMinute("chemical-science-pack", 30).build(), LayoutArrangement.CHAIN).content();

        assertThat(small.width() * small.height()).isLessThan(1800);
        assertThat(large.width() * large.height()).isLessThan(4500);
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
        assertThat(exported.content().width() * exported.content().height()).isLessThan(60_000);
        assertThat(exported.ports()).filteredOn(p -> !p.isInput()).extracting(Port::itemId).containsAll(plan.targets().stream().map(ProductionTarget::itemId).toList());
        // Checks the power, the pipes and what every inserter reaches; the first packs would take far too long.
        game(SPACE_AGE, plan, exported).run(10, 1);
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
        ExportedBlueprint furnaces = exporter.export(VANILLA_2, plan, layout, "Test", PoleChoice.DEFAULT, FactoryPart.SMELTING);
        ExportedBlueprint rest = exporter.export(VANILLA_2, plan, layout, "Test", PoleChoice.DEFAULT, FactoryPart.WITHOUT_SMELTING);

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

        assertThatThrownBy(() -> exporter.export(SPACE_AGE, plan, layout, "Test", PoleChoice.DEFAULT, FactoryPart.SMELTING))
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
}
