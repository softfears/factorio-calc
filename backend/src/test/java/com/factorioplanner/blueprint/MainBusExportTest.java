package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintContent.MachineGroup;
import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.construction.ConstructedFactory.Omission;
import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.ConstructedFactory.Reason;
import com.factorioplanner.construction.FactoryBuilder.PoleChoice;
import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.factory.BeltChanger;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.Compactness;
import com.factorioplanner.production.BusDirection;
import com.factorioplanner.production.BusSide;
import com.factorioplanner.production.LogisticsSettings;
import com.factorioplanner.production.PackBlockStyle;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.Smelting;
import com.factorioplanner.recipe.Ingredient;
import com.factorioplanner.recipe.Product;
import com.factorioplanner.recipe.Recipe;
import com.factorioplanner.recipe.RecipeKind;
import com.factorioplanner.simulation.GameSimulation;
import com.factorioplanner.support.Plans;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import static com.factorioplanner.blueprint.ExportedGames.assertWorks;
import static com.factorioplanner.blueprint.ExportedGames.exporter;
import static com.factorioplanner.blueprint.ExportedGames.game;
import static com.factorioplanner.blueprint.ExportedGames.json;
import static com.factorioplanner.blueprint.ExportedGames.layout;
import static com.factorioplanner.support.Datasets.SPACE_AGE;
import static com.factorioplanner.support.Datasets.VANILLA_1;
import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.withinPercentage;

/** Blueprints with a main bus are read back and played by {@link GameSimulation}. */
class MainBusExportTest {

    private static final int GAP = 2;
    private static final int SOUTH = 8;
    /** Rows above the machines for packs in which belts already spread to them. */
    private static final int PACK_BELTS = 10;

    private final BlueprintExporter exporter = ExportedGames.exporter();

    private ExportedBlueprint export(GameDataset dataset, ProductionPlan plan, FactoryLayout layout, PoleChoice poles, FactoryPart part) {
        return exporter.export(dataset, plan, layout, "Test", poles, part, FactoryStyle.MAIN_BUS);
    }

    private ExportedBlueprint export(GameDataset dataset, ProductionPlan plan) {
        return export(dataset, plan, layout(dataset, plan, LayoutArrangement.MAIN_BUS), PoleChoice.DEFAULT, FactoryPart.ALL);
    }

    private static ProductionPlan threePacks(GameDataset dataset, BusSide side) {
        return plan(dataset).perMinute("automation-science-pack", 30).perMinute("logistic-science-pack", 30)
                .perMinute("chemical-science-pack", 30).logistics(on(side, null)).build();
    }

    private static ProductionPlan threePacks(Compactness compactness) {
        return threePacks(null, compactness);
    }

    private static ProductionPlan threePacks(BusSide side, Compactness compactness) {
        return plan(VANILLA_2).perMinute("automation-science-pack", 30).perMinute("logistic-science-pack", 30).perMinute("chemical-science-pack", 30)
                .logistics(new LogisticsSettings(null, null, null, null, side, compactness, null, null)).build();
    }

    private static LogisticsSettings on(BusSide side, String beltId) {
        return new LogisticsSettings(beltId, null, null, null, side, null, null, null);
    }

    // --- production ------------------------------------------------------------------------------

    /** Many areas, items shared by several of them, oil and by-products. */
    @ParameterizedTest
    @EnumSource(BusSide.class)
    void scienceFactoryWorks(BusSide side) {
        ProductionPlan plan = threePacks(VANILLA_2, side);
        assertWorks(plan, game(VANILLA_2, plan, export(VANILLA_2, plan)), 2400);
    }

    @ParameterizedTest
    @EnumSource(Compactness.class)
    void everyCompactnessWorks(Compactness compactness) {
        ProductionPlan plan = threePacks(compactness);
        ExportedBlueprint exported = export(VANILLA_2, plan);

        assertHasBusShape(exported, plan);
        assertWorks(plan, game(VANILLA_2, plan, exported), 2400);
    }

