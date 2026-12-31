package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintContent.MachineGroup;
import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.construction.Area;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Reason;
import com.factorioplanner.construction.FactoryBuilder.PoleChoice;
import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.BeaconSelection;
import com.factorioplanner.production.BusDirection;
import com.factorioplanner.production.BusSide;
import com.factorioplanner.production.LaboratoryPlace;
import com.factorioplanner.production.LaboratoryPlace.Side;
import com.factorioplanner.production.LaboratoryScheme;
import com.factorioplanner.production.LogisticsSettings;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.production.ModuleSelection;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.simulation.GameSimulation;
import com.factorioplanner.support.Plans;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.HashSet;
import java.util.List;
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

/** Factories whose packs go to laboratories, played by {@link GameSimulation}. */
class LaboratoryExportTest {

    private static final String[] SIX_PACKS = Stream.of("automation", "logistic", "military", "chemical", "production", "utility")
            .map(p -> p + "-science-pack").toArray(String[]::new);

    private static final BeaconSelection SPEEDING_BEACON = new BeaconSelection("beacon", null, 1, 1, List.of(new ModuleSelection("speed-module-3", null, 2)));

    private static ExportedBlueprint export(GameDataset dataset, ProductionPlan plan, FactoryStyle style, String poleId, FactoryPart part) {
        LayoutArrangement arrangement = style == FactoryStyle.MAIN_BUS ? LayoutArrangement.MAIN_BUS : LayoutArrangement.CHAIN;
        return ExportedGames.exporter().export(dataset, plan, layout(dataset, plan, arrangement), "Test", new PoleChoice(poleId, null), part, style);
    }

    private static ExportedBlueprint export(GameDataset dataset, ProductionPlan plan, FactoryStyle style) {
        return export(dataset, plan, style, null, FactoryPart.ALL);
    }

    /** One pack, two on a belt, an odd number, and a technology of the old game. */
    @ParameterizedTest
    @CsvSource({
            "automation, COMPACT, 30", "automation, MAIN_BUS, 30",
            "automation-2, COMPACT, 60", "automation-2, MAIN_BUS, 60",
            "laser, COMPACT, 30", "laser, MAIN_BUS, 30",
    })
    void packsReachTheLaboratories(String technology, FactoryStyle style, double perMinute) {
        for (GameDataset dataset : new GameDataset[]{VANILLA_2, VANILLA_1}) {
            ProductionPlan plan = plan(dataset).perMinute("research:" + technology, perMinute).build();
            ExportedBlueprint exported = export(dataset, plan, style);

            assertThat(exported.ports()).filteredOn(p -> !p.isInput()).extracting(Port::itemId).noneMatch(i -> i.endsWith("science-pack"));
            assertThat(exported.omissions()).extracting(o -> o.reason()).containsOnly(Reason.NEEDS_PLACE);
            assertWorks(plan, game(dataset, plan, exported), 4800);
        }
    }

    @ParameterizedTest
    @CsvSource({"small-electric-pole, lab", "substation, lab", "small-electric-pole, biolab", "medium-electric-pole, biolab", "substation, biolab"})
    void everyLaboratoryHasPower(String poleId, String laboratory) {
        ProductionPlan plan = plan(SPACE_AGE).perMinute("research:advanced-circuit", 120).machine("research", laboratory).build();
        ExportedBlueprint exported = export(SPACE_AGE, plan, FactoryStyle.MAIN_BUS, poleId, FactoryPart.ALL);

        assertThat(exported.content().machines()).extracting(MachineGroup::machineId).contains(laboratory);
        assertWorks(plan, game(SPACE_AGE, plan, exported), 1800);
    }

    /** As many laboratories as the packs keep busy, without a technology. Green alone is not enough for any. */
    @ParameterizedTest
    @CsvSource({
            "automation+logistic, COMPACT", "automation+logistic, MAIN_BUS",
            "automation+logistic+military, MAIN_BUS", "logistic, COMPACT",
    })
    void laboratoriesNeedNoTechnology(String packs, FactoryStyle style) {
        ProductionPlan plan = plan(VANILLA_2).perMinute("laboratories:60:" + packs, 60).build();
        ExportedBlueprint exported = export(VANILLA_2, plan, style);

        assertThat(exported.ports()).filteredOn(p -> !p.isInput()).isEmpty();
        assertThat(exported.content().machines()).filteredOn(m -> m.machineId().equals("lab")).singleElement()
                .satisfies(m -> assertThat(m.count()).isBetween(60, 63));
        assertWorks(plan, game(VANILLA_2, plan, exported), 4800);
    }

