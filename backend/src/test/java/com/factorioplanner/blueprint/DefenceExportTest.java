package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintContent.DrawnEntity;
import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.FactoryBuilder.PoleChoice;
import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.defence.Defence;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.BeaconSelection;
import com.factorioplanner.production.DefenceSettings;
import com.factorioplanner.production.DefenceSettings.Strength;
import com.factorioplanner.production.LaboratoryPlace;
import com.factorioplanner.production.LaboratoryScheme;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.production.ModuleSelection;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.support.Plans;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

/** The simulation checks that every turret gets ammunition, fuel and electricity, and that the factory works as before. */
class DefenceExportTest {

    private static final String WALL = "stone-wall";
    private static final String MINE = "land-mine";

    private final BlueprintExporter exporter = ExportedGames.exporter();

    private ExportedBlueprint export(GameDataset dataset, ProductionPlan plan, FactoryStyle style, PoleChoice poles) {
        LayoutArrangement arrangement = style == FactoryStyle.MAIN_BUS ? LayoutArrangement.MAIN_BUS : LayoutArrangement.CHAIN;
        return exporter.export(dataset, plan, layout(dataset, plan, arrangement), "Test", poles, FactoryPart.ALL, style);
    }

    private ExportedBlueprint export(GameDataset dataset, ProductionPlan plan) {
        return export(dataset, plan, FactoryStyle.COMPACT, PoleChoice.DEFAULT);
    }

    private static DefenceSettings everything(GameDataset dataset) {
        return new DefenceSettings(dataset.content().defences().stream().map(Defence::id).toList(), null, null);
    }

    private static DefenceSettings only(String... buildings) {
        return new DefenceSettings(List.of(buildings), null, null);
    }

    private static Plans science(GameDataset dataset) {
        return plan(dataset).perMinute("automation-science-pack", 30).perMinute("logistic-science-pack", 30).perMinute("chemical-science-pack", 30);
    }

    private static long count(ExportedBlueprint exported, String name) {
        return json(exported).path("entities").valueStream().filter(e -> e.path("name").asText().equals(name)).count();
    }

    private static Stream<GameDataset> datasets() {
        return Stream.of(SPACE_AGE, VANILLA_2, VANILLA_1);
    }

    @ParameterizedTest
    @MethodSource("datasets")
    void factoryBehindEveryKindOfDefenceWorks(GameDataset dataset) {
        ProductionPlan plan = plan(dataset).perMinute("logistic-science-pack", 30).perMinute("plastic-bar", 60).defendedBy(everything(dataset)).build();
        ExportedBlueprint exported = export(dataset, plan);

        assertThat(exported.warnings()).isEmpty();
        assertThat(dataset.content().defences()).allSatisfy(d -> assertThat(count(exported, d.id())).as(d.id()).isPositive());
        // How well the factory does its work is a matter of other tests; here belts and pipes must not have been cut or mixed.
        assertWorks(plan, game(dataset, plan, exported), 1500);
    }

    @Test
    void laboratoriesWithBeaconsStandBehindDefence() {
        BeaconSelection beacon = new BeaconSelection("beacon", null, 1, 1, List.of(new ModuleSelection("speed-module-3", null, 2)));
        ProductionPlan plan = plan(SPACE_AGE).perMinute("laboratories:60:automation+logistic", 60).laboratories(LaboratoryScheme.BEACON_RING)
                .machineSetup("lab", new MachineSetup(null, null, null, List.of(beacon))).defendedBy(everything(SPACE_AGE)).build();
        ExportedBlueprint exported = export(SPACE_AGE, plan);

        assertThat(count(exported, "beacon")).isPositive();
        assertWorks(plan, game(SPACE_AGE, plan, exported), 4800);
    }

    @ParameterizedTest
    @EnumSource(Strength.class)
    void mainBusBehindDefenceWorks(Strength strength) {
        DefenceSettings all = everything(SPACE_AGE);
        ProductionPlan plan = plan(SPACE_AGE).perMinute("electronic-circuit", 120).defendedBy(new DefenceSettings(all.buildingIds(), strength, 10)).build();
        ExportedBlueprint exported = export(SPACE_AGE, plan, FactoryStyle.MAIN_BUS, PoleChoice.DEFAULT);

        assertThat(exported.warnings()).isEmpty();
        assertWorks(plan, game(SPACE_AGE, plan, exported), 1500);
    }

