package com.factorioplanner.blueprint;

import com.factorioplanner.construction.ConstructedFactory.Reason;
import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.production.Smelting;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Locale;
import java.util.stream.Stream;

import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;

/** Repeatable layout and throughput measurements without a Factorio installation. */
@EnabledIfEnvironmentVariable(named = "FACTORIO_LAYOUT_AUDIT", matches = "true")
class ScienceLayoutAuditTest {
    private static final String RED = "automation-science-pack";
    private static final String GREEN = "logistic-science-pack";

    record Scenario(int spm, FactoryStyle style, Smelting smelting) {}

    static Stream<Scenario> layouts() {
        return Stream.of(30, 60, 120, 240, 500).flatMap(spm ->
                Stream.of(FactoryStyle.COMPACT, FactoryStyle.MAIN_BUS).flatMap(style ->
                        Stream.of(Smelting.CENTRE_NORTH, Smelting.SEPARATE).map(s -> new Scenario(spm, style, s))));
    }

    @ParameterizedTest
    @MethodSource("layouts")
    void bothPacksReachThePlan(Scenario test) {
        var plan = plan(VANILLA_2).perMinute(RED, test.spm()).perMinute(GREEN, test.spm()).smelting(test.smelting()).build();
        var part = test.smelting() == Smelting.SEPARATE ? FactoryPart.WITHOUT_SMELTING : FactoryPart.ALL;
        var export = ExportedGames.export(VANILLA_2, plan, part, test.style());
        assertThat(export.omissions()).allMatch(o -> o.reason() == Reason.NEEDS_PLACE);
        var size = ExportedGames.size(export);
        var drawing = export.content().drawing();
        if (test.style() == FactoryStyle.MAIN_BUS && test.spm() == 500) {
            // The old layout used 249 splitters and 506 rows with furnaces, 239 and 296 without.
            assertThat(export.copies()).isOne();
            assertThat(drawing.stream().filter(e -> e.name().contains("splitter")).count()).isLessThan(200);
            assertThat(size.getLast()).isLessThan(test.smelting() == Smelting.SEPARATE ? 280 : 490);
        }
        var game = ExportedGames.game(VANILLA_2, plan, export);
        // As in the in-game trial, prevent one product from consuming the other's inputs.
        double demand = 1.02 * test.spm() / 60 / export.copies();
        game.limitUse(RED, demand);
        game.limitUse(GREEN, demand);
        var delivered = game.run(600, 120);
        double red = delivered.getOrDefault(RED, 0.0) * 60 * export.copies();
        double green = delivered.getOrDefault(GREEN, 0.0) * 60 * export.copies();
        System.out.printf(Locale.ROOT, "AUDIT %s copies=%d size=%dx%d belts=%d splitters=%d red=%.1f green=%.1f%n",
                test, export.copies(), size.getFirst(), size.getLast(),
                drawing.stream().filter(e -> e.name().contains("belt")).count(),
                drawing.stream().filter(e -> e.name().contains("splitter")).count(), red, green);
        assertThat(Math.min(red, green)).as("slower pack in %s", test).isGreaterThanOrEqualTo(0.95 * test.spm());
    }
}