    @Test
    void platesCanComeFromElsewhere() {
        ProductionPlan plan = plan(VANILLA_2).perMinute("automation-science-pack", 60).perMinute("logistic-science-pack", 60).separateSmelting().build();
        ExportedBlueprint exported = export(VANILLA_2, plan, layout(VANILLA_2, plan, LayoutArrangement.MAIN_BUS), PoleChoice.DEFAULT, FactoryPart.WITHOUT_SMELTING);

        assertThat(exported.content().machines()).extracting(MachineGroup::machineId).isNotEmpty().doesNotContain("stone-furnace");
        assertThat(exported.ports()).filteredOn(Port::isInput).extracting(Port::itemId).containsOnly("iron-plate", "copper-plate");
        assertWorks(plan, game(VANILLA_2, plan, exported), 1200);
    }

    /** In the game the machines for cables took all copper that there was, and the automation science packs stopped first. */
    @ParameterizedTest
    @EnumSource(value = Compactness.class, names = {"TIGHT", "TIGHTEST"})
    void simplePacksGoOnWhenCopperRunsShort(Compactness compactness) {
        ProductionPlan plan = plan(VANILLA_2).perMinute("automation-science-pack", 60).perSecond("electronic-circuit", 20).separateSmelting()
                .logistics(new LogisticsSettings("fast-transport-belt", null, null, null, BusSide.BOTH, compactness, null, null)).build();
        ExportedBlueprint exported = export(VANILLA_2, plan, layout(VANILLA_2, plan, LayoutArrangement.MAIN_BUS), PoleChoice.DEFAULT, FactoryPart.WITHOUT_SMELTING);
        GameSimulation game = new GameSimulation(VANILLA_2, plan, json(exported));
        List<Port> copper = exported.ports().stream().filter(p -> p.itemId().equals("copper-plate")).toList();
        assertThat(copper).hasSizeGreaterThan(1);
        for (Port port : exported.ports()) {
            if (!port.isInput()) {
                game.collect(port.itemId(), port.x() + game.left(), port.y() + game.top());
            } else if (!copper.contains(port) || port.equals(copper.getFirst())) {
                game.supply(port.itemId(), port.x() + game.left(), port.y() + game.top());
            }
        }

        assertThat(game.run(900, 600).get("automation-science-pack")).isGreaterThanOrEqualTo(1);
    }

    /**
     * Productivity modules came last on the bus and got no advanced circuits as soon as those ran short. Meanwhile electric furnaces
     * filled their belts, and there were no production science packs for an hour.
     */
    @Test
    void ingredientsOfAPackShareScarceCircuits() {
        ProductionPlan plan = plan(VANILLA_2).perMinute("automation-science-pack", 60).perMinute("logistic-science-pack", 60)
                .perMinute("chemical-science-pack", 60).perMinute("production-science-pack", 60).separateSmelting()
                .logistics(on(BusSide.BOTH, "fast-transport-belt")).build();
        ExportedBlueprint exported = export(VANILLA_2, plan, layout(VANILLA_2, plan, LayoutArrangement.MAIN_BUS), PoleChoice.DEFAULT, FactoryPart.WITHOUT_SMELTING);
        JsonNode blueprint = json(exported);
        // The slower machine of the same size makes a third less.
        StreamSupport.stream(blueprint.path("entities").spliterator(), false).filter(e -> e.path("recipe").asText().equals("advanced-circuit"))
                .forEach(e -> ((ObjectNode) e).put("name", "assembling-machine-1"));
        GameSimulation game = new GameSimulation(VANILLA_2, plan, blueprint);
        for (Port port : exported.ports()) {
            if (port.isInput()) {
                game.supply(port.itemId(), port.x() + game.left(), port.y() + game.top());
            } else {
                game.collect(port.itemId(), port.x() + game.left(), port.y() + game.top());
            }
        }

        game.run(600, 900);

        Map<String, Double> made = game.crafts(900);
        assertThat(made.get("productivity-module")).isGreaterThan(made.get("electric-furnace") * 0.8);
        assertThat(made.get("production-science-pack")).isPositive();
    }

    /**
     * Machines for electric engine units got half of all engine units until their long belt was full. They need a quarter, and chemical
     * science packs stood at three quarters of the plan for that long, in a large factory for most of an hour.
     */
    @Test
    void smallUserDoesNotTakeHalfOfAScarceItem() {
        ProductionPlan plan = plan(VANILLA_2).perMinute("chemical-science-pack", 30).perMinute("utility-science-pack", 30).separateSmelting().build();
        ExportedBlueprint exported = export(VANILLA_2, plan, layout(VANILLA_2, plan, LayoutArrangement.MAIN_BUS), PoleChoice.DEFAULT, FactoryPart.WITHOUT_SMELTING);

        assertThat(game(VANILLA_2, plan, exported).run(600, 600).get("chemical-science-pack")).isGreaterThan(0.95 * 30 / 60);
    }

