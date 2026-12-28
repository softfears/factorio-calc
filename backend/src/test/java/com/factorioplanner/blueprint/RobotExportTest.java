package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintContent.DrawnEntity;
import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.construction.Area;
import com.factorioplanner.construction.ConstructedFactory.RobotService;
import com.factorioplanner.construction.ConstructedFactory.RobotSupplies;
import com.factorioplanner.construction.ConstructedFactory.SparePart;
import com.factorioplanner.construction.FactoryBuilder.PoleChoice;
import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.defence.Defence;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Roboport;
import com.factorioplanner.production.BeaconSelection;
import com.factorioplanner.production.DefenceSettings;
import com.factorioplanner.production.LaboratoryScheme;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.production.ModuleSelection;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.RobotNetwork;
import com.factorioplanner.support.Plans;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.factorioplanner.blueprint.ExportedGames.assertWorks;
import static com.factorioplanner.blueprint.ExportedGames.game;
import static com.factorioplanner.blueprint.ExportedGames.json;
import static com.factorioplanner.blueprint.ExportedGames.layout;
import static com.factorioplanner.support.Datasets.SPACE_AGE;
import static com.factorioplanner.support.Datasets.VANILLA_1;
import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;

/** Roboports, chests with spare parts and their power in exported factories. */
class RobotExportTest {

    private static ExportedBlueprint export(GameDataset dataset, ProductionPlan plan, FactoryStyle style, String poleId) {
        LayoutArrangement arrangement = style == FactoryStyle.MAIN_BUS ? LayoutArrangement.MAIN_BUS : LayoutArrangement.CHAIN;
        return ExportedGames.exporter().export(dataset, plan, layout(dataset, plan, arrangement), "Test", new PoleChoice(poleId, null), FactoryPart.ALL, style);
    }

    private static Plans twoPacks(GameDataset dataset) {
        return plan(dataset).perMinute("automation-science-pack", 60).perMinute("logistic-science-pack", 60);
    }

    @ParameterizedTest
    @CsvSource({
            "COMPACT, REPAIR, medium-electric-pole", "COMPACT, TRANSPORT, substation", "MAIN_BUS, REPAIR, small-electric-pole",
            "MAIN_BUS, TRANSPORT, medium-electric-pole", "MAIN_BUS, TRANSPORT, substation", "COMPACT, WORKSHOP, small-electric-pole",
            "MAIN_BUS, WORKSHOP, substation",
    })
    void robotsReachEveryBuilding(FactoryStyle style, RobotNetwork network, String poleId) {
        ProductionPlan plan = twoPacks(VANILLA_2).perMinute("chemical-science-pack", 60).robots(network).build();
        ExportedBlueprint exported = export(VANILLA_2, plan, style, poleId);
        Roboport roboport = VANILLA_2.content().roboport();
        RobotService robots = exported.robots();

        assertThat(exported.content().drawing()).filteredOn(e -> e.name().equals("roboport")).hasSameSizeAs(robots.roboports()).hasSizeGreaterThan(1);
        assertThat(exported.content().drawing()).allMatch(e -> robots.roboports().stream().anyMatch(r -> reaches(r, e, roboport.constructionDistance())));
        assertThat(robots.constructionShare()).isEqualTo(1);
        assertIsOneNetwork(robots, roboport);
        // Without one of the roboports the others still get to the spare parts.
        assertThat(robots.store()).hasSize(4).allMatch(chest -> robots.roboports().stream()
                .filter(r -> centreDistance(r, chest) < roboport.logisticDistance()).count() >= 2);
        assertHavePower(exported, poleId);
    }

    /** They stand on free ground, so belts still carry everything and the player can continue those at the edge. */
    @ParameterizedTest
    @CsvSource({"COMPACT, TRANSPORT", "MAIN_BUS, TRANSPORT", "COMPACT, WORKSHOP", "MAIN_BUS, WORKSHOP"})
    void robotsDoNotDisturbTheFactory(FactoryStyle style, RobotNetwork network) {
        ProductionPlan plan = twoPacks(VANILLA_2).robots(network).build();
        ExportedBlueprint exported = export(VANILLA_2, plan, style, null);

        // Only the panel that says what goes there may stand in front of a belt.
        List<DrawnEntity> buildings = exported.content().drawing().stream().filter(e -> !e.name().equals("display-panel")).toList();
        exported.ports().forEach(port -> assertThat(buildings).filteredOn(e -> switch (port.edge()) {
            case NORTH -> e.x() <= port.x() && port.x() < e.x() + e.width() && e.y() < port.y();
            case SOUTH -> e.x() <= port.x() && port.x() < e.x() + e.width() && e.y() > port.y();
            case WEST -> e.y() <= port.y() && port.y() < e.y() + e.height() && e.x() < port.x();
            case EAST -> e.y() <= port.y() && port.y() < e.y() + e.height() && e.x() > port.x();
        }).isEmpty());
        assertWorks(plan, game(VANILLA_2, plan, exported), 1800);
    }

