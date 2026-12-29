package com.factorioplanner.world;

import com.factorioplanner.world.WorldReview.Finding;
import com.factorioplanner.world.WorldReview.FindingKind;
import com.factorioplanner.world.WorldReview.Severity;
import com.factorioplanner.world.WorldReview.Step;
import com.factorioplanner.world.WorldReview.Subject;
import com.factorioplanner.world.WorldReview.SurfaceReview;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.factorioplanner.support.Datasets.VANILLA_2;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.within;

class WorldAssessorTest {

    private static final Map<String, Integer> WORKS = Map.of("working", 100);
    private static final Map<String, Integer> FULL = Map.of("full_output", 100);
    private static final Map<String, Integer> WAITS = Map.of("working", 20, "item_ingredient_shortage", 80);

    private static SurfaceReview review(Worlds world) {
        return new WorldAssessor().assess(VANILLA_2, world.build(), List.of()).surfaces().getFirst();
    }

    private static Finding only(SurfaceReview review, FindingKind kind) {
        List<Finding> found = review.findings().stream().filter(f -> f.kind() == kind).toList();
        assertThat(found).hasSize(1);
        return found.getFirst();
    }

    /** Gears from plates; plates from ore. One second and one unit everywhere. */
    private static Worlds chain() {
        return new Worlds().recipe("iron-plate", 1, List.of("iron-ore"), List.of("iron-plate"))
                .recipe("iron-gear-wheel", 1, List.of("iron-plate"), List.of("iron-gear-wheel"))
                .recipe("mine:iron-ore", 1, List.of(), List.of("iron-ore"));
    }

    @Test
    void aFactoryThatWorksHasNothingToFix() {
        SurfaceReview review = review(chain().machines(2, "stone-furnace", "iron-plate", WORKS, Map.of()).machines(2, "assembling-machine-1", "iron-gear-wheel", WORKS, Map.of()));
        assertThat(review.score()).isEqualTo(100);
        assertThat(review.findings()).isEmpty();
    }

    @Test
    void waitingMachinesPointToTheOnesThatCannotKeepUp() {
        SurfaceReview review = review(chain().drills(10, "iron-ore", 1e6, 100).machines(1, "stone-furnace", "iron-plate", WORKS, Map.of())
                .machines(5, "assembling-machine-1", "iron-gear-wheel", WAITS, Map.of("iron-plate", 80)));
        Finding finding = only(review, FindingKind.TOO_FEW_MACHINES);
        assertThat(finding.items()).containsExactly("iron-plate");
        assertThat(finding.affected()).contains("iron-gear-wheel");
        assertThat(finding.severity()).isEqualTo(Severity.CRITICAL);
        // Five machines take 300 a minute and one furnace gives 60.
        assertThat(finding.perMinute()).isCloseTo(240, within(1.0));
        assertThat(finding.steps()).extracting(Step::recipeId, Step::machineId, Step::count).contains(tuple("iron-plate", "stone-furnace", 4));
    }

    @Test
    void theCauseIsFoundBehindAMachineThatWaitsToo() {
        SurfaceReview review = review(chain().drills(1, "iron-ore", 1e6, 100).machines(4, "stone-furnace", "iron-plate", WAITS, Map.of("iron-ore", 80))
                .labs(3, "research:automation", Map.of("missing_science_packs", 100), Map.of("iron-gear-wheel", 100))
                .recipe("research:automation", 10, List.of("iron-gear-wheel"), List.of())
                .machines(4, "assembling-machine-1", "iron-gear-wheel", WAITS, Map.of("iron-plate", 80)));
        Finding finding = only(review, FindingKind.TOO_FEW_MACHINES);
        assertThat(finding.items()).containsExactly("iron-ore");
        assertThat(finding.stopsScience()).isTrue();
        assertThat(finding.affected()).contains("iron-plate", "iron-gear-wheel", "research:automation");
        assertThat(review.findings().getFirst()).isEqualTo(finding);
    }