    /** In the game crackers used up the heavy oil, and without lubricant all packs fell to four fifths of the plan. */
    @ParameterizedTest
    @EnumSource(FactoryStyle.class)
    void lubricantComesBeforeCracking(FactoryStyle style) {
        ProductionPlan plan = plan(VANILLA_2).perMinute("chemical-science-pack", 30).perMinute("utility-science-pack", 30).separateSmelting().build();
        FactoryLayout layout = layout(VANILLA_2, plan, style == FactoryStyle.MAIN_BUS ? LayoutArrangement.MAIN_BUS : LayoutArrangement.CHAIN);
        ExportedBlueprint exported = exporter().export(VANILLA_2, plan, layout, "Test", PoleChoice.DEFAULT, FactoryPart.WITHOUT_SMELTING, style);

        GameSimulation game = game(VANILLA_2, plan, exported);

        assertThat(game.sharePipe("heavy-oil", "heavy-oil-cracking", "heavy-oil-cracking")).isTrue();
        assertThat(game.sharePipe("heavy-oil", "lubricant", "heavy-oil-cracking")).isFalse();
    }

    /** Drills along one side of a belt fill only half of it. */
    @Test
    void oneSideOfABeltBringsEnoughCoal() {
        ProductionPlan plan = plan(VANILLA_2).perMinute("military-science-pack", 200).separateSmelting()
                .logistics(on(BusSide.BOTH, "fast-transport-belt")).build();
        ExportedBlueprint exported = export(VANILLA_2, plan, layout(VANILLA_2, plan, LayoutArrangement.MAIN_BUS), PoleChoice.DEFAULT, FactoryPart.WITHOUT_SMELTING);

        assertThat(exported.ports()).filteredOn(p -> p.itemId().equals("coal")).hasSize(2).allMatch(p -> p.perSecond() <= 15);
    }

    /** One belt is not enough, so branches take from the last one and the others fill it up. Ore counts on one side of a belt. */
    @ParameterizedTest
    @CsvSource({"transport-belt, 20, true", "turbo-transport-belt, 12, false"})
    void itemCanHaveManyBelts(String beltId, int perSecond, boolean needsMany) {
        ProductionPlan plan = plan(SPACE_AGE).perSecond("electronic-circuit", perSecond).build();
        FactoryLayout layout = new BeltChanger().change(SPACE_AGE, plan, layout(SPACE_AGE, plan, LayoutArrangement.MAIN_BUS), beltId);
        ExportedBlueprint exported = export(SPACE_AGE, plan, layout, PoleChoice.DEFAULT, FactoryPart.ALL);

        assertThat(exported.ports().stream().filter(p -> p.itemId().equals("copper-ore")).count() > 1).isEqualTo(needsMany);
        assertThat(entities(exported).filter(MainBusExportTest::isBelt)).allMatch(e -> name(e).equals(beltId));
        assertWorks(plan, game(SPACE_AGE, plan, exported), 1200);
    }

    /** A wide bus with consumers on both sides must avoid moving the same material across the bus twice. */
    @Test
    void wideBusAvoidsRepeatedRefillCascades() {
        ProductionPlan plan = Stream.of("automation", "logistic", "military", "chemical", "production", "utility")
                .reduce(plan(VANILLA_2), (p, pack) -> p.perMinute(pack + "-science-pack", 120), (a, b) -> a)
                .separateSmelting().logistics(on(BusSide.BOTH, "fast-transport-belt")).build();
        ExportedBlueprint exported = export(VANILLA_2, plan, layout(VANILLA_2, plan, LayoutArrangement.MAIN_BUS),
                PoleChoice.DEFAULT, FactoryPart.WITHOUT_SMELTING);
        long splitters = entities(exported).filter(e -> name(e).endsWith("splitter")).count();
        assertThat(splitters).isLessThan(625); // 672 before refilling towards the next branch
        GameSimulation game = game(VANILLA_2, plan, exported);
        Map<String, Double> made = game.run(3600, 600);
        plan.targets().forEach(t -> assertThat(made.getOrDefault(t.itemId(), 0.0)).as(t.itemId()).isGreaterThanOrEqualTo(t.perSecond() * 0.95));
    }

