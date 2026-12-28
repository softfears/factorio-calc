package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintContent.MachineGroup;
import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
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
import com.factorioplanner.production.LogisticsSettings;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.recipe.Ingredient;
import com.factorioplanner.recipe.Product;
import com.factorioplanner.recipe.Recipe;
import com.factorioplanner.recipe.RecipeKind;
import com.factorioplanner.support.GameSimulation;
import com.fasterxml.jackson.databind.JsonNode;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import static com.factorioplanner.blueprint.ExportedGames.assertWorks;
import static com.factorioplanner.blueprint.ExportedGames.game;
import static com.factorioplanner.blueprint.ExportedGames.json;
import static com.factorioplanner.blueprint.ExportedGames.layout;
import static com.factorioplanner.support.Datasets.SPACE_AGE;
import static com.factorioplanner.support.Datasets.VANILLA_1;
import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;

/** Blueprints with a main bus are read back and played by {@link GameSimulation}. */
class MainBusExportTest {

    private static final int LARGEST_GROUP = 4;
    private static final int GAP = 2;
    private static final int SOUTH = 8;

    private final BlueprintExporter exporter = ExportedGames.exporter();

    private ExportedBlueprint export(GameDataset dataset, ProductionPlan plan, FactoryLayout layout, PoleChoice poles, FactoryPart part) {
        return exporter.export(dataset, plan, layout, "Test", poles, part, FactoryStyle.MAIN_BUS);
    }

    private ExportedBlueprint export(GameDataset dataset, ProductionPlan plan) {
        return export(dataset, plan, layout(dataset, plan, LayoutArrangement.MAIN_BUS), PoleChoice.DEFAULT, FactoryPart.ALL);
    }

    private static ProductionPlan threePacks(GameDataset dataset) {
        return plan(dataset).perMinute("automation-science-pack", 30).perMinute("logistic-science-pack", 30)
                .perMinute("chemical-science-pack", 30).build();
    }

    // --- production ------------------------------------------------------------------------------

    /** Many areas, items shared by several of them, oil and by-products. */
    @Test
    void scienceFactoryWorks() {
        ProductionPlan plan = threePacks(VANILLA_2);
        assertWorks(plan, game(VANILLA_2, plan, export(VANILLA_2, plan)), 2400);
    }

    @Test
    void platesCanComeFromElsewhere() {
        ProductionPlan plan = plan(VANILLA_2).perMinute("automation-science-pack", 60).perMinute("logistic-science-pack", 60).separateSmelting().build();
        ExportedBlueprint exported = export(VANILLA_2, plan, layout(VANILLA_2, plan, LayoutArrangement.MAIN_BUS), PoleChoice.DEFAULT, FactoryPart.WITHOUT_SMELTING);

        assertThat(exported.content().machines()).extracting(MachineGroup::machineId).isNotEmpty().doesNotContain("stone-furnace");
        assertThat(exported.ports()).filteredOn(Port::isInput).extracting(Port::itemId).containsOnly("iron-plate", "copper-plate");
        assertWorks(plan, game(VANILLA_2, plan, exported), 1200);
    }

    /** One belt is not enough, so branches take from the last one and the others fill it up. */
    @ParameterizedTest
    @CsvSource({"transport-belt, true", "turbo-transport-belt, false"})
    void itemCanHaveManyBelts(String beltId, boolean needsMany) {
        ProductionPlan plan = plan(SPACE_AGE).perSecond("electronic-circuit", 20).build();
        FactoryLayout layout = new BeltChanger().change(SPACE_AGE, plan, layout(SPACE_AGE, plan, LayoutArrangement.MAIN_BUS), beltId);
        ExportedBlueprint exported = export(SPACE_AGE, plan, layout, PoleChoice.DEFAULT, FactoryPart.ALL);

        assertThat(exported.ports().stream().filter(p -> p.itemId().equals("copper-ore")).count() > 1).isEqualTo(needsMany);
        assertThat(entities(exported).filter(MainBusExportTest::isBelt)).allMatch(e -> name(e).equals(beltId));
        assertWorks(plan, game(SPACE_AGE, plan, exported), 1200);
    }

    /** Steel furnaces empty one side of the iron belts. The machines for circuits then need two branches to get enough. */
    @Test
    void largeAreaGetsEnoughFromHalfEmptyBelts() {
        ProductionPlan plan = plan(VANILLA_2).perSecond("steel-plate", 3).perSecond("electronic-circuit", 24).build();

        assertWorks(plan, game(VANILLA_2, plan, export(VANILLA_2, plan)), 2700);
    }