    @Test
    void acidSurplusKeepsItsOutletInsteadOfFollowingTheLaboratoryChannel() {
        ProductionPlan plan = plan(VANILLA_2).perMinute("laboratories:60:automation+logistic+chemical", 30)
                .perMinute("sulfuric-acid", 100)
                .logistics(new LogisticsSettings(null, null, null, null, null, null, null, BusDirection.HORIZONTAL)).build();
        ExportedBlueprint exported = export(VANILLA_2, plan, FactoryStyle.MAIN_BUS);
        assertThat(exported.ports()).filteredOn(p -> !p.isInput() && p.itemId().equals("sulfuric-acid"))
                .singleElement().satisfies(p -> assertThat(p.edge()).isEqualTo(Edge.EAST));
        assertWorks(plan, game(VANILLA_2, plan, exported), 3600);
    }

    /** Every arrangement with few and many belts, in one row and in several, on all sides of the factory. */
    @ParameterizedTest
    @CsvSource({
            "PAIRS, automation+logistic, 20, BOTTOM", "PAIRS, automation+logistic+military, 23, LEFT", "PAIRS, automation+logistic+military+chemical+production, 24, RIGHT",
            "CHAINS, automation, 30, TOP", "CHAINS, automation+logistic+military+chemical+production, 24, BOTTOM",
            "SHARED_BEACONS, automation+logistic, 90, LEFT", "SHARED_BEACONS, automation+logistic+military+chemical+production, 40, BOTTOM",
            "BEACON_ROWS, automation, 60, BOTTOM", "BEACON_ROWS, automation+logistic+military+chemical+production, 40, RIGHT",
            "BEACON_RING, automation+logistic, 90, TOP", "BEACON_RING, automation+logistic+military, 45, LEFT",
            "BEACON_RING, automation+logistic+military+chemical+production, 40, BOTTOM",
            "BEACON_RING, automation+logistic+military+chemical+production+utility+space, 30, RIGHT",
    })
    void playersChooseHowLaboratoriesAreArranged(LaboratoryScheme scheme, String packs, double perMinute, Side side) {
        ProductionPlan plan = arranged(VANILLA_2, scheme, packs, perMinute, side);
        ExportedBlueprint exported = export(VANILLA_2, plan, FactoryStyle.COMPACT);
        GameSimulation game = game(VANILLA_2, plan, exported);

        assertThat(exported.warnings()).noneMatch(w -> w.contains("Beacon"));
        assertThat(entities(exported, "beacon")).isEqualTo(scheme.hasBeacons());
        assertWorks(plan, game, 4800);
    }

    /** The old game has other filters and beacons; the biolab is larger, and large poles need more room. */
    @ParameterizedTest
    @CsvSource({
            "PAIRS, small-electric-pole", "PAIRS, substation", "CHAINS, medium-electric-pole", "CHAINS, big-electric-pole", "SHARED_BEACONS, small-electric-pole",
            "SHARED_BEACONS, substation", "BEACON_ROWS, big-electric-pole", "BEACON_ROWS, medium-electric-pole", "BEACON_RING, small-electric-pole", "BEACON_RING, medium-electric-pole", "BEACON_RING, substation",
    })
    void everyArrangementWorksInEveryGame(LaboratoryScheme scheme, String poleId) {
        String packs = "automation+logistic+chemical+production+utility";
        for (GameDataset dataset : new GameDataset[]{VANILLA_1, SPACE_AGE}) {
            ProductionPlan plan = arranged(dataset, scheme, packs, 40, Side.BOTTOM);
            assertWorks(plan, game(dataset, plan, export(dataset, plan, FactoryStyle.COMPACT, poleId, FactoryPart.ALL)), 4800);
        }
        ProductionPlan plan = arranged(SPACE_AGE, scheme, packs, 90, Side.LEFT, "biolab");
        ExportedBlueprint exported = export(SPACE_AGE, plan, FactoryStyle.COMPACT, poleId, FactoryPart.ALL);
        assertThat(entities(exported, "biolab")).isTrue();
        assertWorks(plan, game(SPACE_AGE, plan, exported), 4800);
    }