    /** Two, three and four belts have different balancers. Larger numbers stand in groups that are balanced less exactly. */
    @ParameterizedTest
    @CsvSource({"electronic-circuit, 14, 2", "electronic-circuit, 20, 3", "electronic-circuit, 26, 4", "electronic-circuit, 38, 6", "copper-cable, 85, 8"})
    void beltsOfAnItemCarryEqualShares(String itemId, int perSecond, int belts) {
        ProductionPlan plan = plan(VANILLA_2).perSecond(itemId, perSecond).build();
        ExportedBlueprint exported = export(VANILLA_2, plan);
        GameSimulation game = game(VANILLA_2, plan, exported);
        game.run(1200, 300);

        List<Integer> arrived = exported.ports().stream().filter(p -> !p.isInput()).map(p -> game.arrivedAt(p.x() + game.left(), p.y() + game.top())).toList();
        // Every area needs whole machines, so together they may make a little more than planned.
        double average = arrived.stream().mapToInt(n -> n).sum() / 300.0 / belts;
        assertThat(average).isBetween(0.95 * perSecond / belts, 1.1 * perSecond / belts);
        assertThat(arrived).hasSize(belts).allSatisfy(n -> assertThat(n / 300.0).isCloseTo(average, withinPercentage(belts > 4 ? 15 : 5)));
    }

    /** Machines empty one side of a belt first. Unless branches take from both sides, the other one stands and a tenth is missing. */
    @Test
    void bothSidesOfFullBeltsAreUsed() {
        ProductionPlan plan = plan(VANILLA_2).perSecond("electronic-circuit", 60).build();

        assertWorks(plan, game(VANILLA_2, plan, export(VANILLA_2, plan)), 1200);
    }

    /** Steel furnaces empty one side of the iron belts. The machines for circuits then need two branches to get enough. */
    @ParameterizedTest
    @EnumSource(value = BusSide.class, names = {"RIGHT", "BOTH"})
    void largeAreaGetsEnoughFromHalfEmptyBelts(BusSide side) {
        ProductionPlan plan = plan(VANILLA_2).perSecond("steel-plate", 3).perSecond("electronic-circuit", 24).logistics(on(side, null)).build();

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

        assertHasBusShape(exported, plan);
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
        ProductionPlan plan = threePacks(VANILLA_2, BusSide.BOTH);

        assertThat(export(VANILLA_2, plan).text()).isEqualTo(export(VANILLA_2, plan).text());
    }

    /** Every area, pipe and splitter also has to work after the turn, and the bus runs from left to right. */
    @Test
    void horizontalBusWorks() {
        ProductionPlan plan = plan(VANILLA_2).perMinute("automation-science-pack", 30).perMinute("logistic-science-pack", 30).perMinute("chemical-science-pack", 30)
                .logistics(new LogisticsSettings(null, null, null, null, null, null, null, BusDirection.HORIZONTAL)).build();
        ExportedBlueprint exported = export(VANILLA_2, plan);
        List<Integer> upright = ExportedGames.size(export(VANILLA_2, threePacks(VANILLA_2, BusSide.BOTH)));

        assertThat(ExportedGames.size(exported)).isEqualTo(upright.reversed());
        assertThat(exported.ports()).filteredOn(Port::isInput).extracting(Port::edge).containsOnly(Edge.WEST);
        assertThat(exported.ports()).filteredOn(p -> !p.isInput()).extracting(Port::edge).containsOnly(Edge.EAST);
        assertWorks(plan, game(VANILLA_2, plan, exported), 2400);
    }

    // --- shape -----------------------------------------------------------------------------------

    @ParameterizedTest
    @EnumSource(BusSide.class)
    void beltsRunInGroupsBesideTheMachines(BusSide side) {
        ProductionPlan packs = threePacks(VANILLA_2, side);
        assertHasBusShape(export(VANILLA_2, packs), packs);
        ProductionPlan circuits = plan(SPACE_AGE).perSecond("electronic-circuit", 40).logistics(on(side, null)).build();
        assertHasBusShape(export(SPACE_AGE, circuits), circuits);
    }

