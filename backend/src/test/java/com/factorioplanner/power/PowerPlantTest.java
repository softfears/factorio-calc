package com.factorioplanner.power;

import com.factorioplanner.calculation.CalculationResult;
import com.factorioplanner.calculation.CalculationResult.Notice;
import com.factorioplanner.calculation.CalculationResult.Step;
import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.LayoutAnalysis;
import com.factorioplanner.factory.LayoutAnalyzer;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.factory.LayoutBalancer;
import com.factorioplanner.factory.LayoutEdge;
import com.factorioplanner.factory.LayoutGenerator;
import com.factorioplanner.factory.LayoutNode;
import com.factorioplanner.factory.NodeType;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.planet.Planet;
import com.factorioplanner.production.PowerSettings;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.support.Plans;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Map;

import static com.factorioplanner.support.Datasets.SPACE_AGE;
import static com.factorioplanner.support.Datasets.VANILLA_1;
import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/** Expected numbers come from https://wiki.factorio.com/Power_production/Optimal_ratios unless noted otherwise. */
class PowerPlantTest {

    private final ProductionCalculator calculator = new ProductionCalculator();

    private static PowerSettings only(String source, double megawatts) {
        return new PowerSettings(source, null, false, megawatts, null);
    }

    private CalculationResult plant(GameDataset dataset, String planet, String source, double megawatts) {
        return calculator.calculate(dataset, plan(dataset).on(planet).poweredBy(only(source, megawatts)).build());
    }

    private static Step step(CalculationResult result, String recipe) {
        return result.steps().stream().filter(s -> s.recipeId().equals(recipe)).findFirst().orElseThrow();
    }

    @Test
    void onePumpFeedsTwoHundredBoilersAndFourHundredEngines() {
        CalculationResult result = plant(VANILLA_2, "nauvis", "steam", 360);

        assertThat(step(result, "generate:steam-engine").machinesBuilt()).isEqualTo(400);
        assertThat(step(result, "boil:boiler").machinesBuilt()).isEqualTo(200);
        assertThat(step(result, "pump:water").machinesBuilt()).isEqualTo(1);
        // 360 MW out of coal with 4 MJ.
        assertThat(step(result, "boil:boiler").fuel().itemId()).isEqualTo("coal");
        assertThat(step(result, "boil:boiler").fuel().perSecond()).isCloseTo(90, within(1e-6));
    }

    @Test
    void fourReactorsWithNeighboursGive480Megawatts() {
        CalculationResult result = plant(VANILLA_2, "nauvis", "nuclear", 480);

        assertThat(step(result, "burn:uranium-fuel-cell").machinesBuilt()).isEqualTo(4);
        assertThat(step(result, "boil:heat-exchanger").machinesBuilt()).isEqualTo(48);
        assertThat(step(result, "generate:steam-turbine").machinesBuilt()).isEqualTo(83);
        // Four cells in 200 seconds.
        assertThat(step(result, "burn:uranium-fuel-cell").craftsPerSecond()).isCloseTo(4 / 200.0, within(1e-6));
    }

    @Test
    void fuelProductionCoversFullBurnOfPhysicalModules() {
        for (boolean grouped : List.of(true, false)) {
            ProductionPlan plan = plan(VANILLA_2).perMinute("automation-science-pack", 45)
                    .poweredBy(new PowerSettings("nuclear", null, true, 70.0, grouped)).build();
            CalculationResult result = calculator.calculate(VANILLA_2, plan);
            var fuel = result.items().stream().filter(i -> i.itemId().equals("uranium-fuel-cell")).findFirst().orElseThrow();
            double rate = NuclearModules.of(VANILLA_2, grouped).fullFuelPerSecond(result.powerPlant().demandWatts());
            assertThat(fuel.produced() + fuel.imported()).isGreaterThanOrEqualTo(rate - 1e-6);
            assertThat(result.notices()).extracting(Notice::code).doesNotContain("POWER_NOT_SUSTAINABLE");
        }
    }

