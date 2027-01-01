package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintContent.MachineGroup;
import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.FactoryBuilder.PoleChoice;
import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.BusDirection;
import com.factorioplanner.production.BusSide;
import com.factorioplanner.production.Compactness;
import com.factorioplanner.production.LaboratoryPlace;
import com.factorioplanner.production.LogisticsSettings;
import com.factorioplanner.production.ModuleGoal;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.RobotNetwork;
import com.factorioplanner.production.Smelting;
import com.factorioplanner.simulation.GameSimulation;
import com.factorioplanner.support.Plans;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.DoubleSummaryStatistics;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

import static com.factorioplanner.blueprint.ExportedGames.assertWorks;
import static com.factorioplanner.blueprint.ExportedGames.game;
import static com.factorioplanner.blueprint.ExportedGames.layout;
import static com.factorioplanner.support.Datasets.SPACE_AGE;
import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;

/** Factories with all furnaces beside them are read back and played by {@link GameSimulation}. */
class SmeltingCentreExportTest {

    private static final LogisticsSettings HORIZONTAL = new LogisticsSettings(null, null, null, null, null, null, null, BusDirection.HORIZONTAL);

    private static ExportedBlueprint export(GameDataset dataset, ProductionPlan plan, FactoryStyle style, FactoryPart part) {
        LayoutArrangement arrangement = style == FactoryStyle.MAIN_BUS ? LayoutArrangement.MAIN_BUS : LayoutArrangement.CHAIN;
        return ExportedGames.exporter().export(dataset, plan, layout(dataset, plan, arrangement), "Test", PoleChoice.DEFAULT, part, style);
    }

    /** Blue packs need steel, so some furnaces work for others. */
    private static Plans threePacks(Smelting smelting, String furnace) {
        return plan(VANILLA_2).perMinute("automation-science-pack", 45).perMinute("logistic-science-pack", 45).perMinute("chemical-science-pack", 45)
                .machine("smelting", furnace).smelting(smelting);
    }

    private static List<Port> inputs(ExportedBlueprint exported, Edge edge) {
        return exported.ports().stream().filter(p -> p.isInput() && p.edge() == edge).toList();
    }

    @ParameterizedTest
    @CsvSource({"MAIN_BUS, CENTRE_LEFT, electric-furnace, WEST", "MAIN_BUS, CENTRE_RIGHT, stone-furnace, EAST",
            "COMPACT, CENTRE_RIGHT, electric-furnace, EAST", "COMPACT, CENTRE_LEFT, steel-furnace, WEST"})
    void feedsTheFactoryFromItsSide(FactoryStyle style, Smelting smelting, String furnace, Edge edge) {
        ProductionPlan plan = threePacks(smelting, furnace).build();
        ExportedBlueprint exported = export(VANILLA_2, plan, style, FactoryPart.ALL);

        assertThat(exported.warnings()).isEmpty();
        assertThat(exported.ports()).extracting(Port::itemId).doesNotContain("iron-plate", "copper-plate", "steel-plate");
        assertThat(inputs(exported, edge)).extracting(Port::itemId).contains("iron-ore", "copper-ore");
        assertThat(inputs(exported, Edge.NORTH)).extracting(Port::itemId).doesNotContain("iron-ore", "copper-ore").contains("crude-oil");
        assertWorks(plan, game(VANILLA_2, plan, exported), 2400);
    }

    /** The bus runs from left to right, so what is to the left of it stands below. */
    @Test
    void turnsWithTheMainBus() {
        ProductionPlan plan = threePacks(Smelting.CENTRE_LEFT, "electric-furnace").logistics(HORIZONTAL).build();
        ExportedBlueprint exported = export(VANILLA_2, plan, FactoryStyle.MAIN_BUS, FactoryPart.ALL);

        assertThat(inputs(exported, Edge.SOUTH)).extracting(Port::itemId).contains("iron-ore", "copper-ore");
        assertWorks(plan, game(VANILLA_2, plan, exported), 2400);
    }