    @Test
    void fullMachinesBesideWaitingOnesMeanABrokenConnection() {
        SurfaceReview review = review(chain().machines(5, "stone-furnace", "iron-plate", FULL, Map.of())
                .machines(5, "assembling-machine-1", "iron-gear-wheel", WAITS, Map.of("iron-plate", 80)));
        Finding finding = only(review, FindingKind.NOT_DELIVERED);
        assertThat(finding.items()).containsExactly("iron-plate");
        assertThat(finding.steps()).isEmpty();
        // The places are where the plates do not arrive.
        assertThat(finding.places()).hasSize(5).allMatch(p -> p.x() > 15);
    }

    @Test
    void anItemThatNobodyMakesIsNotABrokenConnection() {
        SurfaceReview review = review(chain().machines(5, "assembling-machine-1", "iron-gear-wheel", WAITS, Map.of("iron-plate", 80)));
        assertThat(only(review, FindingKind.NOT_PRODUCED).items()).containsExactly("iron-plate");
    }

    @Test
    void aProductWithoutAnOutletStopsTheOther() {
        SurfaceReview review = review(new Worlds().recipe("split", 1, List.of("ore"), List.of("wanted", "waste"))
                .recipe("use", 1, List.of("wanted"), List.of("thing"))
                .machines(5, "assembling-machine-1", "split", FULL, Map.of()).machines(5, "assembling-machine-1", "use", WAITS, Map.of("wanted", 80)));
        assertThat(only(review, FindingKind.BY_PRODUCT_BLOCKED).items()).containsExactly("wanted");
    }

    /** Red and green packs, one second each, and laboratories that take one of both every second. */
    private static Worlds packs(int red, int green, int labs) {
        return new Worlds().recipe("red", 1, List.of(), List.of("red")).recipe("green", 1, List.of(), List.of("green"))
                .recipe("research:any", 1, List.of("red", "green"), List.of())
                .machines(red, "assembling-machine-1", "red", WORKS, Map.of()).machines(green, "assembling-machine-1", "green", WORKS, Map.of())
                .labs(labs, "research:any", Map.of("working", 50, "missing_science_packs", 50), Map.of("red", 50));
    }

    @Test
    void laboratoriesFasterThanTheWholeFactoryAreNoShortage() {
        SurfaceReview review = review(packs(5, 6, 10));
        Finding finding = only(review, FindingKind.LABS_TOO_FAST);
        assertThat(finding.items()).containsExactly("red", "green");
        assertThat(finding.count()).isEqualTo(10);
        assertThat(finding.lost()).isEqualTo(5);
        assertThat(finding.perMinute()).isCloseTo(300, within(0.1));
        assertThat(review.findings()).noneMatch(f -> f.kind() == FindingKind.TOO_FEW_MACHINES);
        assertThat(review.score()).isEqualTo(100);
    }

    @Test
    void aPackFarBehindTheOthersIsAShortageUpToTheirLevel() {
        SurfaceReview review = review(packs(5, 8, 10));
        // Laboratories could take 600 a minute, but there are only 480 green packs.
        assertThat(only(review, FindingKind.TOO_FEW_MACHINES).perMinute()).isCloseTo(180, within(0.1));
        assertThat(review.findings()).noneMatch(f -> f.kind() == FindingKind.LABS_TOO_FAST);
    }

    private static Worlds oil(Map<String, Integer> plastic) {
        return new Worlds().recipe("refining", 1, List.of("crude-oil"), List.of("heavy-oil", "light-oil", "petroleum-gas"))
                .recipe("heavy-cracking", 1, List.of("heavy-oil"), List.of("light-oil")).recipe("light-cracking", 1, List.of("light-oil"), List.of("petroleum-gas"))
                .recipe("plastic", 1, List.of("petroleum-gas"), List.of("plastic-bar"))
                .machines(5, "oil-refinery", "refining", FULL, Map.of())
                .machines(5, "chemical-plant", "heavy-cracking", WAITS, Map.of("heavy-oil", 80))
                .machines(5, "chemical-plant", "light-cracking", WAITS, Map.of("light-oil", 80))
                .machines(5, "chemical-plant", "plastic", plastic, Map.of("petroleum-gas", 80));
    }

