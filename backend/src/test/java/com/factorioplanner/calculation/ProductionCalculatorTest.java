package com.factorioplanner.calculation;

import com.factorioplanner.calculation.CalculationResult.FlowRole;
import com.factorioplanner.calculation.CalculationResult.ItemBalance;
import com.factorioplanner.calculation.CalculationResult.Step;
import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.common.Violation;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.item.Item;
import com.factorioplanner.logistics.Bottleneck;
import com.factorioplanner.logistics.ItemTransport;
import com.factorioplanner.production.BeaconSelection;
import com.factorioplanner.production.LogisticsSettings;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.production.ModuleSelection;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.support.Plans;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.stream.Stream;

import static com.factorioplanner.support.Datasets.SPACE_AGE;
import static com.factorioplanner.support.Datasets.VANILLA_1;
import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class ProductionCalculatorTest {

    private static final double EPS = 1e-6;

    private static CalculationResult calculate(GameDataset dataset, Plans plan) {
        return new ProductionCalculator().calculate(dataset, plan.build());
    }

    private static Step step(CalculationResult result, String recipe) {
        return result.steps().stream().filter(s -> s.recipeId().equals(recipe)).findFirst()
                .orElseThrow(() -> new AssertionError("no step " + recipe + " in " + result.steps().stream().map(Step::recipeId).toList()));
    }

    private static ItemBalance item(CalculationResult result, String item) {
        return result.items().stream().filter(i -> i.itemId().equals(item)).findFirst().orElseThrow();
    }

    private static MachineSetup machine(String id, ModuleSelection... modules) {
        return new MachineSetup(id, null, List.of(modules), null);
    }

    @Nested
    @DisplayName("60 electronic circuits per minute")
    class ElectronicCircuits {
        private final CalculationResult result = calculate(VANILLA_2, plan(VANILLA_2).perMinute("electronic-circuit", 60));

        @Test
        void expandsTheChainToOre() {
            assertThat(result.steps()).extracting(Step::recipeId).containsExactlyInAnyOrder("electronic-circuit",
                    "copper-cable", "iron-plate", "copper-plate", "mine:iron-ore", "mine:copper-ore", "mine:coal");
            assertThat(item(result, "copper-cable").consumed()).isCloseTo(3, within(EPS));
            assertThat(item(result, "iron-plate").consumed()).isCloseTo(1, within(EPS));
            assertThat(item(result, "copper-plate").consumed()).isCloseTo(1.5, within(EPS));
        }

        @Test
        void separatesTheoreticalNeedFromMachinesToBuild() {
            assertStep("electronic-circuit", 2.0 / 3, 1);
            assertStep("copper-cable", 1, 1);
            assertStep("iron-plate", 3.2, 4);
            assertStep("copper-plate", 4.8, 5);
            assertStep("mine:iron-ore", 2, 2);
            assertStep("mine:copper-ore", 3, 3);
            assertThat(step(result, "iron-plate").utilization()).isCloseTo(0.8, within(EPS));
        }

        private void assertStep(String recipe, double required, int built) {
            assertThat(step(result, recipe).machinesRequired()).as(recipe).isCloseTo(required, within(EPS));
            assertThat(step(result, recipe).machinesBuilt()).as(recipe).isEqualTo(built);
        }

        @Test
        void countsFuelOfFurnacesAsCoal() {
            // 8 furnaces * 90 kW / 4 MJ
            assertThat(item(result, "coal").consumed()).isCloseTo(0.18, within(EPS));
            assertThat(result.power().fuelWatts()).isCloseTo(720_000, within(1.0));
        }

        @Test
        void sumsElectricity() {
            // assemblers 1.667*150 kW + 2*5 kW drain, drills 5.36*90 kW
            assertThat(result.steps().stream().mapToDouble(s -> s.power().averageElectricWatts()).sum())
                    .isCloseTo(260_000 + 482_400, within(1.0));
            // 2 * 155 kW + 6 drills * 90 kW
            assertThat(result.power().peakElectricWatts() - result.power().inserterWatts()).isCloseTo(850_000, within(1.0));
        }

        @Test
        void addsElectricityOfInserters() {
            // Per second: furnaces 2.5 ore + 0.18 coal in, 2.5 plates out; cables 1.5 in, 3 out; circuits 4 in, 1 out.
            // One swing of the basic inserter carries one item: 14.7 kW * 70 ticks. Every inserter drains 0.4 kW.
            // Enough of them for machines at full speed: furnaces 9 * 2, cables 2 + 4, circuits 7 + 2.
            int inserters = 18 + 6 + 9;
            assertThat(result.power().averageElectricWatts() - 742_400)
                    .isCloseTo(14.68 * 14_700 * 70 / 60 + inserters * 400, within(1.0));
            assertThat(result.power().inserterWatts()).isGreaterThan(result.power().averageElectricWatts() - 742_400);
        }

        @Test
        void everyFlowIsARealDependency() {
            assertThat(result.flows()).allSatisfy(flow -> {
                if (flow.sourceRecipeId() != null) {
                    assertThat(VANILLA_2.recipe(flow.sourceRecipeId()).produces(flow.itemId())).isTrue();
                }
                if (flow.role() == FlowRole.INGREDIENT) {
                    assertThat(VANILLA_2.recipe(flow.targetRecipeId()).consumes(flow.itemId())).isTrue();
                }
            });
            assertThat(result.flows()).filteredOn(f -> f.role() == FlowRole.TARGET).singleElement()
                    .satisfies(f -> assertThat(f.perSecond()).isCloseTo(1, within(EPS)));
        }
    }

    @Test
    void perSecondAndPerMinuteAreTheSameDemand() {
        CalculationResult minute = calculate(VANILLA_2, plan(VANILLA_2).perMinute("iron-gear-wheel", 120));
        CalculationResult second = calculate(VANILLA_2, plan(VANILLA_2).perSecond("iron-gear-wheel", 2));

        assertThat(minute.steps()).isEqualTo(second.steps());
    }

    @Test
    void fasterMachineLowersTheCount() {
        CalculationResult slow = calculate(VANILLA_2, plan(VANILLA_2).perSecond("iron-gear-wheel", 5).machine("crafting", "assembling-machine-1"));
        CalculationResult fast = calculate(VANILLA_2, plan(VANILLA_2).perSecond("iron-gear-wheel", 5).machine("crafting", "assembling-machine-3"));

        assertThat(step(slow, "iron-gear-wheel").machinesRequired()).isCloseTo(5, within(EPS));
        assertThat(step(slow, "iron-gear-wheel").machinesBuilt()).isEqualTo(5);
        assertThat(step(fast, "iron-gear-wheel").machinesRequired()).isCloseTo(2, within(EPS));
    }

    @Test
    void importedItemIsNotExpanded() {
        CalculationResult result = calculate(VANILLA_2, plan(VANILLA_2).perSecond("iron-gear-wheel", 1).imported("iron-plate"));

        assertThat(result.steps()).extracting(Step::recipeId).containsExactly("iron-gear-wheel");
        assertThat(item(result, "iron-plate").imported()).isCloseTo(2, within(EPS));
    }

    @Test
    void productivityModulesLowerTheInputs() {
        CalculationResult result = calculate(VANILLA_2, plan(VANILLA_2).perSecond("electronic-circuit", 14)
                .recipeSetup("electronic-circuit", machine("assembling-machine-3", new ModuleSelection("productivity-module-3", null, 4))));

        Step step = step(result, "electronic-circuit");
        assertThat(step.craftsPerSecond()).isCloseTo(10, within(EPS));
        assertThat(item(result, "iron-plate").consumed()).isCloseTo(10, within(EPS));
        // speed 1.25 * 0.4 = 0.5, so one craft per second
        assertThat(step.machinesRequired()).isCloseTo(10, within(EPS));
    }

    @Test
    void sharedIntermediateIsMadeOnceForAllConsumers() {
        CalculationResult result = calculate(VANILLA_2, plan(VANILLA_2).perSecond("automation-science-pack", 1).perSecond("transport-belt", 2));

        // science 1 gear, belts 1 gear per 2 pieces
        assertThat(item(result, "iron-gear-wheel").consumed()).isCloseTo(2, within(EPS));
        assertThat(result.steps()).filteredOn(s -> s.recipeId().equals("iron-gear-wheel")).hasSize(1);
        assertThat(item(result, "iron-plate").consumed()).isCloseTo(5, within(EPS));
    }

    @Test
    void targetThatIsAlsoAnIntermediateIsAddedUp() {
        CalculationResult result = calculate(VANILLA_2, plan(VANILLA_2).perSecond("electronic-circuit", 1).perSecond("copper-cable", 4));

        assertThat(item(result, "copper-cable").produced()).isCloseTo(7, within(EPS));
        assertThat(item(result, "copper-cable").demanded()).isEqualTo(4);
    }

    @Nested
    class Oil {
        @Test
        void crackingUsesAllByProducts() {
            // 100 crude -> 25 heavy, 45 light, 55 gas; heavy -> 18.75 light; 63.75 light -> 42.5 gas; total 97.5
            CalculationResult result = calculate(VANILLA_2, plan(VANILLA_2).perSecond("petroleum-gas", 97.5));

            assertThat(item(result, "crude-oil").consumed()).isCloseTo(100, within(1e-4));
            assertThat(step(result, "advanced-oil-processing").machinesRequired()).isCloseTo(5, within(EPS));
            assertThat(step(result, "heavy-oil-cracking").machinesRequired()).isCloseTo(1.25, within(EPS));
            assertThat(step(result, "light-oil-cracking").machinesRequired()).isCloseTo(4.25, within(EPS));
            assertThat(result.items()).allSatisfy(i -> assertThat(i.surplus()).isZero());
        }

        @Test
        void byProductsWithoutCrackingAreReported() {
            CalculationResult result = calculate(VANILLA_2, plan(VANILLA_2).perSecond("petroleum-gas", 55).conversion());

            assertThat(item(result, "heavy-oil").surplus()).isCloseTo(25, within(EPS));
            assertThat(item(result, "light-oil").surplus()).isCloseTo(45, within(EPS));
            assertThat(result.notices()).filteredOn(n -> n.code().equals("SURPLUS")).hasSize(2);
        }

        @Test
        void alternativeRecipeChangesTheChain() {
            CalculationResult result = calculate(VANILLA_2,
                    plan(VANILLA_2).perSecond("petroleum-gas", 45).recipe("petroleum-gas", "basic-oil-processing"));

            assertThat(item(result, "crude-oil").consumed()).isCloseTo(100, within(EPS));
            assertThat(result.items()).extracting(ItemBalance::itemId).doesNotContain("water", "heavy-oil");
        }

        @Test
        void fieldYieldScalesPumpjacks() {
            // 10 oil per cycle at 100 %, 20 at 200 %
            CalculationResult result = calculate(VANILLA_2, plan(VANILLA_2).perSecond("crude-oil", 100).yield(200));

            assertThat(step(result, "mine:crude-oil").machinesRequired()).isCloseTo(5, within(EPS));
        }

        @Test
        void fluidsTravelInPipes() {
            CalculationResult result = calculate(VANILLA_2, plan(VANILLA_2).perSecond("water", 3000));

            ItemTransport transport = item(result, "water").transport();
            assertThat(transport.kind()).isEqualTo(ItemTransport.Kind.PIPE);
            assertThat(transport.required()).isCloseTo(2.5, within(EPS));
            assertThat(transport.built()).isEqualTo(3);
            assertThat(result.bottlenecks()).extracting(Bottleneck::type).contains(Bottleneck.Type.PIPE);
            assertThat(step(result, "pump:water").machinesRequired()).isCloseTo(2.5, within(EPS));
        }
    }

    @Test
    void uraniumMiningNeedsAcid() {
        CalculationResult result = calculate(VANILLA_2, plan(VANILLA_2).perSecond("uranium-ore", 1).withoutFuel());

        // mining time 2 at speed 0.5: 0.25 ore per second and drill
        assertThat(step(result, "mine:uranium-ore").machinesRequired()).isCloseTo(4, within(EPS));
        assertThat(item(result, "sulfuric-acid").consumed()).isCloseTo(1, within(EPS));
    }

    @Nested
    class Cycles {
        @Test
        void kovarexSustainsItself() {
            CalculationResult result = calculate(VANILLA_2,
                    plan(VANILLA_2).perMinute("uranium-235", 1).recipe("uranium-235", "kovarex-enrichment-process"));

            Step kovarex = step(result, "kovarex-enrichment-process");
            assertThat(result.cycles()).filteredOn(c -> c.recipeIds().contains("kovarex-enrichment-process"))
                    .singleElement().satisfies(c -> assertThat(c.sustainable()).isTrue());
            // uranium processing for the U-238 also yields some U-235, so slightly less than one craft per minute
            assertThat(kovarex.craftsPerSecond()).isLessThan(1.0 / 60).isGreaterThan(0.9 / 60);
            ItemBalance u235 = item(result, "uranium-235");
            assertThat(u235.produced() - u235.consumed()).isCloseTo(1.0 / 60, within(1e-9));
        }

        @Test
        void kovarexProductivityDoesNotMultiplyTheCatalyst() {
            CalculationResult result = calculate(VANILLA_2, plan(VANILLA_2).perSecond("uranium-235", 1)
                    .recipe("uranium-235", "kovarex-enrichment-process").imported("uranium-238")
                    .recipeSetup("kovarex-enrichment-process", machine("centrifuge", new ModuleSelection("productivity-module-3", null, 2))));

            // 41 out, 40 of it catalyst: 1 * 1.2 net
            assertThat(step(result, "kovarex-enrichment-process").craftsPerSecond()).isCloseTo(1 / 1.2, within(EPS));
        }

        @Test
        void barrellingInACircleIsReportedAndBroken() {
            CalculationResult result = calculate(VANILLA_2,
                    plan(VANILLA_2).perSecond("crude-oil", 50).recipe("crude-oil", "empty-crude-oil-barrel"));

            assertThat(result.cycles()).anySatisfy(c -> {
                assertThat(c.sustainable()).isFalse();
                assertThat(c.recipeIds()).contains("crude-oil-barrel", "empty-crude-oil-barrel");
                assertThat(c.importedItem()).isEqualTo("crude-oil-barrel");
            });
            assertThat(item(result, "crude-oil-barrel").imported()).isCloseTo(1, within(EPS));
            assertThat(result.notices()).extracting(CalculationResult.Notice::code).contains("CYCLE_UNSUSTAINABLE");
        }

        @Test
        void burnerDrillsDigTheirOwnCoal() {
            CalculationResult result = calculate(VANILLA_2,
                    plan(VANILLA_2).perSecond("coal", 1).machine("mining:basic-solid", "burner-mining-drill"));

            // one drill: 0.25 coal/s out, 150 kW / 4 MJ = 0.0375 coal/s in
            assertThat(step(result, "mine:coal").machinesRequired()).isCloseTo(1 / 0.2125, within(EPS));
            assertThat(result.cycles()).singleElement().satisfies(c -> assertThat(c.sustainable()).isTrue());
        }

        @Test
        void seedsReturnFromTheHarvest() {
            CalculationResult result = calculate(SPACE_AGE, plan(SPACE_AGE).perSecond("yumako-mash", 10));

            assertThat(result.notices()).extracting(CalculationResult.Notice::code).doesNotContain("CYCLE_UNSUSTAINABLE");
            assertThat(item(result, "yumako-seed").imported()).isZero();
        }
    }

    @Nested
    class SpaceAge {
        @Test
        void foundryCastingUsesBuiltInProductivity() {
            CalculationResult result = calculate(SPACE_AGE, plan(SPACE_AGE).perSecond("iron-plate", 3)
                    .recipe("iron-plate", "casting-iron").imported("molten-iron"));

            // 20 molten iron -> 2 plates, 1.5x productivity
            assertThat(item(result, "molten-iron").imported()).isCloseTo(20, within(EPS));
            assertThat(step(result, "casting-iron").productivity()).isEqualTo(0.5);
        }

        @Test
        void scrapRecyclingYieldsHolmium() {
            CalculationResult result = calculate(SPACE_AGE, plan(SPACE_AGE).perSecond("holmium-ore", 1).conversion());

            assertThat(item(result, "scrap").consumed()).isCloseTo(100, within(1e-4));
            assertThat(item(result, "iron-gear-wheel").surplus()).isCloseTo(20, within(1e-4));
        }

        @Test
        void spoilingNeedsTimeInsteadOfMachines() {
            CalculationResult result = calculate(SPACE_AGE, plan(SPACE_AGE).perSecond("iron-ore", 2)
                    .recipe("iron-ore", "spoil:iron-bacteria").imported("iron-bacteria"));

            Step step = step(result, "spoil:iron-bacteria");
            assertThat(step.machinesBuilt()).isZero();
            assertThat(step.itemsInProcess()).isCloseTo(120, within(EPS));
        }

        @Test
        void biochamberBurnsNutrients() {
            CalculationResult result = calculate(SPACE_AGE, plan(SPACE_AGE).perSecond("bioflux", 1));

            assertThat(step(result, "bioflux").fuel().itemId()).isEqualTo("nutrients");
            assertThat(item(result, "nutrients").produced()).isPositive();
        }
    }

    @Nested
    class RocketLaunch {
        @Test
        void oneSpaceAgeRocketPerMinuteNeedsThreeSilosForPartsBeforeLaunchTime() {
            CalculationResult result = calculate(SPACE_AGE, plan(SPACE_AGE).on("nauvis").perMinute("rocket-part", 50));
            Step parts = step(result, "rocket-part");
            assertThat(parts.machineId()).isEqualTo("rocket-silo");
            assertThat(parts.machinesRequired()).isCloseTo(2.5, within(EPS));
            assertThat(parts.machinesBuilt()).isEqualTo(3);
        }

        @Test
        void oldVersionNeedsRocketControlUnits() {
            CalculationResult result = calculate(VANILLA_1, plan(VANILLA_1).perMinute("space-science-pack", 1000));

            assertThat(item(result, "rocket-part").consumed() * 60).isCloseTo(100, within(EPS));
            assertThat(item(result, "rocket-control-unit").consumed() * 60).isCloseTo(1000, within(1e-4));
            assertThat(item(result, "satellite").consumed() * 60).isCloseTo(1, within(EPS));
        }

        @Test
        void launchTimeIgnoresModules() {
            CalculationResult result = calculate(VANILLA_1, plan(VANILLA_1).perMinute("space-science-pack", 1000)
                    .machineSetup("rocket-silo", machine(null, new ModuleSelection("productivity-module-3", null, 4))));

            assertThat(step(result, "launch:satellite").machinesRequired()).isCloseTo(40.6 / 60, within(EPS));
            assertThat(step(result, "rocket-part").productivity()).isCloseTo(0.4, within(EPS));
            assertThat(item(result, "rocket-part").produced() * 60).isCloseTo(100, within(EPS));
        }
    }

    @Nested
    class Logistics {
        @Test
        void countsBeltsAndReportsOverload() {
            CalculationResult result = calculate(VANILLA_2, plan(VANILLA_2).perSecond("iron-plate", 40));

            ItemTransport yellow = item(result, "iron-plate").transport();
            assertThat(yellow.required()).isCloseTo(40.0 / 15, within(EPS));
            assertThat(yellow.built()).isEqualTo(3);
            assertThat(result.bottlenecks()).anyMatch(b -> b.type() == Bottleneck.Type.BELT && b.elementId().equals("iron-plate"));
        }

        @Test
        void stackedTurboBeltCarries240PerSecond() {
            CalculationResult result = calculate(SPACE_AGE, plan(SPACE_AGE).perSecond("iron-plate", 240)
                    .logistics(new LogisticsSettings("turbo-transport-belt", 4, "stack-inserter", 7, null, null, null, null)));

            assertThat(item(result, "iron-plate").transport().unitCapacity()).isEqualTo(240);
            assertThat(item(result, "iron-plate").transport().built()).isEqualTo(1);
        }

        @Test
        void insertersFollowTheLoadOfOneMachine() {
            // 1 circuit/s on one assembler: 4 items in, 1 out; basic inserter moves 60/70 items per second
            CalculationResult result = calculate(VANILLA_2, plan(VANILLA_2).perSecond("electronic-circuit", 1));

            assertThat(step(result, "electronic-circuit").inserters().inputPerMachine()).isEqualTo(5);
            assertThat(step(result, "electronic-circuit").inserters().outputPerMachine()).isEqualTo(2);
        }
    }

    @Test
    void sharedBeaconsAreCountedOnce() {
        BeaconSelection beacon = new BeaconSelection("beacon", null, 8, 4, List.of(new ModuleSelection("speed-module", null, 2)));
        CalculationResult result = calculate(VANILLA_2, plan(VANILLA_2).perSecond("iron-gear-wheel", 100)
                .recipeSetup("iron-gear-wheel", new MachineSetup("assembling-machine-3", null, List.of(), List.of(beacon))));

        Step step = step(result, "iron-gear-wheel");
        assertThat(step.beaconsBuilt()).isEqualTo(step.machinesBuilt() * 2);
        assertThat(result.power().beaconWatts()).isEqualTo(step.beaconsBuilt() * 480_000.0);
    }

    @Test
    void emptyPlanGivesEmptyResult() {
        CalculationResult result = calculate(VANILLA_2, plan(VANILLA_2));

        assertThat(result.steps()).isEmpty();
        assertThat(result.power().averageElectricWatts()).isZero();
    }

    @Nested
    class InvalidPlans {
        @Test
        void reportsAllProblemsAtOnce() {
            assertViolations(plan(VANILLA_2).perSecond("unobtainium", 1).recipe("iron-plate", "copper-plate")
                            .machine("smelting", "assembling-machine-1").imported("nothing"),
                    "targets[0].itemId", "recipeChoices[iron-plate]", "machineChoices[smelting]", "importedItems");
        }

        @Test
        void rejectsProductivityInFinalProducts() {
            assertViolations(plan(VANILLA_2).perSecond("transport-belt", 1)
                            .recipeSetup("transport-belt", machine("assembling-machine-3", new ModuleSelection("productivity-module", null, 1))),
                    "recipeSetups[transport-belt].modules");
        }

        @Test
        void rejectsTooManyModules() {
            assertViolations(plan(VANILLA_2).perSecond("iron-gear-wheel", 1)
                            .recipeSetup("iron-gear-wheel", machine("assembling-machine-2", new ModuleSelection("speed-module", null, 3))),
                    "recipeSetups[iron-gear-wheel].modules");
        }

        @Test
        void rejectsProductivityInBeacons() {
            MachineSetup setup = new MachineSetup("assembling-machine-3", null, List.of(), List.of(
                    new BeaconSelection("beacon", null, 1, null, List.of(new ModuleSelection("productivity-module", null, 1)))));
            assertViolations(plan(VANILLA_2).perSecond("iron-gear-wheel", 1).recipeSetup("iron-gear-wheel", setup),
                    "recipeSetups[iron-gear-wheel].beacons");
        }

        @Test
        void rejectsMachineThatCannotRunTheRecipe() {
            assertViolations(plan(VANILLA_2).perSecond("iron-plate", 1).recipeSetup("iron-plate", machine("chemical-plant")),
                    "recipeSetups[iron-plate].machineId");
        }

        @Test
        void machineDefaultsSkipRecipesThatForbidTheModule() {
            CalculationResult result = calculate(VANILLA_2, plan(VANILLA_2).perSecond("transport-belt", 1)
                    .machine("crafting", "assembling-machine-3")
                    .machineSetup("assembling-machine-3", machine(null, new ModuleSelection("productivity-module-3", null, 4))));

            assertThat(step(result, "transport-belt").productivity()).isZero();
            assertThat(step(result, "iron-gear-wheel").productivity()).isCloseTo(0.4, within(EPS));
        }

        private void assertViolations(Plans plan, String... paths) {
            assertThatThrownBy(() -> calculate(VANILLA_2, plan)).isInstanceOfSatisfying(InvalidRequestException.class,
                    e -> assertThat(e.violations()).extracting(Violation::path).contains(paths));
        }
    }

    static Stream<GameDataset> datasets() {
        return Stream.of(SPACE_AGE, VANILLA_2, VANILLA_1);
    }

    /** Conservation of matter for every product of every version: a broad net under the hand-made cases. */
    @ParameterizedTest
    @MethodSource("datasets")
    void everyItemOfTheGameBalances(GameDataset dataset) {
        for (Item target : dataset.content().items()) {
            ProductionPlan plan = plan(dataset).perMinute(target.id(), 60).build();
            CalculationResult result = new ProductionCalculator().calculate(dataset, plan);
            for (ItemBalance i : result.items()) {
                double scale = Math.max(1, i.produced() + i.imported());
                assertThat(i.produced() + i.imported() - i.consumed() - i.demanded() - i.surplus())
                        .as("%s: %s", target.id(), i.itemId()).isCloseTo(0, within(1e-7 * scale));
                double delivered = result.flows().stream().filter(f -> f.itemId().equals(i.itemId()))
                        .mapToDouble(CalculationResult.Flow::perSecond).sum();
                assertThat(delivered).as("%s: flow of %s", target.id(), i.itemId())
                        .isCloseTo(i.produced() + i.imported(), within(1e-6 * scale));
            }
        }
    }

    @Test
    void furnaceModulesReachEveryFurnaceAndSaveDrills() {
        Plans modules = plan(VANILLA_2).perMinute("steel-plate", 120).machine("smelting", "electric-furnace")
                .machineSetup("electric-furnace", machine(null, new ModuleSelection("productivity-module-3", null, 2)));
        CalculationResult before = calculate(VANILLA_2, plan(VANILLA_2).perMinute("steel-plate", 120).machine("smelting", "electric-furnace"));
        CalculationResult after = calculate(VANILLA_2, modules);

        // 2/s of steel needs 10 iron plates; both steps save a sixth. A drill gives 0.5 ore/s.
        assertThat(step(before, "mine:iron-ore").machinesRequired()).isCloseTo(20, within(EPS));
        assertThat(step(after, "mine:iron-ore").machinesRequired()).isCloseTo(10 / 1.2 / 1.2 / 0.5, within(EPS));
        assertThat(step(after, "steel-plate").machinesRequired()).isCloseTo(2 / 1.2 * 16 / 1.4, within(EPS));
        assertThat(step(after, "iron-plate").machinesRequired()).isCloseTo(10 / 1.2 / 1.2 * 3.2 / 1.4, within(EPS));

        // 0.5 * (1 + 3 * 0.5)
        CalculationResult fastDrills = calculate(VANILLA_2,
                modules.machineSetup("electric-mining-drill", machine(null, new ModuleSelection("speed-module-3", null, 3))));
        assertThat(step(fastDrills, "mine:iron-ore").machinesRequired()).isCloseTo(10 / 1.2 / 1.2 / 1.25, within(EPS));
    }
}