    /** Sides count on the map. At an end of the factory everything comes in from there, whichever end that is. */
    @ParameterizedTest
    @CsvSource({"MAIN_BUS, HORIZONTAL, CENTRE_WEST, electric-furnace, WEST, WEST", "MAIN_BUS, HORIZONTAL, CENTRE_EAST, stone-furnace, EAST, EAST",
            "MAIN_BUS, HORIZONTAL, CENTRE_SOUTH, electric-furnace, SOUTH, WEST", "MAIN_BUS, VERTICAL, CENTRE_SOUTH, steel-furnace, SOUTH, SOUTH",
            "MAIN_BUS, VERTICAL, CENTRE_WEST, electric-furnace, WEST, NORTH", "COMPACT, HORIZONTAL, CENTRE_EAST, electric-furnace, EAST, NORTH",
            "COMPACT, VERTICAL, CENTRE_NORTH, electric-furnace, NORTH, NORTH", "COMPACT, VERTICAL, CENTRE_SOUTH, stone-furnace, SOUTH, SOUTH"})
    void standsOnAnySideOfTheMap(FactoryStyle style, BusDirection direction, Smelting smelting, String furnace, Edge ore, Edge others) {
        ProductionPlan plan = threePacks(smelting, furnace).logistics(direction == BusDirection.HORIZONTAL ? HORIZONTAL : LogisticsSettings.DEFAULT).build();
        ExportedBlueprint exported = export(VANILLA_2, plan, style, FactoryPart.ALL);

        assertThat(exported.warnings()).isEmpty();
        assertThat(exported.ports()).extracting(Port::itemId).doesNotContain("iron-plate", "copper-plate", "steel-plate");
        assertThat(exported.ports()).filteredOn(p -> p.itemId().endsWith("-ore")).isNotEmpty().allMatch(p -> p.edge() == ore);
        assertThat(exported.ports()).filteredOn(p -> p.itemId().equals("crude-oil")).isNotEmpty().allMatch(p -> p.edge() == others);
        assertWorks(plan, game(VANILLA_2, plan, exported), 2400);
    }

    /** The bus runs from right to left then, but its blocks still stand above it. */
    @Test
    void keepsTheSideOfTheBlocksWhenTheBusRunsBackwards() {
        LogisticsSettings above = HORIZONTAL.withBusSide(BusSide.RIGHT);
        for (Smelting smelting : List.of(Smelting.CENTRE_WEST, Smelting.CENTRE_EAST)) {
            ProductionPlan plan = threePacks(smelting, "electric-furnace").logistics(above).build();
            ExportedBlueprint exported = export(VANILLA_2, plan, FactoryStyle.MAIN_BUS, FactoryPart.WITHOUT_SMELTING);

            GameSimulation game = new GameSimulation(VANILLA_2, plan, ExportedGames.json(exported));
            double plates = game.top() + exported.ports().stream().filter(p -> p.itemId().equals("iron-plate")).mapToInt(Port::y).average().orElseThrow();
            DoubleSummaryStatistics rows = StreamSupport.stream(ExportedGames.json(exported).path("entities").spliterator(), false)
                    .mapToDouble(e -> e.path("position").path("y").asDouble()).summaryStatistics();
            double highest = rows.getMin();
            double lowest = rows.getMax();
            assertThat(plates - highest).as(smelting.name()).isGreaterThan(2 * (lowest - plates));
        }
    }

    /** Both blueprints side by side are the same as the one with everything. */
    @ParameterizedTest
    @CsvSource({"MAIN_BUS, CENTRE_LEFT", "COMPACT, CENTRE_LEFT", "MAIN_BUS, CENTRE_NORTH", "COMPACT, CENTRE_NORTH"})
    void standsBesideTheFactoryAsItsOwnBlueprint(FactoryStyle style, Smelting smelting) {
        ProductionPlan plan = threePacks(smelting, "electric-furnace").build();
        ExportedBlueprint centre = export(VANILLA_2, plan, style, FactoryPart.SMELTING);
        ExportedBlueprint factory = export(VANILLA_2, plan, style, FactoryPart.WITHOUT_SMELTING);

        assertThat(centre.content().machines()).extracting(MachineGroup::machineId).containsOnly("electric-furnace");
        assertThat(factory.content().machines()).extracting(MachineGroup::machineId).doesNotContain("electric-furnace");
        List<Port> plates = centre.ports().stream().filter(p -> !p.isInput() && p.itemId().endsWith("-plate")).toList();
        List<Port> expected = factory.ports().stream().filter(p -> p.isInput() && p.itemId().endsWith("-plate")).toList();
        assertThat(plates).extracting(Port::itemId).containsExactlyElementsOf(expected.stream().map(Port::itemId).toList());
        // The same distances between the belts, so one position fits all of them.
        assertThat(plates.stream().map(p -> p.x() - plates.getFirst().x()).toList())
                .isEqualTo(expected.stream().map(p -> p.x() - expected.getFirst().x()).toList());

        GameSimulation game = new GameSimulation(VANILLA_2, plan, ExportedGames.json(centre));
        // Pipes only pass through it, so nothing in it tells the simulation what they carry.
        centre.ports().stream().filter(p -> !VANILLA_2.item(p.itemId()).isFluid()).forEach(p -> {
            if (p.isInput()) {
                game.supply(p.itemId(), p.x() + game.left(), p.y() + game.top());
            } else {
                game.collect(p.itemId(), p.x() + game.left(), p.y() + game.top());
            }
        });
        Map<String, Double> made = game.run(600, 120);
        plates.stream().collect(Collectors.groupingBy(Port::itemId, Collectors.summingDouble(Port::perSecond)))
                .forEach((item, needed) -> assertThat(made.get(item)).as(item).isGreaterThan(0.95 * needed));
    }