    @Test
    void reprocessingConsumesAllSpentFuelAndReturnsUranium() {
        for (boolean grouped : List.of(true, false)) {
            var plan = plan(VANILLA_2).perMinute("automation-science-pack", 45)
                    .poweredBy(new PowerSettings("nuclear", null, true, 2000.0, grouped)).build();
            var result = calculator.calculate(VANILLA_2, plan);
            var recycling = step(result, NuclearRecycling.REPROCESS);
            var spent = result.items().stream().filter(i -> i.itemId().equals(NuclearRecycling.SPENT)).findFirst().orElseThrow();
            assertThat(spent.surplus()).isCloseTo(0, within(1e-8));
            assertThat(spent.consumed()).isCloseTo(spent.produced(), within(1e-8));
            double recovered = recycling.outputs().stream().filter(a -> a.itemId().equals(NuclearRecycling.RECOVERED))
                    .mapToDouble(CalculationResult.Amount::perSecond).sum();
            double returned = result.flows().stream().filter(f -> NuclearRecycling.REPROCESS.equals(f.sourceRecipeId())
                    && NuclearRecycling.FUEL.equals(f.targetRecipeId()) && NuclearRecycling.RECOVERED.equals(f.itemId()))
                    .mapToDouble(CalculationResult.Flow::perSecond).sum();
            assertThat(returned).isCloseTo(recovered, within(1e-8));
            double fullBurn = NuclearModules.of(VANILLA_2, grouped).fullFuelPerSecond(result.powerPlant().demandWatts());
            assertThat(recycling.machinesBuilt() * 5 * recycling.speed() / VANILLA_2.recipe(NuclearRecycling.REPROCESS).seconds())
                    .isGreaterThanOrEqualTo(fullBurn - 1e-8);
        }
    }

    @Test
    void explicitSpentFuelTargetIsNotAutomaticallyReprocessed() {
        var result = calculator.calculate(VANILLA_2, plan(VANILLA_2).perMinute(NuclearRecycling.SPENT, 1)
                .poweredBy(only("nuclear", 40)).build());
        var spent = result.items().stream().filter(i -> i.itemId().equals(NuclearRecycling.SPENT)).findFirst().orElseThrow();
        assertThat(spent.demanded()).isCloseTo(1 / 60.0, within(1e-8));
        assertThat(result.notices()).extracting(Notice::code).doesNotContain("NUCLEAR_RECYCLING");
    }

    @Test
    void importedFreshFuelStillHasItsSpentCellsReprocessed() {
        var result = calculator.calculate(VANILLA_2, plan(VANILLA_2).imported(NuclearRecycling.FUEL)
                .poweredBy(only("nuclear", 40)).build());
        assertThat(step(result, NuclearRecycling.REPROCESS).machinesBuilt()).isPositive();
        assertThat(result.steps()).noneMatch(s -> s.recipeId().equals(NuclearRecycling.FUEL));
    }

    @Test
    void modulesUseIndependentReactorsWhenGroupingIsDisabled() {
        assertThat(NuclearModules.of(VANILLA_2, true).fullFuelPerSecond(150e6)).isCloseTo(2.0 / 200, within(1e-9));
        assertThat(NuclearModules.of(VANILLA_2, false).fullFuelPerSecond(150e6)).isCloseTo(4.0 / 200, within(1e-9));
    }

    /** Burning cells for what is left of them takes as many reactors whatever their bonus; the size used to jump between 6 and 7. */
    @Test
    void aGroupIsNeverSmallerThanTheReactorsItNeeds() {
        CalculationResult result = calculator.calculate(VANILLA_2, plan(VANILLA_2).perMinute("depleted-uranium-fuel-cell", 1.81).build());

        Step burning = step(result, "burn:uranium-fuel-cell");
        assertThat(burning.machinesRequired()).isCloseTo(6.033, within(1e-3));
        assertThat(burning.machinesBuilt()).isEqualTo(7);
        assertThat(result.notices()).extracting(CalculationResult.Notice::code).doesNotContain("POWER_NOT_SUSTAINABLE");
    }

