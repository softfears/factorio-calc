package com.factorioplanner.trial;

import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.blueprint.ExportedGames;
import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.construction.DesignedPace;
import com.factorioplanner.construction.ConstructedFactory.Reason;
import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.production.BusDirection;
import com.factorioplanner.production.BusSide;
import com.factorioplanner.production.Compactness;
import com.factorioplanner.production.LogisticsSettings;
import com.factorioplanner.production.ModuleGoal;
import com.factorioplanner.production.PackBlockStyle;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.Smelting;
import com.factorioplanner.support.Plans;
import com.factorioplanner.trial.TrialController.TrialRequest;
import com.factorioplanner.trial.TrialStatus.Product;
import com.factorioplanner.trial.TrialStatus.Stage;
import com.factorioplanner.world.WorldAssessor;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static com.factorioplanner.support.Datasets.VANILLA_2;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.withinPercentage;

/** The actual Factorio server, with empty belts and only the declared external inputs supplied. */
@EnabledIfEnvironmentVariable(named = "FACTORIO_EXECUTABLE", matches = ".+")
@EnabledIfEnvironmentVariable(named = "FACTORIO_SCIENCE_THROUGHPUT", matches = "true")
class ScienceThroughputTest {

    private static final List<String> PACKS = Stream.of("automation", "logistic", "military", "chemical", "production", "utility")
            .map(p -> p + "-science-pack").toList();
    private static final int GAME_MINUTES = 120;
    private static final int REQUIRED_WINDOWS = 3;

    record Scenario(int spm, FactoryStyle style, Smelting smelting, String belt, String furnace,
                    ModuleGoal modules, int tier, BusDirection direction, PackBlockStyle block) {
        @Override public String toString() {
            return spm + " SPM / " + style + " / " + smelting + " / " + belt + " / " + furnace + " / " + modules;
        }

        ProductionPlan plan() {
            Plans targets = Plans.plan(VANILLA_2)
                    .machine("crafting", spm >= 120 ? "assembling-machine-3" : "assembling-machine-2")
                    .machine("smelting", furnace)
                    .smelting(smelting)
                    .logistics(new LogisticsSettings(belt, 1, null, spm >= 120 ? 5 : 2,
                            BusSide.BOTH, Compactness.TIGHT, block, direction));
            PACKS.forEach(pack -> targets.perMinute(pack, spm));
            if (modules != null) targets.modules(modules, tier);
            return targets.build();
        }

        FactoryPart part() {
            return smelting == Smelting.SEPARATE ? FactoryPart.WITHOUT_SMELTING : FactoryPart.ALL;
        }
    }