    @Test
    void selectsTheSmallerActualFootprintWithoutDroppingFurnaces() {
        ProductionPlan plan = plan(VANILLA_2).perMinute("automation-science-pack", 60)
                .perMinute("logistic-science-pack", 60).perMinute("chemical-science-pack", 60)
                .machine("smelting", "electric-furnace").smelting(Smelting.CENTRE_LEFT).build();
        var exported = export(VANILLA_2, plan, FactoryStyle.COMPACT, FactoryPart.ALL);
        var size = ExportedGames.size(exported);
        // The formerly selected estimated minimum was 117 x 67. The actual
        // footprint of an alternative arrangement is 128 x 56, including the routing.
        assertThat((long) size.getFirst() * size.getLast()).isLessThan(117L * 67);
        assertThat(ExportedGames.json(exported).path("entities").valueStream()
                .filter(e -> e.path("name").asText().equals("electric-furnace")).count()).isGreaterThanOrEqualTo(71);
        assertThat(exported.warnings()).isEmpty();
        assertWorks(plan, game(VANILLA_2, plan, exported), 2400);
    }

    /** The belt with plates is nearly full, so the last few furnaces need a line of their own. */
    @Test
    void makesMorePlatesThanPlanned() {
        ProductionPlan plan = plan(VANILLA_2).perMinute("copper-cable", 1620).machine("smelting", "electric-furnace").smelting(Smelting.CENTRE_LEFT).build();
        ExportedBlueprint exported = export(VANILLA_2, plan, FactoryStyle.COMPACT, FactoryPart.ALL);

        double furnaces = exported.content().machines().stream().filter(m -> m.machineId().equals("electric-furnace")).mapToDouble(MachineGroup::count).sum();
        double platesPerFurnace = 2 / 3.2;
        assertThat(furnaces * platesPerFurnace).isGreaterThan(1.049 * 1620 / 60 / 2);
    }

    /** Drills along one side of a belt fill only half of it. */
    @ParameterizedTest
    @CsvSource({"COMPACT, INCLUDED", "COMPACT, CENTRE_LEFT", "MAIN_BUS, CENTRE_LEFT"})
    void oreOnOneSideOfItsBeltIsEnoughForAllFurnaces(FactoryStyle style, Smelting smelting) {
        ProductionPlan plan = plan(VANILLA_2).perMinute("copper-cable", 3000).perMinute("steel-plate", 240).machine("smelting", "electric-furnace").smelting(smelting).build();
        ExportedBlueprint exported = export(VANILLA_2, plan, style, FactoryPart.ALL);

        double oneSide = VANILLA_2.content().belts().stream().filter(b -> b.id().equals("transport-belt")).findFirst().orElseThrow().itemsPerSecond() / 2;
        assertThat(exported.ports()).filteredOn(p -> p.itemId().endsWith("-ore")).hasSizeGreaterThan(4)
                .allSatisfy(p -> assertThat(p.perSecond()).isLessThanOrEqualTo(oneSide * 1.001));
    }