    /** With all areas beside the bus. In a tight factory they also stand one behind another, which shortens a one-sided bus as well. */
    @Test
    void areasOnBothSidesMakeTheBusMuchShorter() {
        int oneSided = export(VANILLA_2, threePacks(BusSide.RIGHT, Compactness.NORMAL)).content().height();

        assertThat(export(VANILLA_2, threePacks(BusSide.BOTH, Compactness.NORMAL)).content().height()).isLessThan(oneSided * 2 / 3);
    }

    @Test
    void everyStepOfCompactnessTakesLessRoom() {
        // With some room around, which matters more for a long narrow factory.
        List<Integer> rooms = Stream.of(Compactness.values()).map(c -> export(VANILLA_2, threePacks(c)).content()).map(c -> (c.width() + 30) * (c.height() + 30)).toList();

        assertThat(rooms).isSortedAccordingTo(Comparator.reverseOrder());
        assertThat(rooms.getLast()).isLessThan(rooms.getFirst() * 7 / 10);
    }

    /** All packs are made below everything else, in one block without empty strips in it. */
    @ParameterizedTest
    @EnumSource(value = PackBlockStyle.class, mode = EnumSource.Mode.EXCLUDE, names = "FACTORIES")
    void machinesForPacksStandTogetherAtTheEnd(PackBlockStyle style) {
        ProductionPlan plan = plan(VANILLA_2).perMinute("automation-science-pack", 30).perMinute("logistic-science-pack", 30).perMinute("chemical-science-pack", 30)
                .logistics(new LogisticsSettings(null, null, null, null, null, null, style, null)).build();
        ExportedBlueprint exported = export(VANILLA_2, plan);
        List<JsonNode> machines = entities(exported).filter(e -> e.has("recipe") || name(e).endsWith("-furnace")).toList();
        List<JsonNode> packs = machines.stream().filter(MainBusExportTest::makesPacks).toList();
        double firstRow = packs.stream().mapToDouble(MainBusExportTest::y).min().orElseThrow();
        double lastRow = packs.stream().mapToDouble(MainBusExportTest::y).max().orElseThrow();
        Set<Double> rows = packs.stream().map(MainBusExportTest::y).collect(Collectors.toCollection(TreeSet::new));

        assertThat(machines).filteredOn(e -> !packs.contains(e)).allSatisfy(e -> assertThat(y(e) + 1).isLessThan(firstRow - 1));
        double previous = firstRow;
        for (double row : rows) {
            assertThat(row - previous).as("rows of machines " + rows).isLessThanOrEqualTo(14);
            previous = row;
        }
        assertThat(exported.content().height() - (lastRow - entities(exported).mapToDouble(MainBusExportTest::y).min().orElseThrow())).as("rows below the packs").isLessThan(14);
        assertWorks(plan, game(VANILLA_2, plan, exported), 2400);
    }

    /** Red and green packs come from one factory with its own gears. Only what others need too travels on the bus. */
    @ParameterizedTest
    @EnumSource(value = BusSide.class)
    void packsAreMadeInFactoriesBesideTheBus(BusSide side) {
        ProductionPlan plan = plan(VANILLA_2).perMinute("automation-science-pack", 30).perMinute("logistic-science-pack", 30).perMinute("chemical-science-pack", 30)
                .logistics(new LogisticsSettings(null, null, null, null, side, null, PackBlockStyle.FACTORIES, null)).build();
        ExportedBlueprint exported = export(VANILLA_2, plan);
        List<JsonNode> firstFactory = making(exported, "automation-science-pack", "logistic-science-pack", "inserter", "transport-belt");
        List<JsonNode> gears = making(exported, "iron-gear-wheel");
        List<JsonNode> engines = making(exported, "engine-unit", "pipe", "chemical-science-pack");

        assertThat(firstFactory).allSatisfy(e -> assertThat(firstFactory).allMatch(other -> isNear(e, other)));
        assertThat(gears).anyMatch(e -> firstFactory.stream().allMatch(other -> isNear(e, other)));
        assertThat(gears).anyMatch(e -> engines.stream().allMatch(other -> isNear(e, other)));
        assertWorks(plan, game(VANILLA_2, plan, exported), 2400);
    }