    /** Belts on all sides leave no room for a substation, narrow gaps between biolabs none for a straight line of poles. */
    @ParameterizedTest
    @CsvSource({
            "BEACON_RING, lab, 7, 300, substation", "BEACON_RING, lab, 7, 60, substation", "BEACON_RING, biolab, 7, 300, substation", "BEACON_RING, biolab, 5, 300, substation",
            "DIRECT, biolab, 1, 30, medium-electric-pole", "PAIRS, biolab, 2, 300, small-electric-pole", "CHAINS, biolab, 2, 300, small-electric-pole",
    })
    void everyPoleFindsRoom(LaboratoryScheme scheme, String laboratory, int packs, double perMinute, String poleId) {
        String chosen = Stream.concat(Stream.of(SIX_PACKS).map(p -> p.replace("-science-pack", "")), Stream.of("space")).limit(packs).collect(Collectors.joining("+"));
        for (Side side : new Side[]{Side.BOTTOM, Side.LEFT}) {
            ProductionPlan plan = arranged(SPACE_AGE, scheme, chosen, perMinute, side, laboratory);
            ExportedBlueprint exported = export(SPACE_AGE, plan, FactoryStyle.COMPACT, poleId, FactoryPart.ALL);

            assertThat(entities(exported, poleId)).isTrue();
            assertThat(exported.warnings()).isEmpty();
            assertWorks(plan, game(SPACE_AGE, plan, exported), 4800);
        }
    }

    private static boolean entities(ExportedBlueprint exported, String name) {
        return json(exported).path("entities").findValuesAsText("name").contains(name);
    }

    /** Packs from outside, so that only the laboratories have to work. */
    private static ProductionPlan arranged(GameDataset dataset, LaboratoryScheme scheme, String packs, double perMinute, Side side) {
        return arranged(dataset, scheme, packs, perMinute, side, "lab");
    }

    private static ProductionPlan arranged(GameDataset dataset, LaboratoryScheme scheme, String packs, double perMinute, Side side, String laboratory) {
        return plan(dataset).machine("research", laboratory).perMinute("laboratories:60:" + packs, perMinute)
                .imported(Stream.of(packs.split("\\+")).map(p -> p + "-science-pack").toArray(String[]::new))
                .machineSetup(laboratory, new MachineSetup(null, null, List.of(), scheme.hasBeacons() ? List.of(SPEEDING_BEACON) : List.of()))
                .laboratories(new LaboratoryPlace(side, null, null)).laboratories(scheme).build();
    }

    /** The other packs wait on their lanes and do not stop those that are used. */
    @ParameterizedTest
    @EnumSource(FactoryStyle.class)
    void unusedPacksDoNotBlockTheOthers(FactoryStyle style) {
        ProductionPlan plan = plan(VANILLA_2).perMinute("research:automation", 30).perMinute("logistic-science-pack", 30)
                .perMinute("military-science-pack", 30).build();
        ExportedBlueprint exported = export(VANILLA_2, plan, style);
        GameSimulation game = game(VANILLA_2, plan, exported);

        assertThat(exported.ports()).filteredOn(p -> !p.isInput()).isEmpty();
        assertThat(game.run(2400, 600).get("research:automation") * 60).isGreaterThan(28);
        assertLanesAreUnmixed(game, exported);
    }