    @Test
    void oldGameGetsItsOwnFormat() {
        ProductionPlan plan = plan(VANILLA_1).perMinute("advanced-circuit", 30).build();
        ExportedBlueprint exported = export(VANILLA_1, plan);

        assertThat(json(exported).path("version").asLong() >>> 48).isEqualTo(1);
        assertWorks(plan, game(VANILLA_1, plan, exported), 1200);
    }

    @ParameterizedTest
    @ValueSource(strings = {"small-electric-pole", "substation"})
    void playerChoosesThePoles(String poleId) {
        ProductionPlan plan = plan(SPACE_AGE).perMinute("automation-science-pack", 60).perMinute("logistic-science-pack", 60).build();
        ExportedBlueprint exported = export(SPACE_AGE, plan, layout(SPACE_AGE, plan, LayoutArrangement.MAIN_BUS), new PoleChoice(poleId, null), FactoryPart.ALL);

        assertThat(entities(exported).map(MainBusExportTest::name).filter(n -> n.endsWith("pole") || n.equals("substation"))).isNotEmpty().containsOnly(poleId);
        assertWorks(plan, game(SPACE_AGE, plan, exported), 2400);
    }

    /** The drawing decides what is made, not how it stands in the game. */
    @Test
    void factoryDrawnWithoutABusCanGetOne() {
        ProductionPlan plan = plan(SPACE_AGE).perMinute("logistic-science-pack", 60).build();
        ExportedBlueprint exported = export(SPACE_AGE, plan, layout(SPACE_AGE, plan, LayoutArrangement.CHAIN), PoleChoice.DEFAULT, FactoryPart.ALL);

        assertHasBusShape(exported);
        assertWorks(plan, game(SPACE_AGE, plan, exported), 1800);
    }

    @Test
    void closedLoopWarnsThePlayer() {
        ProductionPlan plan = plan(SPACE_AGE).perMinute("uranium-235", 5).recipe("uranium-235", "kovarex-enrichment-process").build();
        ExportedBlueprint exported = export(SPACE_AGE, plan);
        game(SPACE_AGE, plan, exported);

        assertThat(exported.warnings()).anyMatch(w -> w.startsWith("Obieg zamknięty") && w.contains("Uranium-235"));
    }

    @Test
    void samePlanGivesTheSameBlueprint() {
        ProductionPlan plan = threePacks(VANILLA_2);

        assertThat(export(VANILLA_2, plan).text()).isEqualTo(export(VANILLA_2, plan).text());
    }

    // --- shape -----------------------------------------------------------------------------------

    @Test
    void beltsRunInGroupsBesideTheMachines() {
        assertHasBusShape(export(VANILLA_2, threePacks(VANILLA_2)));
        assertHasBusShape(export(SPACE_AGE, plan(SPACE_AGE).perSecond("electronic-circuit", 40).build()));
    }

    /** Building the simulation checks collisions, underground belts, pipes and power. */
    @Test
    void allPacksOfTheFirstPlanetFit() {
        ProductionPlan plan = Stream.of("automation", "logistic", "military", "chemical", "production", "utility")
                .reduce(plan(VANILLA_2), (p, pack) -> p.perMinute(pack + "-science-pack", 60), (a, b) -> a)
                .logistics(new LogisticsSettings("fast-transport-belt", null, null, null, null)).build();
        ExportedBlueprint exported = export(VANILLA_2, plan);
        game(VANILLA_2, plan, exported);

        assertThat(exported.ports()).filteredOn(p -> !p.isInput()).extracting(Port::itemId)
                .containsAll(plan.targets().stream().map(t -> t.itemId()).toList());
        assertHasBusShape(exported);
    }

    /** Space Age has all recipes of the plain game 2.1. */
    static Stream<GameDataset> datasets() {
        return Stream.of(SPACE_AGE, VANILLA_1);
    }

    /** Whatever the recipe, its area must be connected to the bus. */
    @ParameterizedTest
    @MethodSource("datasets")
    void everyRecipeFitsBesideABus(GameDataset dataset) {
        SoftAssertions.assertSoftly(softly -> {
            for (Recipe recipe : dataset.recipes()) {
                // Eight solid ingredients do not fit beside one row.
                if (recipe.kind() != RecipeKind.CRAFTING || recipe.id().equals("spidertron")) {
                    continue;
                }
                Product made = recipe.products().stream().max(Comparator.comparingDouble(p -> p.amount() - p.catalyst())).orElseThrow();
                String product = made.item();
                ProductionPlan plan = plan(dataset).perSecond(product, 3 * made.amount() / recipe.seconds()).recipe(product, recipe.id())
                        .imported(recipe.ingredients().stream().map(Ingredient::item).filter(i -> !i.equals(product)).toArray(String[]::new)).build();
                softly.assertThatCode(() -> {
                    ExportedBlueprint exported = export(dataset, plan);
                    game(dataset, plan, exported).run(0, 1);
                    assertThat(exported.omissions()).extracting(Omission::reason).doesNotContain(Reason.TOO_MANY_ITEMS);
                }).as(dataset.id() + " " + recipe.id()).doesNotThrowAnyException();
            }
        });
    }