    @Test
    void crackingThatWaitsForCrackingIsNoLossWhenNobodyNeedsItsProduct() {
        assertThat(review(oil(FULL)).findings()).isEmpty();
        assertThat(review(oil(WAITS)).findings()).anyMatch(f -> f.kind() == FindingKind.BY_PRODUCT_BLOCKED);
    }

    @Test
    void beaconsWithoutModulesAreReportedOnce() {
        SurfaceReview review = review(chain().machines(2, "assembling-machine-1", "iron-gear-wheel", WORKS, Map.of()).fault("beacon", "beacon", "no_modules"));
        assertThat(only(review, FindingKind.EMPTY_BEACONS).buildingId()).isEqualTo("beacon");
        assertThat(review.findings()).noneMatch(f -> f.kind() == FindingKind.BUILDING_FAULT);
    }

    @Test
    void modulesAreAdvisedOnlyWhereTheWholeStageIsBusy() {
        Worlds busy = chain().unlocked("speed-module").machines(5, "assembling-machine-1", "iron-gear-wheel", WORKS, Map.of());
        assertThat(only(review(busy), FindingKind.EMPTY_MODULE_SLOTS).count()).isEqualTo(10);
        assertThat(review(busy.machines(5, "assembling-machine-1", "iron-gear-wheel", FULL, Map.of())).findings()).isEmpty();
    }

    @Test
    void lowPowerComesFirstAndLimitsTheScore() {
        SurfaceReview review = review(chain().slowed(10, "assembling-machine-1", "iron-gear-wheel", 0.2).power(100_000, "steam-engine", 100_000, 1)
                .fault("inserter", "inserter", "low_power"));
        Finding finding = review.findings().getFirst();
        assertThat(finding.kind()).isEqualTo(FindingKind.LOW_POWER);
        assertThat(finding.watts()).isCloseTo(500_000, within(1.0));
        // 500 kW with a reserve of 15% needs 588 kW, and there is 100 kW.
        assertThat(finding.steps()).extracting(Step::machineId, Step::count).containsExactly(tuple("steam-engine", 5));
        assertThat(review.marks()).anySatisfy(m -> {
            assertThat(m.subject()).isEqualTo(Subject.POWER);
            assertThat(m.value()).isEqualTo(20);
        });
        assertThat(review.score()).isEqualTo(40);
        assertThat(review.findings()).noneMatch(f -> f.kind() == FindingKind.BUILDING_FAULT);
    }

    @Test
    void aBigPlantThatGivesTooLittleNeedsFuelNotGenerators() {
        SurfaceReview review = review(chain().slowed(10, "assembling-machine-1", "iron-gear-wheel", 0.2).power(100_000, "steam-engine", 900_000, 10));
        assertThat(only(review, FindingKind.GENERATORS_STARVED).steps()).isEmpty();
    }

    @Test
    void oreThatEndsSoonIsReported() {
        // Ten drills with 1000 ore each, 1000 mined in ten minutes: 1 h 40 min left.
        SurfaceReview review = review(chain().drills(10, "iron-ore", 1000, 100).machines(1, "stone-furnace", "iron-plate", FULL, Map.of()));
        Finding finding = only(review, FindingKind.ORE_RUNNING_OUT);
        assertThat(finding.hoursLeft()).isCloseTo(10 / 6.0, within(0.01));
        assertThat(finding.severity()).isEqualTo(Severity.CRITICAL);
        assertThat(finding.items()).containsExactly("iron-ore");
    }

    @Test
    void anEmptyWorldHasNoScore() {
        WorldReview review = new WorldAssessor().assess(VANILLA_2, new Worlds().build(), List.of("strange"));
        assertThat(review.score()).isNull();
        assertThat(review.missingMods()).containsExactly("strange");
    }
}