    @Test
    void transportTakesMoreRoboportsThanRepairs() {
        RobotService repair = export(VANILLA_2, twoPacks(VANILLA_2).robots(RobotNetwork.REPAIR).build(), FactoryStyle.MAIN_BUS, null).robots();
        RobotService transport = export(VANILLA_2, twoPacks(VANILLA_2).robots(RobotNetwork.TRANSPORT).build(), FactoryStyle.MAIN_BUS, null).robots();

        assertThat(repair.roboports()).hasSizeLessThan(transport.roboports().size());
        assertThat(repair.logisticRobots()).isZero();
        assertThat(repair.constructionRobots()).isEqualTo(10 * repair.roboports().size());
        assertThat(transport.logisticRobots()).isEqualTo(10 * transport.roboports().size());
        assertThat(transport.logisticShare()).isGreaterThan(0.95);
    }

    @Test
    void theStoreHasPartsOfEveryKind() {
        ExportedBlueprint exported = export(SPACE_AGE, twoPacks(SPACE_AGE).robots(RobotNetwork.REPAIR).build(), FactoryStyle.COMPACT, null);
        List<SparePart> parts = exported.robots().spareParts();

        Set<String> built = new HashSet<>(exported.content().drawing().stream().map(DrawnEntity::name).toList());
        assertThat(parts).extracting(SparePart::itemId).containsAll(built).contains("repair-pack");
        assertThat(parts).allMatch(p -> p.count() > 0);
    }

    /** Beacons fill the ground between laboratories, and robots replace them together with their modules. */
    @Test
    void robotsLookAfterLaboratoriesWithBeacons() {
        BeaconSelection beacon = new BeaconSelection("beacon", null, 1, 1, List.of(new ModuleSelection("speed-module-3", null, 2)));
        ProductionPlan plan = plan(VANILLA_2).machine("research", "lab").perMinute("laboratories:60:automation+logistic", 60)
                .imported("automation-science-pack", "logistic-science-pack").laboratories(LaboratoryScheme.BEACON_RING)
                .machineSetup("lab", new MachineSetup(null, null, List.of(), List.of(beacon))).robots(RobotNetwork.TRANSPORT).build();
        RobotService robots = export(VANILLA_2, plan, FactoryStyle.COMPACT, null).robots();

        assertThat(robots.constructionShare()).isEqualTo(1);
        assertThat(robots.spareParts()).extracting(SparePart::itemId).contains("beacon", "speed-module-3");
    }

    /** Roboports ask for robots only since 2.0, and the chest had another name before. */
    @Test
    void blueprintsFollowTheVersionOfTheGame() {
        for (GameDataset dataset : List.of(VANILLA_1, VANILLA_2)) {
            boolean isModern = dataset == VANILLA_2;
            JsonNode blueprint = json(export(dataset, twoPacks(dataset).robots(RobotNetwork.TRANSPORT).build(), FactoryStyle.COMPACT, null));

            assertThat(blueprint.path("entities").valueStream().filter(e -> e.path("name").asText().equals("roboport")))
                    .isNotEmpty().allMatch(e -> e.has("request_filters") == isModern);
            assertThat(blueprint.path("entities").valueStream().map(e -> e.path("name").asText()))
                    .contains(isModern ? "storage-chest" : "logistic-chest-storage");
        }
        assertThat(json(export(VANILLA_2, twoPacks(VANILLA_2).robots(RobotNetwork.TRANSPORT).build(), FactoryStyle.COMPACT, null))
                .path("entities").valueStream().filter(e -> e.has("request_filters")).findFirst().orElseThrow()
                .path("request_filters").path("sections").path(0).path("filters").valueStream().map(f -> f.path("name").asText() + " " + f.path("count").asInt()))
                .containsExactly("construction-robot 10", "logistic-robot 10");
    }