    static Stream<Scenario> scenarios() {
        String selected = System.getenv("FACTORIO_SCIENCE_SPM");
        return Stream.of(
                new Scenario(30, FactoryStyle.COMPACT, Smelting.CENTRE_WEST, "transport-belt", "stone-furnace", null, 0, BusDirection.VERTICAL, PackBlockStyle.PUZZLE),
                new Scenario(60, FactoryStyle.MAIN_BUS, Smelting.CENTRE_WEST, "fast-transport-belt", "steel-furnace", null, 0, BusDirection.HORIZONTAL, PackBlockStyle.GRID),
                new Scenario(120, FactoryStyle.MAIN_BUS, Smelting.SEPARATE, "fast-transport-belt", "electric-furnace", null, 0, BusDirection.VERTICAL, PackBlockStyle.PUZZLE),
                new Scenario(300, FactoryStyle.MAIN_BUS, Smelting.CENTRE_WEST, "express-transport-belt", "electric-furnace", ModuleGoal.FEWER_MACHINES, 1, BusDirection.HORIZONTAL, PackBlockStyle.STACK),
                new Scenario(600, FactoryStyle.MAIN_BUS, Smelting.SEPARATE, "express-transport-belt", "electric-furnace", ModuleGoal.FEWER_RESOURCES, 2, BusDirection.VERTICAL, PackBlockStyle.GRID),
                new Scenario(1000, FactoryStyle.MAIN_BUS, Smelting.SEPARATE, "express-transport-belt", "electric-furnace", ModuleGoal.AUTO, 3, BusDirection.HORIZONTAL, PackBlockStyle.PUZZLE)
        ).filter(s -> selected == null || selected.isBlank() || selected.equals(Integer.toString(s.spm())));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("scenarios")
    void sixSciencePacksSustainTheirPlan(Scenario scenario) throws Exception {
        System.out.println("Exporting " + scenario);
        ProductionPlan plan = scenario.plan();
        ExportedBlueprint exported = ExportedGames.export(VANILLA_2, plan, scenario.part(), scenario.style());
        System.out.printf(Locale.ROOT, "%s: exported %d entities, %d copies, %d ports%n",
                scenario, exported.content().drawing().size(), exported.copies(), exported.ports().size());
        // Miners and offshore pumps depend on the player's terrain; the trial supplies
        // their products at declared ports. No production machine may be omitted.
        assertThat(exported.omissions()).as("omissions other than terrain-dependent extraction")
                .allSatisfy(o -> assertThat(o.reason()).isEqualTo(Reason.NEEDS_PLACE));
        assertThat(exported.copies()).isPositive();
        Set<String> allowedInputs = scenario.smelting() == Smelting.SEPARATE
                ? Set.of("iron-plate", "copper-plate", "steel-plate", "stone-brick", "stone", "coal", "crude-oil", "water")
                : Set.of("iron-ore", "copper-ore", "stone", "coal", "crude-oil", "water");
        assertThat(exported.ports()).filteredOn(p -> p.isInput()).allSatisfy(p ->
                assertThat(allowedInputs).as("external input %s", p.itemId()).contains(p.itemId()));

        TrialCase trial = new TrialCase(VANILLA_2, new TrialRequest(plan, exported.text(), exported.ports(),
                exported.stocks(), exported.copies(), false, Supply.FULL),
                new ProductionCalculator(new DesignedPace()).calculate(VANILLA_2, plan));
        assertThat(trial.goals()).extracting(Product::itemId).containsExactlyInAnyOrderElementsOf(PACKS);
        for (Product goal : trial.goals()) {
            assertThat(goal.planned() * 60 * exported.copies()).as("output allocation of %s", goal.itemId())
                    .isCloseTo(scenario.spm(), withinPercentage(0.1));
        }

        TrialStatus status = new TrialRunner(new TrialProperties(GAME_MINUTES, Duration.ofMinutes(50), 1), new WorldAssessor())
                .runCold(Path.of(System.getenv("FACTORIO_EXECUTABLE")), VANILLA_2, trial,
                        new TrialStatus(UUID.randomUUID(), Stage.WAITING, 0, GAME_MINUTES, trial.goals(), null, null),
                        REQUIRED_WINDOWS, s -> { });
        SoftAssertions softly = new SoftAssertions();
        softly.assertThat(status.report().isComplete()).as("finished native trial").isTrue();
        softly.assertThat(status.report().notBuilt()).as("not built").isEmpty();
        softly.assertThat(status.report().lostPorts()).as("lost ports").isZero();
        softly.assertThat(status.report().works()).as("sustained throughput, report: %s", status.report()).isTrue();
        for (Product product : status.products()) {
            double spm = product.measured() * exported.copies() * 60;
            System.out.printf(Locale.ROOT, "%d SPM: %s %.2f (%.1f%%), after %.0f game minutes, %d copies%n",
                    scenario.spm(), product.itemId(), spm, 100 * spm / scenario.spm(), status.minutes(), exported.copies());
            softly.assertThat(spm).as(product.itemId()).isGreaterThanOrEqualTo(scenario.spm() * 0.95);
        }
        softly.assertAll();
    }
}