    /** Reads the bus from the buildings: columns left of every machine in which belts lead south for a longer way. */
    private static void assertHasBusShape(ExportedBlueprint exported) {
        List<JsonNode> entities = entities(exported).toList();
        double machines = entities.stream().filter(e -> name(e).contains("assembling-machine") || name(e).contains("furnace")
                || name(e).equals("chemical-plant") || name(e).equals("oil-refinery")).mapToDouble(e -> e.at("/position/x").asDouble() - reach(e)).min().orElseThrow();
        List<JsonNode> belts = entities.stream().filter(MainBusExportTest::isBelt).filter(e -> e.at("/position/x").asDouble() < machines).toList();
        List<JsonNode> signs = entities.stream().filter(e -> name(e).equals("display-panel")).toList();
        double left = entities.stream().mapToDouble(MainBusExportTest::x).min().orElseThrow();
        double top = entities.stream().mapToDouble(MainBusExportTest::y).min().orElseThrow();
        double bottom = entities.stream().mapToDouble(MainBusExportTest::y).max().orElseThrow();

        assertThat(signs).isNotEmpty();
        List<Port> solids = exported.ports().stream().filter(p -> belts.stream().anyMatch(b -> isAt(b, p.x() + left, p.y() + top))).toList();
        assertThat(solids).anyMatch(Port::isInput).anyMatch(p -> !p.isInput());
        assertThat(exported.ports()).allSatisfy(p -> {
            assertThat(p.x() + left).as("column of " + p.itemId()).isLessThan(machines - 1);
            assertThat(p.y() + top).as("row of " + p.itemId()).isEqualTo(p.isInput() ? top : bottom);
        });
        // Belts that go south stand in groups with room for branches between them. Single tiles there lead from one group to the next.
        Set<List<Double>> south = belts.stream().filter(b -> b.path("direction").asInt() == SOUTH).map(b -> List.of(x(b), y(b))).collect(Collectors.toSet());
        belts.stream().filter(b -> south.contains(List.of(x(b), y(b) - 1)) && south.contains(List.of(x(b), y(b) + 1))).collect(Collectors.groupingBy(MainBusExportTest::y,
                Collectors.mapping(MainBusExportTest::x, Collectors.toCollection(TreeSet::new)))).forEach((row, columns) ->
                assertThat(groups(columns)).as("groups in row " + row + ": " + columns).allMatch(g -> g <= LARGEST_GROUP));
        Set<Double> starts = solids.stream().filter(Port::isInput).map(p -> p.x() + left).collect(Collectors.toCollection(TreeSet::new));
        double previous = Double.NEGATIVE_INFINITY;
        for (double column : starts) {
            assertThat(column - previous).as("columns " + starts).satisfiesAnyOf(d -> assertThat(d).isEqualTo(1), d -> assertThat(d).isGreaterThan(GAP));
            previous = column;
        }
    }

    /** Sizes of groups of neighbouring columns. */
    private static List<Integer> groups(TreeSet<Double> columns) {
        List<Integer> sizes = new ArrayList<>();
        double previous = Double.NEGATIVE_INFINITY;
        for (double column : columns) {
            if (column - previous == 1) {
                sizes.set(sizes.size() - 1, sizes.getLast() + 1);
            } else {
                sizes.add(1);
            }
            previous = column;
        }
        return sizes;
    }

    private static Stream<JsonNode> entities(ExportedBlueprint exported) {
        return StreamSupport.stream(json(exported).path("entities").spliterator(), false);
    }

    private static String name(JsonNode entity) {
        return entity.path("name").asText();
    }

    private static boolean isBelt(JsonNode entity) {
        return name(entity).endsWith("transport-belt");
    }

    private static double reach(JsonNode machine) {
        return name(machine).equals("oil-refinery") ? 2.5 : name(machine).endsWith("-furnace") && !name(machine).startsWith("electric") ? 1 : 1.5;
    }

    private static double x(JsonNode entity) {
        return Math.floor(entity.at("/position/x").asDouble());
    }

    private static double y(JsonNode entity) {
        return Math.floor(entity.at("/position/y").asDouble());
    }

    private static boolean isAt(JsonNode entity, double x, double y) {
        return x(entity) == x && y(entity) == y;
    }
}