    /** The simulation of robots is their range: a chest that no roboport reaches would stay empty. */
    @ParameterizedTest
    @CsvSource({"COMPACT, true, 6", "COMPACT, true, 3", "MAIN_BUS, true, 6", "MAIN_BUS, false, 6"})
    void robotsBringAmmunitionToEveryTurret(FactoryStyle style, boolean isModern, int margin) {
        GameDataset dataset = isModern ? SPACE_AGE : VANILLA_1;
        ProductionPlan plan = twoPacks(dataset).robots(RobotNetwork.TRANSPORT).defendedBy(everything(dataset, margin)).build();
        ExportedBlueprint exported = export(dataset, plan, style, null);
        RobotService robots = exported.robots();

        List<DrawnEntity> chests = exported.content().drawing().stream().filter(e -> e.name().contains("requester")).toList();
        assertThat(chests).isNotEmpty().allMatch(c -> robots.roboports().stream().anyMatch(r -> reaches(r, c, dataset.content().roboport().logisticDistance())));
        assertThat(exported.content().drawing()).allMatch(e -> robots.roboports().stream().anyMatch(r -> reaches(r, e, dataset.content().roboport().constructionDistance())));
        assertIsOneNetwork(robots, dataset.content().roboport());
        exported.defence().ammo().forEach(ammo -> assertThat(robots.spareParts()).contains(new SparePart(ammo.itemId(), null, 2 * ammo.chests() * ammo.order())));
        assertThat(exported.warnings()).noneMatch(w -> w.contains("skrzyń"));

        // Turrets protect the roboports, so none stands outside the wall.
        List<DrawnEntity> wall = exported.content().drawing().stream().filter(e -> e.name().equals("stone-wall")).toList();
        double left = wall.stream().mapToDouble(DrawnEntity::x).min().orElseThrow();
        double top = wall.stream().mapToDouble(DrawnEntity::y).min().orElseThrow();
        double right = wall.stream().mapToDouble(DrawnEntity::x).max().orElseThrow();
        double bottom = wall.stream().mapToDouble(DrawnEntity::y).max().orElseThrow();
        assertThat(robots.roboports()).allMatch(r -> r.x() > left && r.x() + r.width() <= right && r.y() > top && r.y() + r.height() <= bottom);
    }

    @Test
    void withoutTransportABeltBringsTheAmmunition() {
        ProductionPlan plan = twoPacks(VANILLA_2).robots(RobotNetwork.REPAIR).defendedBy(everything(VANILLA_2, 6)).build();
        ExportedBlueprint exported = export(VANILLA_2, plan, FactoryStyle.COMPACT, null);

        assertThat(exported.content().drawing()).noneMatch(e -> e.name().contains("requester"));
        assertThat(exported.defence().ammo()).allMatch(a -> a.order() == 0).anyMatch(a -> a.onBelt() > 0);
        assertThat(exported.robots().constructionShare()).isEqualTo(1);
    }

    /** Chests with products and the workshop only take what is left over, and robots reach every one of them. */
    @ParameterizedTest
    @CsvSource({"COMPACT, true, false", "MAIN_BUS, true, false", "MAIN_BUS, true, true", "COMPACT, false, true"})
    void theWorkshopMakesSparePartsFromTheFactorysItems(FactoryStyle style, boolean isModern, boolean isDefended) {
        GameDataset dataset = isModern ? VANILLA_2 : VANILLA_1;
        Plans plans = twoPacks(dataset).robots(RobotNetwork.WORKSHOP);
        ProductionPlan plan = (isDefended ? plans.defendedBy(everything(dataset, 6)) : plans).build();
        ExportedBlueprint exported = export(dataset, plan, style, null);
        RobotService robots = exported.robots();
        RobotSupplies supplies = robots.supplies();

        assertThat(supplies.offers()).contains("iron-plate", "copper-plate", "electronic-circuit");
        assertThat(supplies.made()).extracting(SparePart::itemId).doesNotHaveDuplicates().contains("repair-pack", "transport-belt", "inserter");
        assertThat(robots.spareParts()).extracting(SparePart::itemId).containsAll(supplies.made().stream().map(SparePart::itemId).toList());
        assertThat(exported.content().drawing()).filteredOn(e -> e.name().contains("requester") || e.name().contains("passive-provider")).isNotEmpty()
                .allMatch(c -> robots.roboports().stream().anyMatch(r -> reaches(r, c, dataset.content().roboport().logisticDistance())));
        assertThat(exported.content().drawing()).allMatch(e -> robots.roboports().stream().anyMatch(r -> reaches(r, e, dataset.content().roboport().constructionDistance())));
        assertIsOneNetwork(robots, dataset.content().roboport());
        assertThat(exported.warnings()).noneMatch(w -> w.contains("skrzyń"));
        assertWorks(plan, game(dataset, plan, exported), 1800);
    }