    private static List<JsonNode> making(ExportedBlueprint exported, String... recipes) {
        return entities(exported).filter(e -> List.of(recipes).contains(e.path("recipe").asText())).toList();
    }

    private static boolean isNear(JsonNode first, JsonNode second) {
        return Math.abs(x(first) - x(second)) < 40 && Math.abs(y(first) - y(second)) < 40;
    }

    /** Gas goes down to the bus in the same column in which water comes to the next area, one row further. */
    @Test
    void pipesOfNeighbouringAreasDoNotTouch() {
        Plans plan = plan(VANILLA_2).machine("crafting", "assembling-machine-2").smelting(Smelting.CENTRE_NORTH)
                .logistics(new LogisticsSettings("fast-transport-belt", null, null, null, BusSide.LEFT, Compactness.TIGHT, null, BusDirection.HORIZONTAL));
        List.of("automation", "logistic", "military", "chemical").forEach(pack -> plan.perMinute(pack + "-science-pack", 200));
        ProductionPlan built = plan.perMinute("uranium-fuel-cell", 1).build();

        game(VANILLA_2, built, export(VANILLA_2, built));
    }

    /** Building the simulation checks collisions, underground belts, pipes and power. */
    @Test
    void allPacksOfTheFirstPlanetFit() {
        ProductionPlan plan = Stream.of("automation", "logistic", "military", "chemical", "production", "utility")
                .reduce(plan(VANILLA_2), (p, pack) -> p.perMinute(pack + "-science-pack", 60), (a, b) -> a)
                .logistics(on(BusSide.BOTH, "fast-transport-belt")).build();
        ExportedBlueprint exported = export(VANILLA_2, plan);
        game(VANILLA_2, plan, exported);

        assertThat(exported.ports()).filteredOn(p -> !p.isInput()).extracting(Port::itemId)
                .containsAll(plan.targets().stream().map(t -> t.itemId()).toList());
        assertHasBusShape(exported, plan);
    }

    /** Space Age has all recipes of the plain game 2.1. */
    static Stream<Arguments> datasets() {
        return Stream.of(Arguments.of(SPACE_AGE, BusSide.LEFT), Arguments.of(VANILLA_1, BusSide.RIGHT));
    }

    /** Whatever the recipe, its area must be connected to the bus. */
    @ParameterizedTest
    @MethodSource("datasets")
    void everyRecipeFitsBesideABus(GameDataset dataset, BusSide side) {
        SoftAssertions.assertSoftly(softly -> {
            for (Recipe recipe : dataset.recipes()) {
                // Eight solid ingredients do not fit beside one row.
                if (recipe.kind() != RecipeKind.CRAFTING || recipe.id().equals("spidertron")) {
                    continue;
                }
                Product made = recipe.products().stream().max(Comparator.comparingDouble(p -> p.amount() - p.catalyst())).orElseThrow();
                String product = made.item();
                ProductionPlan plan = plan(dataset).perSecond(product, 3 * made.amount() / recipe.seconds()).recipe(product, recipe.id())
                        .imported(recipe.ingredients().stream().map(Ingredient::item).filter(i -> !i.equals(product)).toArray(String[]::new)).logistics(on(side, null)).build();
                softly.assertThatCode(() -> {
                    ExportedBlueprint exported = export(dataset, plan);
                    game(dataset, plan, exported).run(0, 1);
                    assertThat(exported.omissions()).extracting(Omission::reason).doesNotContain(Reason.TOO_MANY_ITEMS);
                }).as(dataset.id() + " " + recipe.id()).doesNotThrowAnyException();
            }
        });
    }