    /** Packs come from areas on both edges of the bus, each to its own lane. */
    @ParameterizedTest
    @EnumSource(BusSide.class)
    void sixPacksShareThreeBelts(BusSide side) {
        ProductionPlan plan = Stream.of(SIX_PACKS).reduce(plan(VANILLA_2), (p, pack) -> p.perMinute(pack, 60), (a, b) -> a)
                .perMinute("research:advanced-circuit", 60).logistics(new LogisticsSettings("fast-transport-belt", null, null, null, side, null, null, null)).build();
        ExportedBlueprint exported = export(VANILLA_2, plan, FactoryStyle.MAIN_BUS);
        GameSimulation game = game(VANILLA_2, plan, exported);

        assertThat(exported.ports()).filteredOn(p -> !p.isInput()).isEmpty();
        assertThat(exported.warnings()).noneMatch(w -> w.contains("laborator"));
        game.run(1200, 60);
        assertLanesAreUnmixed(game, exported);
    }

    @ParameterizedTest
    @EnumSource(FactoryStyle.class)
    void packsCanComeFromElsewhere(FactoryStyle style) {
        ProductionPlan plan = plan(VANILLA_2).perMinute("research:advanced-combinators", 60).imported("chemical-science-pack").build();
        ExportedBlueprint exported = export(VANILLA_2, plan, style);

        assertThat(exported.ports()).filteredOn(Port::isInput).extracting(Port::itemId).contains("chemical-science-pack");
        assertWorks(plan, game(VANILLA_2, plan, exported), 1800);
    }

    @Test
    void laboratoriesCanStandAlone() {
        ProductionPlan plan = plan(VANILLA_2).perMinute("research:rocket-silo", 60).imported(SIX_PACKS).build();
        ExportedBlueprint exported = export(VANILLA_2, plan, FactoryStyle.COMPACT);

        assertThat(exported.content().machines()).extracting(MachineGroup::machineId).containsExactly("lab");
        assertWorks(plan, game(VANILLA_2, plan, exported), 600);
    }

    /** Laboratories leave free rows for poles that take more than one tile. */
    @ParameterizedTest
    @CsvSource({"small-electric-pole", "medium-electric-pole", "substation", "big-electric-pole"})
    void laboratoriesAdaptToThePoles(String poleId) {
        ProductionPlan plan = plan(VANILLA_2).perMinute("research:rocket-silo", 60).imported(SIX_PACKS).build();

        assertWorks(plan, game(VANILLA_2, plan, export(VANILLA_2, plan, FactoryStyle.COMPACT, poleId, FactoryPart.ALL)), 600);
    }

    @Test
    void separateFurnacesHaveNoLaboratories() {
        ProductionPlan plan = plan(VANILLA_2).perMinute("research:advanced-circuit", 60).separateSmelting().build();

        assertThat(export(VANILLA_2, plan, FactoryStyle.COMPACT, null, FactoryPart.SMELTING).content().machines()).extracting(MachineGroup::machineId).doesNotContain("lab");
        assertWorks(plan, game(VANILLA_2, plan, export(VANILLA_2, plan, FactoryStyle.COMPACT, null, FactoryPart.WITHOUT_SMELTING)), 1200);
    }

    @Test
    void tooManyPacksAreReported() {
        ProductionPlan all = plan(SPACE_AGE).perMinute("research:research-productivity", 10)
                .imported(SPACE_AGE.recipe("research:research-productivity").ingredients().stream().map(i -> i.item())
                        .filter(i -> !i.equals("automation-science-pack")).toArray(String[]::new)).build();
        assertThat(export(SPACE_AGE, all, FactoryStyle.COMPACT).omissions()).extracting(o -> o.reason()).contains(Reason.TOO_MANY_ITEMS);
    }

    /** One lane of the slowest belt brings 428 packs of a kind per minute. */
    @ParameterizedTest
    @EnumSource(FactoryStyle.class)
    void manyPacksPerMinuteTakeSeveralEqualFactories(FactoryStyle style) {
        ProductionPlan plan = plan(VANILLA_2).perMinute("research:automation-2", 1000).build();
        ExportedBlueprint exported = export(VANILLA_2, plan, style);

        if (style == FactoryStyle.CITY_BLOCKS) {
            // A city grows by more blocks instead.
            assertThat(exported.copies()).isEqualTo(1);
            game(VANILLA_2, plan, exported);
            return;
        }
        assertThat(exported.copies()).isEqualTo(3);
        ProductionPlan third = plan(VANILLA_2).perMinute("research:automation-2", 1000 / 3.0).build();
        assertWorks(third, game(VANILLA_2, third, exported), 2400);
    }