    /** Requests moved to sections in 2.0, and an output inserter stops when the network has enough. */
    @Test
    void theWorkshopFollowsTheVersionOfTheGame() {
        for (GameDataset dataset : List.of(VANILLA_1, VANILLA_2)) {
            boolean isModern = dataset == VANILLA_2;
            ExportedBlueprint exported = export(dataset, twoPacks(dataset).robots(RobotNetwork.WORKSHOP).build(), FactoryStyle.COMPACT, null);
            List<JsonNode> entities = json(exported).path("entities").valueStream().toList();

            assertThat(entities).filteredOn(e -> e.path("name").asText().equals(isModern ? "requester-chest" : "logistic-chest-requester"))
                    .isNotEmpty().allMatch(e -> isModern ? e.path("request_filters").has("sections") : e.path("request_filters").isArray());
            assertThat(entities).filteredOn(e -> e.path("name").asText().equals(isModern ? "passive-provider-chest" : "logistic-chest-passive-provider"))
                    .hasSizeGreaterThan(exported.robots().supplies().offers().size());
            assertThat(entities).filteredOn(e -> e.path("control_behavior").path("connect_to_logistic_network").asBoolean()).isNotEmpty()
                    .allMatch(e -> e.path("control_behavior").path("logistic_condition").path("constant").asInt() > 0);
        }
    }

    @Test
    void onlyTheWorkshopTakesItemsFromTheFactory() {
        ExportedBlueprint exported = export(VANILLA_2, twoPacks(VANILLA_2).robots(RobotNetwork.TRANSPORT).build(), FactoryStyle.COMPACT, null);

        assertThat(exported.robots().supplies()).isNull();
        assertThat(exported.content().drawing()).noneMatch(e -> e.name().contains("passive-provider"));
    }

    private static DefenceSettings everything(GameDataset dataset, int margin) {
        return new DefenceSettings(dataset.content().defences().stream().map(Defence::id).toList(), null, margin);
    }

    @Test
    void withoutRobotsNothingChanges() {
        ExportedBlueprint exported = export(VANILLA_2, twoPacks(VANILLA_2).build(), FactoryStyle.COMPACT, null);

        assertThat(exported.robots()).isNull();
        assertThat(exported.content().drawing()).noneMatch(e -> e.name().equals("roboport") || e.name().equals("storage-chest"));
    }

    private static void assertIsOneNetwork(RobotService robots, Roboport roboport) {
        Set<Area> network = new HashSet<>(Set.of(robots.roboports().getFirst()));
        while (network.addAll(robots.roboports().stream()
                .filter(r -> network.stream().anyMatch(n -> centreDistance(r, n) <= 2 * roboport.logisticDistance())).toList())) {
            // Goes on until nothing new is in reach.
        }
        assertThat(network).hasSameSizeAs(robots.roboports());
    }

    private static void assertHavePower(ExportedBlueprint exported, String poleId) {
        double reach = VANILLA_2.content().electricPoles().stream().filter(p -> p.id().equals(poleId)).findFirst().orElseThrow().supplyDistance();
        List<DrawnEntity> poles = exported.content().drawing().stream().filter(e -> e.name().equals(poleId)).toList();
        assertThat(exported.robots().roboports()).allMatch(r -> poles.stream().anyMatch(p ->
                Math.abs(p.x() + p.width() / 2.0 - r.x() - r.width() / 2.0) < reach + r.width() / 2.0
                        && Math.abs(p.y() + p.height() / 2.0 - r.y() - r.height() / 2.0) < reach + r.height() / 2.0));
        // A tree of wires joins all poles when it has one wire less than there are poles.
        assertThat(json(exported).path("wires")).hasSize(poles.size() - 1);
    }

    private static boolean reaches(Area roboport, DrawnEntity entity, double distance) {
        return Math.abs(roboport.x() + roboport.width() / 2.0 - entity.x() - entity.width() / 2.0) <= distance
                && Math.abs(roboport.y() + roboport.height() / 2.0 - entity.y() - entity.height() / 2.0) <= distance;
    }

    private static double centreDistance(Area a, Area b) {
        return Math.max(Math.abs(a.x() + a.width() / 2.0 - b.x() - b.width() / 2.0), Math.abs(a.y() + a.height() / 2.0 - b.y() - b.height() / 2.0));
    }
}