    /** One kind at a time leaves out the belt, the pipe or the electricity that the others need. */
    @ParameterizedTest
    @CsvSource({"small-electric-pole", "medium-electric-pole", "substation"})
    void everyKindStandsAlone(String poleId) {
        for (GameDataset dataset : List.of(SPACE_AGE, VANILLA_1)) {
            for (Defence defence : dataset.content().defences()) {
                ProductionPlan plan = plan(dataset).perMinute("logistic-science-pack", 30).defendedBy(only(defence.id())).build();
                ExportedBlueprint exported = export(dataset, plan, FactoryStyle.COMPACT, new PoleChoice(poleId, null));

                assertThat(count(exported, defence.id())).as(defence.id()).isGreaterThanOrEqualTo(4);
                assertThat(exported.defence().items()).containsEntry(defence.id(), (int) count(exported, defence.id()));
                game(dataset, plan, exported).run(0, 1);
            }
        }
    }

    @Test
    void longPipeHasPumps() {
        ProductionPlan plan = plan(SPACE_AGE).perMinute("automation-science-pack", 30)
                .defendedBy(new DefenceSettings(List.of("flamethrower-turret", "gun-turret"), null, 100)).build();
        ExportedBlueprint exported = export(SPACE_AGE, plan);

        assertThat(count(exported, "pump")).isGreaterThan(2);
        game(SPACE_AGE, plan, exported).run(0, 1);
    }

    /** The wall is closed: the outside is not connected with the factory, not even diagonally, except through the gates. */
    @Test
    void wallHasNoGaps() {
        ExportedBlueprint exported = export(SPACE_AGE, science(SPACE_AGE).defendedBy(only(WALL, MINE, "railgun-turret")).build());
        Set<List<Integer>> closed = json(exported).path("entities").valueStream().filter(e -> Set.of(WALL, "gate").contains(e.path("name").asText()))
                .map(DefenceExportTest::tile).collect(Collectors.toSet());
        closed.addAll(railguns(exported));
        int left = closed.stream().mapToInt(List::getFirst).min().orElseThrow() - 1;
        int top = closed.stream().mapToInt(List::getLast).min().orElseThrow() - 1;
        int right = closed.stream().mapToInt(List::getFirst).max().orElseThrow() + 1;
        int bottom = closed.stream().mapToInt(List::getLast).max().orElseThrow() + 1;

        Set<List<Integer>> outside = new HashSet<>(Set.of(List.of(left, top)));
        Deque<List<Integer>> open = new ArrayDeque<>(outside);
        while (!open.isEmpty()) {
            List<Integer> at = open.poll();
            for (int x = Math.max(left, at.getFirst() - 1); x <= Math.min(right, at.getFirst() + 1); x++) {
                for (int y = Math.max(top, at.getLast() - 1); y <= Math.min(bottom, at.getLast() + 1); y++) {
                    if (!closed.contains(List.of(x, y)) && outside.add(List.of(x, y))) {
                        open.add(List.of(x, y));
                    }
                }
            }
        }
        assertThat(outside).doesNotContain(List.of((left + right) / 2, (top + bottom) / 2));
        assertThat(count(exported, "gate")).isEqualTo(4 * 4 * 2);
        assertThat(json(exported).path("entities").valueStream().filter(e -> !isOutside(e)).map(DefenceExportTest::tile))
                .filteredOn(t -> outside.contains(t) && t.getLast() > top && t.getLast() < bottom && t.getFirst() > left && t.getFirst() < right).isEmpty();
    }

    /** They stand in the wall and close it like any other piece of it. */
    private static List<List<Integer>> railguns(ExportedBlueprint exported) {
        return json(exported).path("entities").valueStream().filter(e -> e.path("name").asText().equals("railgun-turret")).flatMap(e -> {
            boolean isTurned = e.path("direction").asInt() % 8 != 0;
            int width = isTurned ? 5 : 3;
            int height = isTurned ? 3 : 5;
            int left = (int) (e.path("position").path("x").asDouble() - width / 2.0);
            int top = (int) (e.path("position").path("y").asDouble() - height / 2.0);
            return IntStream.range(left, left + width).boxed().flatMap(x -> IntStream.range(top, top + height).mapToObj(y -> List.of(x, y)));
        }).toList();
    }