    /** Coal for grenades comes from drills too, and it is not for furnaces only. */
    @Test
    void coalOnOneSideOfItsBeltIsEnoughForAllMachines() {
        ProductionPlan plan = plan(VANILLA_2).perMinute("grenade", 120).perMinute("steel-plate", 60).machine("smelting", "steel-furnace").build();
        ExportedBlueprint exported = export(VANILLA_2, plan, FactoryStyle.COMPACT, FactoryPart.ALL);

        double oneSide = VANILLA_2.content().belts().stream().filter(b -> b.id().equals("transport-belt")).findFirst().orElseThrow().itemsPerSecond() / 2;
        assertThat(exported.ports()).filteredOn(p -> p.itemId().equals("coal")).isNotEmpty()
                .allSatisfy(p -> assertThat(p.perSecond()).isLessThanOrEqualTo(oneSide * 1.001));
        assertWorks(plan, game(VANILLA_2, plan, exported), 1200);
    }

    /** Single rows of fast furnaces put all bricks on one side of a belt, and the walls need more than fits there. */
    @ParameterizedTest
    @CsvSource({"CENTRE_LEFT", "CENTRE_RIGHT", "CENTRE_NORTH"})
    void linesOfFurnacesFillBothSidesOfTheirBelt(Smelting smelting) {
        ProductionPlan plan = plan(VANILLA_2).perMinute("stone-wall", 220).machine("smelting", "electric-furnace").modules(ModuleGoal.AUTO, 3)
                .logistics(new LogisticsSettings("fast-transport-belt", null, null, null, null, null, null, null)).smelting(smelting).build();
        assertWorks(plan, game(VANILLA_2, plan, export(VANILLA_2, plan, FactoryStyle.COMPACT, FactoryPart.ALL)), 1200);
    }

    /** One line above another would take at least ten rows for each belt with ore. */
    @ParameterizedTest
    @CsvSource({"COMPACT, CENTRE_WEST, electric-furnace", "COMPACT, CENTRE_NORTH, steel-furnace", "COMPACT, CENTRE_WEST, stone-furnace"})
    void sectionsStandBehindOneAnother(FactoryStyle style, Smelting smelting, String furnace) {
        ProductionPlan plan = plan(VANILLA_2).perMinute("automation-science-pack", 90).perMinute("logistic-science-pack", 90).perMinute("chemical-science-pack", 90)
                .machine("smelting", furnace).smelting(smelting).build();
        ExportedBlueprint exported = export(VANILLA_2, plan, style, FactoryPart.ALL);

        DoubleSummaryStatistics furnaces = StreamSupport.stream(ExportedGames.json(exported).path("entities").spliterator(), false)
                .filter(e -> e.path("name").asText().equals(furnace))
                .mapToDouble(e -> e.path("position").path(smelting == Smelting.CENTRE_WEST ? "y" : "x").asDouble()).summaryStatistics();
        long ores = exported.ports().stream().filter(p -> p.itemId().endsWith("-ore")).count();
        assertThat(exported.warnings()).isEmpty();
        assertThat(furnaces.getMax() - furnaces.getMin()).isLessThan(8.0 * ores);
        assertWorks(plan, game(VANILLA_2, plan, exported), 2400);
    }

    /** The simulation refuses pipes that are longer than the game allows. */
    @Test
    void pumpsDivideLongPipes() {
        ProductionPlan plan = plan(VANILLA_2).perMinute("automation-science-pack", 60).perMinute("logistic-science-pack", 60).perMinute("chemical-science-pack", 60)
                .perMinute("production-science-pack", 60).perMinute("utility-science-pack", 60).machine("smelting", "electric-furnace")
                .logistics(new LogisticsSettings(null, null, null, null, null, Compactness.LOOSE, null, null)).smelting(Smelting.CENTRE_NORTH).build();
        ExportedBlueprint centre = export(VANILLA_2, plan, FactoryStyle.MAIN_BUS, FactoryPart.SMELTING);
        ExportedBlueprint whole = export(VANILLA_2, plan, FactoryStyle.MAIN_BUS, FactoryPart.ALL);

        assertThat(ExportedGames.json(centre).path("entities")).anyMatch(e -> e.path("name").asText().equals("pump"));
        assertThat(game(VANILLA_2, plan, whole).brokenConnections()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"CENTRE_LEFT", "CENTRE_NORTH"})
    void platesCanAlsoLeave(Smelting smelting) {
        ProductionPlan plan = plan(VANILLA_2).perMinute("iron-gear-wheel", 120).perMinute("iron-plate", 600).machine("smelting", "electric-furnace")
                .smelting(smelting).build();
        ExportedBlueprint exported = export(VANILLA_2, plan, FactoryStyle.COMPACT, FactoryPart.ALL);

        assertThat(exported.ports()).filteredOn(p -> !p.isInput()).extracting(Port::itemId).containsOnly("iron-gear-wheel", "iron-plate");
        assertWorks(plan, game(VANILLA_2, plan, exported), 1200);
    }

