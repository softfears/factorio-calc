package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.construction.FactoryBuilder.PoleChoice;
import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.factory.LayoutBalancer;
import com.factorioplanner.factory.LayoutCompleter;
import com.factorioplanner.factory.LayoutGenerator;
import com.factorioplanner.factory.LayoutOptimizer;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.BusDirection;
import com.factorioplanner.production.BusSide;
import com.factorioplanner.production.Compactness;
import com.factorioplanner.production.LogisticsSettings;
import com.factorioplanner.production.ModuleGoal;
import com.factorioplanner.production.PackBlockStyle;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.RobotNetwork;
import com.factorioplanner.simulation.GameSimulation;
import com.factorioplanner.support.Plans;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;

import static com.factorioplanner.blueprint.ExportedGames.assertWorks;
import static com.factorioplanner.blueprint.ExportedGames.game;
import static com.factorioplanner.support.Datasets.SPACE_AGE;
import static com.factorioplanner.support.Datasets.VANILLA_1;
import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Factories in which some machines once stood without an ingredient, or that could not be laid out at all. {@link ExportedGames#game}
 * checks that everything reaches every machine.
 */
class ConnectionsTest {

    private static final List<String> LATER_PACKS = List.of("logistic", "military", "chemical", "production", "utility");

    /** Gear and cable machines with speed modules take more than one side of a slow belt carries. */
    @Test
    void machinesFasterThanABeltGetTheirIngredients() {
        Plans plan = plan(SPACE_AGE).logistics(settings("transport-belt", Compactness.NORMAL, PackBlockStyle.PUZZLE, BusDirection.VERTICAL))
                .perMinute("laboratories:60:" + String.join("+", LATER_PACKS), 60);
        assertConnected(SPACE_AGE, fast(plan).build(), FactoryStyle.COMPACT);
    }

    @Test
    void mainBusServesMachinesFasterThanABelt() {
        Plans plan = plan(SPACE_AGE).logistics(settings("transport-belt", Compactness.TIGHTEST, PackBlockStyle.LINE, BusDirection.VERTICAL));
        assertConnected(SPACE_AGE, fast(packs(plan, LATER_PACKS, 10)).build(), FactoryStyle.MAIN_BUS);
    }

    @Test
    void noSplitterPushesItemsAgainstAnother() {
        Plans plan = plan(VANILLA_2).logistics(settings("fast-transport-belt", Compactness.NORMAL, PackBlockStyle.PUZZLE, BusDirection.VERTICAL))
                .modules(ModuleGoal.AUTO, 1).robots(RobotNetwork.REPAIR);
        assertConnected(VANILLA_2, packs(plan, List.of("automation", "logistic", "military", "chemical", "production"), 200)
                .machine("crafting", "assembling-machine-2").build(), FactoryStyle.MAIN_BUS);
    }

    /** A roboport between belts has no room for a pole right beside it. */
    @Test
    void substationsPowerRoboportsFromADistance() {
        Plans plan = plan(SPACE_AGE).logistics(new LogisticsSettings("transport-belt", null, null, null, BusSide.RIGHT, Compactness.TIGHT,
                PackBlockStyle.PUZZLE, BusDirection.HORIZONTAL)).modules(ModuleGoal.FEWER_MACHINES, 2).robots(RobotNetwork.WORKSHOP);
        assertConnected(SPACE_AGE, assembledBy(plan, "assembling-machine-2").machine("smelting", "steel-furnace").perMinute("assembling-machine-3", 3).build(), FactoryStyle.MAIN_BUS,
                new PoleChoice("substation", null));
    }

    /** A single machine would need three belts of cables. Slower ones that share the work can be served. */
    @ParameterizedTest
    @EnumSource(FactoryStyle.class)
    void machinesTooFastForTheirBeltsAreDivided(FactoryStyle style) {
        Plans plan = plan(SPACE_AGE).logistics(settings("transport-belt", Compactness.NORMAL, PackBlockStyle.PUZZLE, BusDirection.VERTICAL));
        ProductionPlan circuits = assembledBy(plan, "assembling-machine-3").modules(ModuleGoal.FEWER_MACHINES, 3).perMinute("electronic-circuit", 300).build();
        ExportedBlueprint exported = assertConnected(SPACE_AGE, circuits, style);
        assertThat(exported.warnings()).noneMatch(w -> w.contains("nie nadążą"));
        assertWorks(circuits, game(SPACE_AGE, circuits, exported), 900);
    }

    /** The large machine for quantum processors has a pipe right beside it, which others must not touch. */
    @Test
    void pipesKeepTheirDistanceToThoseBesideMachines() {
        assertConnected(SPACE_AGE, plan(SPACE_AGE).logistics(new LogisticsSettings(null, null, null, null, null, Compactness.NORMAL, null, null))
                .perMinute("quantum-processor", 10).build(), FactoryStyle.COMPACT);
    }

    /** A substation may stand above the entrance of an area, where branches to others beside it run. */
    @Test
    void branchesOfTheBusPassPolesOfTheAreas() {
        Plans plan = plan(VANILLA_2).logistics(new LogisticsSettings("transport-belt", null, null, null, BusSide.BOTH, Compactness.LOOSE,
                PackBlockStyle.FACTORIES, BusDirection.VERTICAL));
        assertConnected(VANILLA_2, packs(assembledBy(plan, "assembling-machine-2"), List.of("automation", "chemical", "utility"), 110).build(),
                FactoryStyle.MAIN_BUS, new PoleChoice("substation", null));
    }

    /** Pressing the factory keeps the place for laboratories, which is larger than what stands on it. */
    @Test
    void laboratoriesWithSubstationsFitBelowAMainBus() {
        Plans plan = plan(VANILLA_1).logistics(new LogisticsSettings("fast-transport-belt", null, null, null, BusSide.LEFT, Compactness.TIGHT,
                PackBlockStyle.GRID, BusDirection.VERTICAL)).modules(ModuleGoal.FEWER_MACHINES, 2).machine("smelting", "electric-furnace");
        assertConnected(VANILLA_1, assembledBy(plan, "assembling-machine-2").perMinute("laboratories:60:automation+logistic+military", 30).build(),
                FactoryStyle.MAIN_BUS, new PoleChoice("substation", null));
    }

    /** Oil refining leaves a fluid over that nothing at the end of the bus uses. */
    @Test
    void spareFluidPassesTheScienceBlock() {
        Plans plan = plan(VANILLA_1).logistics(settings("fast-transport-belt", Compactness.NORMAL, PackBlockStyle.PUZZLE, BusDirection.HORIZONTAL))
                .modules(ModuleGoal.AUTO, 1).machine("smelting", "steel-furnace").perMinute("uranium-235", 3).perMinute("production-science-pack", 3);
        assertConnected(VANILLA_1, plan.build(), FactoryStyle.MAIN_BUS);
    }

    /** Bioflux and its nutrients need each other, and one of the machines that make them is hardly used at all. */
    @Test
    void machinesThatOnlyMakeTracesDoNotAskForFullBelts() {
        ProductionPlan plan = plan(SPACE_AGE).logistics(settings("fast-transport-belt", Compactness.NORMAL, PackBlockStyle.PUZZLE, BusDirection.HORIZONTAL))
                .modules(ModuleGoal.FEWER_MACHINES, 2).machine("smelting", "electric-furnace")
                .perMinute("efficiency-module-3", 5).perMinute("fusion-power-cell", 5).build();
        assertThat(assertConnected(SPACE_AGE, plan, FactoryStyle.MAIN_BUS).ports()).filteredOn(p -> p.itemId().equals("nutrients"))
                .allSatisfy(p -> assertThat(p.perSecond()).isLessThan(0.1));
    }

    /** Two idle machines for nutrients use bioflux, of which there is hardly more than the working one needs. */
    @Test
    void idleMachinesDoNotUseUpWhatTheBusGets() {
        ProductionPlan plan = plan(SPACE_AGE).logistics(new LogisticsSettings("fast-transport-belt", null, null, null, BusSide.RIGHT, Compactness.LOOSE,
                        PackBlockStyle.PUZZLE, BusDirection.VERTICAL)).modules(ModuleGoal.LESS_POWER, 1).machine("smelting", "steel-furnace")
                .perMinute("jelly", 60).perMinute("efficiency-module-2", 60).build();
        assertConnected(SPACE_AGE, plan, FactoryStyle.MAIN_BUS, new PoleChoice("substation", null));
    }

    /** Steel furnaces that stand beside their iron furnaces work half of the time here, and one of them was left without a partner. */
    @Test
    void optimizedFactoryWithBarelyUsedMachinesWorks() {
        ProductionPlan plan = plan(VANILLA_2).perMinute("logistic-science-pack", 10).perMinute("military-science-pack", 30).perMinute("tank", 0.5).build();
        LayoutBalancer balancer = new LayoutBalancer();
        LayoutOptimizer optimizer = new LayoutOptimizer(balancer, new LayoutCompleter(new ProductionCalculator(), new LayoutGenerator(), balancer));
        FactoryLayout optimized = optimizer.optimize(VANILLA_2, plan, ExportedGames.layout(VANILLA_2, plan, LayoutArrangement.CHAIN)).layout();
        GameSimulation game = game(VANILLA_2, plan, ExportedGames.exporter().export(VANILLA_2, plan, optimized, "Test", PoleChoice.DEFAULT, FactoryPart.ALL,
                FactoryStyle.COMPACT));
        plan.targets().forEach(t -> game.limitUse(t.itemId(), t.perSecond()));
        assertWorks(plan, game, 5400);
    }

    private static LogisticsSettings settings(String beltId, Compactness compactness, PackBlockStyle packs, BusDirection direction) {
        return new LogisticsSettings(beltId, null, null, null, BusSide.BOTH, compactness, packs, direction);
    }

    private static Plans packs(Plans plan, List<String> packs, double perMinute) {
        packs.forEach(p -> plan.perMinute(p + "-science-pack", perMinute));
        return plan;
    }

    private static Plans fast(Plans plan) {
        return assembledBy(plan, "assembling-machine-3").modules(ModuleGoal.FEWER_MACHINES, 2);
    }

    private static Plans assembledBy(Plans plan, String machineId) {
        SPACE_AGE.content().machines().stream().filter(m -> m.id().equals(machineId)).flatMap(m -> m.categories().stream()).forEach(c -> plan.machine(c, machineId));
        return plan;
    }

    private static ExportedBlueprint assertConnected(GameDataset dataset, ProductionPlan plan, FactoryStyle style) {
        return assertConnected(dataset, plan, style, PoleChoice.DEFAULT);
    }

    private static ExportedBlueprint assertConnected(GameDataset dataset, ProductionPlan plan, FactoryStyle style, PoleChoice poles) {
        LayoutArrangement arrangement = style == FactoryStyle.MAIN_BUS ? LayoutArrangement.MAIN_BUS : LayoutArrangement.CHAIN;
        ExportedBlueprint exported = ExportedGames.exporter().export(dataset, plan, ExportedGames.layout(dataset, plan, arrangement), "Test", poles,
                FactoryPart.ALL, style);
        game(dataset, plan, exported);
        assertThat(exported.ports()).as("belts that only lead spare ingredients out").allSatisfy(p -> assertThat(p.perSecond()).isGreaterThan(1e-9));
        return exported;
    }
}