    @Test
    void separateReactorsGetNoBonus() {
        PowerSettings separate = new PowerSettings("nuclear", null, false, 480.0, false);
        CalculationResult result = calculator.calculate(VANILLA_2, plan(VANILLA_2).poweredBy(separate).build());
        assertThat(step(result, "burn:uranium-fuel-cell").machinesBuilt()).isEqualTo(12);
    }

    @ParameterizedTest
    @CsvSource({"1,0", "2,1", "3,1.3333", "4,2", "8,2.5"})
    void bonusOfReactorsInTwoRows(int reactors, double bonus) {
        assertThat(ReactorGrid.bonus(reactors)).isCloseTo(bonus, within(1e-3));
        assertThat(ReactorGrid.smallestFor(reactors * (1 + ReactorGrid.bonus(reactors)))).isEqualTo(reactors);
    }

    /** The wiki rounds a day on Nauvis to 25 000 ticks, which gives 0.84; the game's prototypes say 25 200. */
    @ParameterizedTest
    @CsvSource({"nauvis,0.042,0.84672", "vulcanus,0.168,0.72576"})
    void solarPanelsAndAccumulatorsPerPlanet(String planet, double megawattsPerPanel, double accumulatorsPerPanel) {
        CalculationResult result = plant(SPACE_AGE, planet, "solar", 1000 * megawattsPerPanel);
        assertThat(step(result, "generate:solar-panel").machinesBuilt()).isEqualTo(1000);
        assertThat(result.powerPlant().accumulators()).isEqualTo((int) Math.ceil(1000 * accumulatorsPerPanel - 1e-6));
    }

    @Test
    void sunNeverSetsOnAPlatform() {
        assertThat(plant(SPACE_AGE, "shattered-planet", "solar", 1).powerPlant().accumulators()).isZero();
    }

    /** One tower heats four exchangers and turns 16 MJ of fuel into 40 MJ of heat. */
    @Test
    void heatingTowerMultipliesFuel() {
        CalculationResult result = plant(SPACE_AGE, "nauvis", "heating-tower", 40);
        assertThat(step(result, "heat:heating-tower").machinesBuilt()).isEqualTo(1);
        assertThat(step(result, "boil:heat-exchanger").machinesBuilt()).isEqualTo(4);
        assertThat(step(result, "heat:heating-tower").fuel().perSecond()).isCloseTo(4, within(1e-6));
    }

    /** Two reactors drive eight generators with 400 MW: https://wiki.factorio.com/Fusion_reactor */
    @Test
    void fusionReactorsReturnTheirCoolant() {
        CalculationResult result = plant(SPACE_AGE, "aquilo", "fusion", 400);
        assertThat(step(result, "burn:fusion-power-cell").machinesBuilt()).isEqualTo(2);
        assertThat(step(result, "generate:fusion-generator").machinesBuilt()).isEqualTo(8);
        assertThat(step(result, "burn:fusion-power-cell").craftsPerSecond()).isCloseTo(2 / 400.0, within(1e-9));
        assertThat(step(result, "fluoroketone-cooling").craftsPerSecond() * 10).isCloseTo(8, within(1e-6));
        assertThat(result.steps()).noneMatch(s -> s.recipeId().equals("fluoroketone"));
    }

    @Test
    void plantCoversTheFactoryAndItself() {
        for (Planet planet : SPACE_AGE.content().planets()) {
            for (String source : planet.powerSources()) {
                Plans goal = plan(SPACE_AGE).on(planet.id()).perMinute(goalOf(planet.id()), 60);
                CalculationResult result = calculator.calculate(SPACE_AGE, goal.poweredBy(PowerSettings.of(source)).build());
                String place = planet.id() + "/" + source;
                assertThat(result.notices()).as(place).extracting(Notice::code).doesNotContain("POWER_NOT_SUSTAINABLE", "WRONG_PLANET");
                assertThat(result.powerPlant().demandWatts()).as(place)
                        .isCloseTo(result.power().peakElectricWatts(), within(result.power().peakElectricWatts() * 1e-5));
                assertThat(result.powerPlant().capacityWatts()).as(place)
                        .isGreaterThanOrEqualTo(result.powerPlant().demandWatts() * (1 - 1e-9));
            }
        }
    }