    /** Belts and pipes that pass the wall, and mines, are the only things outside it. */
    private static boolean isOutside(JsonNode entity) {
        String name = entity.path("name").asText();
        return name.contains("belt") || name.contains("pipe") || name.equals(MINE) || name.equals("display-panel");
    }

    private static List<Integer> tile(JsonNode entity) {
        return List.of((int) Math.floor(entity.path("position").path("x").asDouble()), (int) Math.floor(entity.path("position").path("y").asDouble()));
    }

    /** All belts and pipes end at the outer edge, on the side where they left the factory. */
    @ParameterizedTest
    @ValueSource(strings = {"LEFT", "RIGHT", "TOP", "BOTTOM"})
    void laboratoriesAndTheirBeltsFitInside(String side) {
        ProductionPlan plan = plan(SPACE_AGE).perMinute("automation-science-pack", 30).perMinute("logistic-science-pack", 30)
                .perMinute("laboratories:60:automation+logistic", 30)
                .laboratories(new LaboratoryPlace(LaboratoryPlace.Side.valueOf(side), null, null)).defendedBy(everything(SPACE_AGE)).build();
        ExportedBlueprint exported = export(SPACE_AGE, plan);

        assertThat(exported.warnings()).isEmpty();
        assertThat(exported.ports()).isNotEmpty().allSatisfy(p -> assertThat(distanceFromEdge(p, exported.content())).isZero());
        game(SPACE_AGE, plan, exported).run(10, 1);
    }

    /** Only the panels that say what goes where stand farther out. */
    private static double distanceFromEdge(Port port, BlueprintContent content) {
        List<DrawnEntity> buildings = content.drawing().stream().filter(e -> !e.name().equals("display-panel")).toList();
        return switch (port.edge()) {
            case NORTH -> port.y() - buildings.stream().mapToDouble(DrawnEntity::y).min().orElseThrow();
            case SOUTH -> buildings.stream().mapToDouble(e -> e.y() + e.height()).max().orElseThrow() - 1 - port.y();
            case WEST -> port.x() - buildings.stream().mapToDouble(DrawnEntity::x).min().orElseThrow();
            case EAST -> buildings.stream().mapToDouble(e -> e.x() + e.width()).max().orElseThrow() - 1 - port.x();
        };
    }

    @Test
    void flooringEndsBeforeTheDefence() {
        Plans plans = plan(SPACE_AGE).perMinute("automation-science-pack", 30).withFlooring("concrete");
        ExportedBlueprint open = export(SPACE_AGE, plans.build());
        ExportedBlueprint defended = export(SPACE_AGE, plans.defendedBy(only(WALL)).build());

        // Without a defence the signs in front of the belts count as well.
        assertThat(defended.flooring().count()).isPositive().isLessThanOrEqualTo(open.flooring().count());
        assertThat(defended.content().width()).isGreaterThan(open.content().width());
    }

    @Test
    void playerLearnsWhereAmmunitionGoes() {
        ExportedBlueprint exported = export(SPACE_AGE, plan(SPACE_AGE).perMinute("automation-science-pack", 30)
                .defendedBy(only("gun-turret", "rocket-turret", "artillery-turret")).build());

        Map<String, Integer> chests = exported.defence().ammo().stream().collect(Collectors.toMap(a -> a.itemId(), a -> a.chests()));
        assertThat(chests).containsEntry("firearm-magazine", 1).containsEntry("rocket", 1)
                .containsEntry("artillery-shell", exported.defence().items().get("artillery-turret"));
        assertThat(chests.values().stream().mapToInt(Integer::intValue).sum()).isEqualTo(exported.defence().items().get("steel-chest"));
        assertThat(exported.defence().ammo().getFirst().onBelt()).isPositive();
        assertThat(exported.defence().idleWatts()).isPositive();
    }

    @Test
    void nothingChosenMeansNoDefence() {
        Plans plans = plan(SPACE_AGE).perMinute("automation-science-pack", 30);
        ExportedBlueprint bare = export(SPACE_AGE, plans.build());

        assertThat(bare.defence()).isNull();
        assertThat(export(SPACE_AGE, plans.defendedBy(only()).build()).text()).isEqualTo(bare.text());
    }

    @Test
    void unknownBuildingIsRejected() {
        ProductionPlan plan = plan(SPACE_AGE).perMinute("automation-science-pack", 30).defendedBy(only("roboport")).build();

        assertThatThrownBy(() -> export(SPACE_AGE, plan)).isInstanceOf(InvalidRequestException.class);
    }
}