    /** The belts follow the laboratories to every side, also when the player moves them, and nothing else is in their way. */
    @ParameterizedTest
    @CsvSource({
            // Laser needs oil, so there are pipes at the edges too.
            "laser, COMPACT, LEFT, , ", "laser, COMPACT, TOP, , ", "laser, MAIN_BUS, TOP, , ",
            "automation-2, COMPACT, RIGHT, , ", "automation-2, MAIN_BUS, LEFT, , ", "automation-2, MAIN_BUS, RIGHT, , ",
            // Above and past the left corner, above and past the right corner, beside on both sides.
            "automation-2, COMPACT, , -4, -60", "automation-2, COMPACT, , 10, -60", "automation-2, COMPACT, , 70, 5", "automation-2, COMPACT, , -70, 25",
            // Below on the left, on the right and right under the belts.
            "automation-2, COMPACT, , -8, 90", "automation-2, COMPACT, , 15, 90", "automation-2, COMPACT, , 0, 90",
    })
    void laboratoriesStandWhereThePlayerWants(String technology, FactoryStyle style, Side side, Integer x, Integer y) {
        assertStandWhereThePlayerWants(plan(VANILLA_2).perMinute("research:" + technology, 30), style, side, x, y);
    }

    /** The player always chooses the place on the finished map. */
    @ParameterizedTest
    @CsvSource({"LEFT, , ", "RIGHT, , ", "TOP, , ", "BOTTOM, , ", ", 30, -60", ", 160, 12"})
    void laboratoriesStandWhereThePlayerWantsBesideAHorizontalBus(Side side, Integer x, Integer y) {
        assertStandWhereThePlayerWants(plan(VANILLA_2).perMinute("research:automation-2", 30)
                .logistics(new LogisticsSettings(null, null, null, null, null, null, null, BusDirection.HORIZONTAL)), FactoryStyle.MAIN_BUS, side, x, y);
    }

    private static void assertStandWhereThePlayerWants(Plans unplaced, FactoryStyle style, Side side, Integer x, Integer y) {
        ProductionPlan plan = unplaced.laboratories(new LaboratoryPlace(side, x, y)).build();
        ExportedBlueprint exported = export(VANILLA_2, plan, style);

        Area field = exported.laboratories().laboratories();
        Area factory = exported.laboratories().factory();
        if (side == null) {
            assertThat(new int[]{field.x() - factory.x(), field.y() - factory.y()}).containsExactly(x, y);
        } else {
            assertThat(switch (side) {
                case LEFT -> field.x() + field.width() <= factory.x();
                case RIGHT -> field.x() >= factory.x() + factory.width();
                case TOP -> field.y() + field.height() <= factory.y();
                case BOTTOM -> field.y() >= factory.y() + factory.height();
            }).isTrue();
        }
        assertWorks(plan, game(VANILLA_2, plan, exported), 4800);
    }

    /** The place that is nearest to the wish, when the factory already stands there. */
    @Test
    void laboratoriesNeverStandInTheFactory() {
        ProductionPlan plan = plan(VANILLA_2).perMinute("research:automation-2", 60).laboratories(new LaboratoryPlace(null, 2, 1)).build();
        ExportedBlueprint exported = export(VANILLA_2, plan, FactoryStyle.COMPACT);

        assertWorks(plan, game(VANILLA_2, plan, exported), 3600);
    }

    /** Packs share belts, but never more than two kinds. */
    private static void assertLanesAreUnmixed(GameSimulation game, ExportedBlueprint exported) {
        Set<Set<String>> found = new HashSet<>();
        for (JsonNode e : json(exported).path("entities")) {
            Set<String> items = game.itemsAt((int) Math.floor(e.at("/position/x").asDouble()), (int) Math.floor(e.at("/position/y").asDouble()));
            if (items.stream().anyMatch(i -> i.endsWith("science-pack"))) {
                found.add(items);
            }
        }
        assertThat(found).anyMatch(s -> s.size() == 2).allMatch(s -> s.size() <= 2);
    }
}
