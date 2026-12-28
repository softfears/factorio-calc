package com.factorioplanner.calculation;

import com.factorioplanner.calculation.CalculationResult.ItemBalance;
import com.factorioplanner.calculation.CalculationResult.Step;
import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.LayoutAnalysis.Status;
import com.factorioplanner.factory.LayoutAnalyzer;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.factory.LayoutBalancer;
import com.factorioplanner.factory.LayoutCompleter;
import com.factorioplanner.factory.LayoutGenerator;
import com.factorioplanner.factory.LayoutOptimizer;
import com.factorioplanner.factory.NodeType;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.item.Item;
import com.factorioplanner.production.BeaconSelection;
import com.factorioplanner.production.LaboratoryScheme;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.production.ModuleSelection;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.recipe.Research;
import com.factorioplanner.support.Plans;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.stream.Collectors;

import static com.factorioplanner.support.Datasets.SPACE_AGE;
import static com.factorioplanner.support.Datasets.VANILLA_1;
import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class ResearchTest {

    private static final double EPS = 1e-6;
    /** 30 seconds, one red and one green pack per unit. */
    private static final String SPEED_1 = "research:research-speed-1";
    /** 60 seconds, and every pack but the military one. */
    private static final String MINING_4 = "research:mining-productivity-4";
    private static final String RED_AND_GREEN = "laboratories:%d:automation+logistic";

    private static CalculationResult calculate(GameDataset dataset, Plans plan) {
        return new ProductionCalculator().calculate(dataset, plan.build());
    }

    private static Step step(CalculationResult result, String recipe) {
        return result.steps().stream().filter(s -> s.recipeId().equals(recipe)).findFirst().orElseThrow();
    }

    private static ItemBalance item(CalculationResult result, String item) {
        return result.items().stream().filter(i -> i.itemId().equals(item)).findFirst().orElseThrow();
    }

    private static MachineSetup setup(String machine, ModuleSelection... modules) {
        return new MachineSetup(machine, null, List.of(modules), null);
    }

    @Test
    void sixtyUnitsPerMinuteOfHalfAMinuteNeedThirtyLabs() {
        CalculationResult result = calculate(VANILLA_2, plan(VANILLA_2).perMinute(SPEED_1, 60));

        assertThat(step(result, SPEED_1).machineId()).isEqualTo("lab");
        assertThat(step(result, SPEED_1).machinesBuilt()).isEqualTo(30);
        assertThat(item(result, "automation-science-pack").produced()).isCloseTo(1, within(EPS));
        assertThat(item(result, "logistic-science-pack").consumed()).isCloseTo(1, within(EPS));
        assertThat(item(result, SPEED_1).transport().built()).isEqualTo(1);
        assertThat(step(result, SPEED_1).inserters().outputPerMachine()).isZero();
    }

    @Test
    void speedResearchMultipliesTheEffectOfModules() {
        CalculationResult result = calculate(VANILLA_2, plan(VANILLA_2).perMinute(SPEED_1, 60).research("lab-research-speed", 2)
                .recipeSetup(SPEED_1, setup("lab", new ModuleSelection("speed-module", null, 2))));

        // Measured in the game: 1.5 * 1.4.
        assertThat(step(result, SPEED_1).speed()).isCloseTo(2.1, within(EPS));
        assertThat(step(result, SPEED_1).machinesRequired()).isCloseTo(30 / 2.1, within(EPS));
    }

    @Test
    void speedResearchEndsWithItsLastLevel() {
        CalculationResult result = calculate(VANILLA_1, plan(VANILLA_1).perMinute(SPEED_1, 60).research("lab-research-speed", 50));

        assertThat(step(result, SPEED_1).speed()).isCloseTo(3.5, within(EPS));
        assertThatThrownBy(() -> calculate(VANILLA_1, plan(VANILLA_1).perMinute(SPEED_1, 60).research("unknown", 1)))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void biolabTakesHalfOfThePacks() {
        CalculationResult result = calculate(SPACE_AGE, plan(SPACE_AGE).on("nauvis").perMinute(SPEED_1, 60).machine("research", "biolab"));

        assertThat(step(result, SPEED_1).machinesBuilt()).isEqualTo(15);
        assertThat(item(result, "automation-science-pack").consumed()).isCloseTo(0.5, within(EPS));
    }

    @Test
    void productivityResearchAddsToModulesAndSavesPacks() {
        CalculationResult result = calculate(SPACE_AGE, plan(SPACE_AGE).perMinute(SPEED_1, 60).research("research-productivity", 2)
                .recipeSetup(SPEED_1, setup("lab", new ModuleSelection("productivity-module-3", null, 2))));

        assertThat(step(result, SPEED_1).productivity()).isCloseTo(0.4, within(EPS));
        assertThat(item(result, "automation-science-pack").consumed()).isCloseTo(1 / 1.4, within(EPS));
    }

    @Test
    void labsTakeNoQualityModules() {
        assertThatThrownBy(() -> calculate(SPACE_AGE, plan(SPACE_AGE).perMinute(SPEED_1, 60)
                .recipeSetup(SPEED_1, setup("lab", new ModuleSelection("quality-module", null, 1))))).isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void packsFromElsewhereAreDelivered() {
        CalculationResult result = calculate(SPACE_AGE, plan(SPACE_AGE).on("vulcanus").perMinute("research:turbo-transport-belt", 60));

        assertThat(item(result, "metallurgic-science-pack").produced()).isCloseTo(1, within(EPS));
        assertThat(SPACE_AGE.recipe("research:turbo-transport-belt").ingredients()).allSatisfy(pack -> {
            ItemBalance balance = item(result, pack.item());
            assertThat(balance.produced() + balance.imported()).isCloseTo(1, within(EPS));
        });
    }

    @Test
    void technologiesTellWhatTheyCostAndUnlock() {
        assertThat(VANILLA_2.recipe("research:chemical-science-pack").research())
                .isEqualTo(new Research(75, false, List.of("chemical-science-pack")));
        assertThat(VANILLA_2.recipe(MINING_4).research()).isEqualTo(new Research(2500, true, List.of()));
        assertThat(VANILLA_1.recipe("research:space-science-pack").research().unlocks()).containsExactly("space-science-pack");
        assertThat(SPACE_AGE.findRecipe("research:steam-power")).as("researched without packs").isEmpty();
    }

    /** Nobody chose a technology: the number of laboratories follows from the packs that the factory makes. */
    @ParameterizedTest
    @CsvSource({"10, 60, 10", "60, 60, 60", "100, 60, 100", "100, 30, 50", "1000, 60, 1000"})
    void laboratoriesNeedNoTechnology(double sciencePerMinute, int cycle, int laboratories) {
        String work = RED_AND_GREEN.formatted(cycle);
        CalculationResult result = calculate(VANILLA_2, plan(VANILLA_2).perMinute(work, sciencePerMinute));

        assertThat(step(result, work).machinesBuilt()).isEqualTo(laboratories);
        for (String pack : List.of("automation-science-pack", "logistic-science-pack")) {
            assertThat(item(result, pack).produced() * 60).isCloseTo(sciencePerMinute, within(EPS));
        }
    }

    /** The arrangement decides how many beacons reach a laboratory, whatever the equipment says. The modules are the player's. */
    @ParameterizedTest
    @CsvSource({"DIRECT, lab, 0, 100", "PAIRS, lab, 0, 100", "SHARED_BEACONS, lab, 4, 25", "BEACON_ROWS, lab, 8, 20", "BEACON_RING, lab, 12, 17", "BEACON_RING, biolab, 16, 15"})
    void beaconsFollowFromTheArrangement(LaboratoryScheme scheme, String laboratory, int beacons, int laboratories) {
        String work = RED_AND_GREEN.formatted(60);
        List<BeaconSelection> chosen = scheme.hasBeacons() ? List.of(new BeaconSelection("beacon", null, 1, 1, List.of(new ModuleSelection("speed-module-3", null, 2)))) : List.of();
        CalculationResult result = calculate(SPACE_AGE, plan(SPACE_AGE).on("nauvis").perMinute(work, 100).machine("research", laboratory)
                .machineSetup(laboratory, new MachineSetup(null, null, null, chosen)).laboratories(scheme));

        assertThat(step(result, work).setup().beacons().stream().mapToInt(BeaconSelection::count).sum()).isEqualTo(beacons);
        assertThat(step(result, work).machinesBuilt()).isEqualTo(laboratories);
    }

    /** Their bonuses give more research, but the factory still makes as many packs as the player asked for. */
    @Test
    void bonusesDoNotChangeTheNumberOfPacks() {
        String work = RED_AND_GREEN.formatted(60);
        CalculationResult biolabs = calculate(SPACE_AGE, plan(SPACE_AGE).on("nauvis").perMinute(work, 100).machine("research", "biolab"));
        assertThat(item(biolabs, "automation-science-pack").consumed() * 60).isCloseTo(100, within(EPS));
        assertThat(step(biolabs, work).machinesBuilt()).as("twice as fast, but half of each pack is saved").isEqualTo(100);

        CalculationResult productive = calculate(SPACE_AGE, plan(SPACE_AGE).perMinute(work, 100)
                .recipeSetup(work, setup("lab", new ModuleSelection("productivity-module-3", null, 2))));
        assertThat(item(productive, "automation-science-pack").consumed() * 60).isCloseTo(100, within(EPS));
        assertThat(step(productive, work).productivity()).isCloseTo(0.2, within(EPS));
        assertThat(step(productive, work).machinesRequired()).isCloseTo(100 / 0.7, within(EPS));
    }

    @ParameterizedTest
    @ValueSource(strings = {"laboratories:60:", "laboratories:60:iron-plate", "laboratories:0:automation", "laboratories:x:automation",
            "laboratories:99999:automation", "laboratories:60:automation+automation", "laboratories:automation"})
    void onlySciencePacksGoToLaboratories(String work) {
        assertThat(VANILLA_2.findRecipe(work)).isEmpty();
        assertThat(VANILLA_2.findItem(work)).isEmpty();
    }

    /** Ids of elements and connections grow with the number of packs. */
    @Test
    void laboratoriesForAllPacksMakeAValidLayout() {
        String packs = SPACE_AGE.content().items().stream().filter(Item::isSolid).map(Item::id).filter(i -> i.endsWith("-science-pack"))
                .map(i -> i.replace("-science-pack", "")).collect(Collectors.joining("+"));
        ProductionPlan plan = plan(SPACE_AGE).perMinute("laboratories:120:" + packs, 100).build();
        FactoryLayout layout = new LayoutGenerator().generate(SPACE_AGE, plan, new ProductionCalculator().calculate(SPACE_AGE, plan), LayoutArrangement.CHAIN);

        assertThat(packs.split("\\+")).hasSize(12);
        try (ValidatorFactory validators = Validation.buildDefaultValidatorFactory()) {
            assertThat(validators.getValidator().validate(layout)).isEmpty();
        }
    }

    @ParameterizedTest
    @EnumSource(LayoutArrangement.class)
    void packsGoStraightFromTheirMachinesToTheLabs(LayoutArrangement arrangement) {
        ProductionPlan plan = plan(VANILLA_2).perMinute(MINING_4, 30).build();
        FactoryLayout layout = new LayoutGenerator().generate(VANILLA_2, plan, new ProductionCalculator().calculate(VANILLA_2, plan), arrangement);

        List<String> packs = VANILLA_2.recipe(MINING_4).ingredients().stream().map(i -> i.item()).toList();
        assertThat(layout.nodes()).noneMatch(n -> n.type() == NodeType.BUS && packs.contains(n.itemId()));
        assertThat(layout.edges().stream().filter(e -> e.target().equals("recipe/" + MINING_4)).map(e -> e.itemId()))
                .containsExactlyInAnyOrderElementsOf(packs);

        LayoutBalancer balancer = new LayoutBalancer();
        FactoryLayout optimized = new LayoutOptimizer(balancer, new LayoutCompleter(new ProductionCalculator(), new LayoutGenerator(), balancer))
                .optimize(VANILLA_2, plan, layout).layout();
        var analysis = new LayoutAnalyzer().analyze(VANILLA_2, plan, optimized);
        assertThat(analysis.violations()).isEmpty();
        assertThat(analysis.targets()).singleElement().satisfies(t -> assertThat(t.delivered()).isCloseTo(0.5, within(1e-3)));
        assertThat(analysis.nodes()).filteredOn(n -> n.id().equals("recipe/" + MINING_4)).allMatch(n -> n.status() == Status.OK);
    }
}