    /** On every side of the factory, with robots that need room. */
    @ParameterizedTest
    @CsvSource({"BOTTOM, MAIN_BUS, CENTRE_LEFT", "LEFT, COMPACT, CENTRE_LEFT", "RIGHT, COMPACT, CENTRE_LEFT", "TOP, COMPACT, CENTRE_LEFT",
            "BOTTOM, MAIN_BUS, CENTRE_NORTH", "LEFT, COMPACT, CENTRE_NORTH", "TOP, COMPACT, CENTRE_NORTH", "TOP, MAIN_BUS, CENTRE_SOUTH", "BOTTOM, COMPACT, CENTRE_SOUTH"})
    void leavesRoomForLaboratories(LaboratoryPlace.Side side, FactoryStyle style, Smelting smelting) {
        ProductionPlan plan = plan(VANILLA_2).perMinute("laboratories:60:automation+logistic", 60).machine("smelting", "electric-furnace")
                .laboratories(new LaboratoryPlace(side, null, null)).robots(RobotNetwork.REPAIR).smelting(smelting).build();
        ExportedBlueprint exported = export(VANILLA_2, plan, style, FactoryPart.ALL);

        assertThat(exported.laboratories()).isNotNull();
        assertThat(exported.warnings().toString()).doesNotContain("centrum przepalania");
        assertWorks(plan, game(VANILLA_2, plan, exported), 4800);
    }

    /** The belts between laboratories stop at the edge of the factory. Plates that pass right above them would pick up the packs. */
    @Test
    void platesDoNotTakePacksFromTheBeltsOfLaboratories() {
        ProductionPlan plan = plan(VANILLA_2).perMinute("laboratories:60:automation+logistic+military+chemical", 100).machine("crafting", "assembling-machine-2")
                .logistics(new LogisticsSettings("fast-transport-belt", null, null, null, BusSide.RIGHT, Compactness.NORMAL, null, BusDirection.HORIZONTAL))
                .smelting(Smelting.CENTRE_SOUTH).build();

        game(VANILLA_2, plan, export(VANILLA_2, plan, FactoryStyle.COMPACT, FactoryPart.ALL));
    }

    /** Foundries take molten metal, so they do not stand in lines and the player connects them. */
    @ParameterizedTest
    @CsvSource({"CENTRE_LEFT", "CENTRE_NORTH"})
    void foundriesStandBesideTheFactoryUnconnected(Smelting smelting) {
        ProductionPlan plan = plan(SPACE_AGE).on("vulcanus").perMinute("electronic-circuit", 60).smelting(smelting).build();
        ExportedBlueprint exported = export(SPACE_AGE, plan, FactoryStyle.COMPACT, FactoryPart.ALL);

        assertThat(exported.content().machines()).extracting(MachineGroup::machineId).contains("foundry");
        assertThat(exported.warnings()).anyMatch(w -> w.contains("Połącz w grze"));
        assertThat(exported.ports().stream().collect(Collectors.partitioningBy(Port::isInput)).get(false)).hasSizeGreaterThan(1);
    }

    /** Water and oil pass the furnaces and then cross the whole factory. Without a pump they would spread over 325 tiles. */
    @Test
    void pipesThatPassTheFurnacesGetPumpsWhenTheyAreTooLong() {
        Plans plan = plan(VANILLA_2).machine("crafting", "assembling-machine-2").smelting(Smelting.CENTRE_LEFT)
                .logistics(new LogisticsSettings("fast-transport-belt", null, null, null, BusSide.LEFT, Compactness.TIGHT, null, BusDirection.HORIZONTAL));
        List.of("automation", "logistic", "military", "chemical").forEach(pack -> plan.perMinute(pack + "-science-pack", 400));
        ProductionPlan built = plan.perMinute("uranium-fuel-cell", 1).build();

        ExportedBlueprint exported = export(VANILLA_2, built, FactoryStyle.MAIN_BUS, FactoryPart.ALL);

        assertThat(exported.warnings()).noneMatch(w -> w.contains("kratek bez pompy"));
        game(VANILLA_2, built, exported);
    }
}