    /** Reads the bus from the buildings: the columns between the machines on its two sides, in which belts lead south for a longer way. */
    private static void assertHasBusShape(ExportedBlueprint exported, ProductionPlan plan) {
        List<JsonNode> entities = entities(exported).toList();
        List<JsonNode> machines = entities.stream().filter(e -> name(e).contains("assembling-machine") || name(e).contains("furnace")
                || name(e).equals("chemical-plant") || name(e).equals("oil-refinery")).toList();
        double corner = entities.stream().mapToDouble(MainBusExportTest::x).min().orElseThrow();
        // The machines for packs stand right below the bus.
        double end = machines.stream().filter(MainBusExportTest::makesPacks).mapToDouble(MainBusExportTest::y).min().orElse(Double.POSITIVE_INFINITY);
        machines = machines.stream().filter(e -> !makesPacks(e)).toList();
        double someColumn = exported.ports().stream().filter(Port::isInput).findFirst().orElseThrow().x() + corner;
        double west = machines.stream().filter(e -> x(e) < someColumn).mapToDouble(e -> e.at("/position/x").asDouble() + reach(e)).max().orElse(Double.NEGATIVE_INFINITY);
        double east = machines.stream().filter(e -> x(e) > someColumn).mapToDouble(e -> e.at("/position/x").asDouble() - reach(e)).min().orElse(Double.POSITIVE_INFINITY);
        BusSide side = plan.logistics().busSide();
        assertThat(Double.isFinite(west)).as("machines west of the bus").isEqualTo(side != BusSide.RIGHT);
        assertThat(Double.isFinite(east)).as("machines east of the bus").isEqualTo(side != BusSide.LEFT);
        List<JsonNode> belts = entities.stream().filter(MainBusExportTest::isBelt).filter(e -> x(e) >= west && x(e) < east && y(e) < end - PACK_BELTS).toList();
        List<JsonNode> signs = entities.stream().filter(e -> name(e).equals("display-panel")).toList();
        double left = entities.stream().mapToDouble(MainBusExportTest::x).min().orElseThrow();
        double top = entities.stream().mapToDouble(MainBusExportTest::y).min().orElseThrow();
        // Signs stand in front of the belts.
        List<JsonNode> buildings = entities.stream().filter(e -> !signs.contains(e)).toList();
        double firstRow = buildings.stream().mapToDouble(MainBusExportTest::y).min().orElseThrow();
        double lastRow = buildings.stream().mapToDouble(MainBusExportTest::y).max().orElseThrow();

        assertThat(signs).isNotEmpty();
        List<Port> solids = exported.ports().stream().filter(p -> belts.stream().anyMatch(b -> isAt(b, p.x() + left, p.y() + top))).toList();
        assertThat(solids).anyMatch(Port::isInput);
        assertThat(exported.ports()).allSatisfy(p -> {
            // Without free columns the bus may be bent, so that machines further down stand below its edge.
            if ((p.isInput() || Double.isInfinite(end)) && plan.logistics().compactness() != Compactness.TIGHTEST) {
                assertThat(p.x() + left).as("column of " + p.itemId()).isStrictlyBetween(west, east - 1);
            }
            assertThat(p.y() + top).as("row of " + p.itemId()).isEqualTo(p.isInput() ? firstRow : lastRow);
        });
        // Belts that go south stand in groups with room for branches between them. Single tiles there lead from one group to the next.
        Set<List<Double>> south = belts.stream().filter(b -> b.path("direction").asInt() == SOUTH).map(b -> List.of(x(b), y(b))).collect(Collectors.toSet());
        // As many as an underground belt passes below.
        int largestGroup = belts.stream().anyMatch(b -> name(b).equals("transport-belt")) ? 4 : 6;
        belts.stream().filter(b -> south.contains(List.of(x(b), y(b) - 1)) && south.contains(List.of(x(b), y(b) + 1))).collect(Collectors.groupingBy(MainBusExportTest::y,
                Collectors.mapping(MainBusExportTest::x, Collectors.toCollection(TreeSet::new)))).forEach((row, columns) ->
                assertThat(groups(columns)).as("groups in row " + row + ": " + columns).allMatch(g -> g <= largestGroup));
        Set<Double> starts = solids.stream().filter(Port::isInput).map(p -> p.x() + left).collect(Collectors.toCollection(TreeSet::new));
        double previous = Double.NEGATIVE_INFINITY;
        for (double column : starts) {
            assertThat(column - previous).as("columns " + starts).satisfiesAnyOf(d -> assertThat(d).isEqualTo(1), d -> assertThat(d).isGreaterThan(GAP));
            previous = column;
        }
    }

    private static boolean makesPacks(JsonNode machine) {
        return machine.path("recipe").asText().endsWith("-science-pack");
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