    private static String goalOf(String planet) {
        return Map.of("nauvis", "chemical-science-pack", "vulcanus", "metallurgic-science-pack", "fulgora",
                "electromagnetic-science-pack", "gleba", "agricultural-science-pack", "aquilo", "cryogenic-science-pack",
                "shattered-planet", "promethium-science-pack").get(planet);
    }

    @Test
    void worksInTheOldestVersion() {
        assertThat(plant(VANILLA_1, "nauvis", "nuclear", 40).powerPlant().capacityWatts()).isGreaterThanOrEqualTo(40e6);
    }

    @Test
    void sourceHasToWorkOnThePlanet() {
        assertThatThrownBy(() -> plant(SPACE_AGE, "vulcanus", "lightning-collector", 1)).isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void drawnPlantDeliversWhatWasPlanned() {
        for (String source : List.of("steam", "solar", "nuclear", "fusion")) {
            for (LayoutArrangement arrangement : LayoutArrangement.values()) {
                ProductionPlan plan = plan(SPACE_AGE).on("nauvis").perMinute("chemical-science-pack", 60)
                        .poweredBy(PowerSettings.of(source)).build();
                FactoryLayout layout = new LayoutGenerator().generate(SPACE_AGE, plan, calculator.calculate(SPACE_AGE, plan), arrangement);
                LayoutAnalysis analysis = new LayoutAnalyzer().analyze(SPACE_AGE, plan, layout);
                assertThat(analysis.violations()).isEmpty();
                assertThat(analysis.targets()).as(source + arrangement)
                        .allSatisfy(t -> assertThat(t.delivered()).isGreaterThan(t.demanded() * 0.999));
                assertThat(analysis.generatedWatts()).isGreaterThan(analysis.peakElectricWatts() * 0.999);
            }
        }
    }

    @Test
    void balancingResizesThePlantWithTheFactory() {
        ProductionPlan plan = plan(SPACE_AGE).on("nauvis").perMinute("chemical-science-pack", 60).poweredBy(PowerSettings.of("nuclear")).build();
        FactoryLayout layout = new LayoutGenerator().generate(SPACE_AGE, plan, calculator.calculate(SPACE_AGE, plan));
        FactoryLayout larger = new FactoryLayout(layout.nodes().stream().map(n -> n.id().equals("target/chemical-science-pack")
                ? new LayoutNode(n.id(), n.type(), null, n.itemId(), null, null, 10.0, 0, 0) : n).toList(), layout.edges());

        var change = new LayoutBalancer().balance(SPACE_AGE, plan, larger);
        LayoutAnalysis analysis = new LayoutAnalyzer().analyze(SPACE_AGE, plan, change.layout());

        assertThat(change.conflicts()).isEmpty();
        assertThat(analysis.peakElectricWatts()).isGreaterThan(50e6);
        assertThat(analysis.generatedWatts()).isGreaterThan(analysis.peakElectricWatts() * 0.999);
        assertThat(analysis.targets()).allSatisfy(t -> assertThat(t.delivered()).isGreaterThan(t.demanded() * 0.999));
    }

    @Test
    void turbineDoesNotAcceptSteamFromABoiler() {
        FactoryLayout layout = new FactoryLayout(List.of(
                new LayoutNode("boiler", NodeType.MACHINES, "boil:boiler", null, 1, null, null, 0, 0),
                new LayoutNode("turbine", NodeType.MACHINES, "generate:steam-turbine", null, 1, null, null, 0, 0)),
                List.of(new LayoutEdge("e", "boiler", "turbine", "steam", null, 1)));
        assertThat(new LayoutAnalyzer().analyze(SPACE_AGE, plan(SPACE_AGE).build(), layout).violations()).hasSize(1);
    }
}
