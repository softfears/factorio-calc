package com.factorioplanner.trial;

import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.blueprint.BlueprintPress.CheckedBlueprint;
import com.factorioplanner.blueprint.BlueprintPress.ExportRequest;
import com.factorioplanner.blueprint.ConnectionCheck;
import com.factorioplanner.blueprint.ConnectionCheck.State;
import com.factorioplanner.calculation.CalculationResult;
import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.production.Compactness;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.Reinforcement;
import com.factorioplanner.trial.RepairStatus.Attempt;
import com.factorioplanner.trial.RepairStatus.Result;
import com.factorioplanner.trial.RepairStatus.Stage;
import com.factorioplanner.trial.TrialController.TrialRequest;
import com.factorioplanner.trial.TrialStatus.Product;
import com.factorioplanner.trial.TrialStatus.ProductKind;
import com.factorioplanner.trial.TrialStatus.Report;
import com.factorioplanner.world.WorldReview;
import com.factorioplanner.world.WorldReview.Finding;
import com.factorioplanner.world.WorldReview.FindingKind;
import com.factorioplanner.world.WorldReview.Severity;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RepairTest {

    private static final String RED = "automation-science-pack";
    private static final String GEARS = "iron-gear-wheel";
    private static final ProductionPlan PLAN = plan(VANILLA_2).perMinute(RED, 60).build();
    private static final CalculationResult CALCULATED = new ProductionCalculator().calculate(VANILLA_2, PLAN);
    private static final Finding FEW_GEARS = finding(FindingKind.TOO_FEW_MACHINES, GEARS, List.of(new WorldReview.Step(GEARS, "assembling-machine-1", 1, 15)));

    private static Finding finding(FindingKind kind, String item, List<WorldReview.Step> steps) {
        return new Finding(kind, Severity.WARNING, List.of(item), null, null, null, 1, 1.0, null, false, List.of(), steps, List.of(), null, null, null, null, List.of());
    }

    private static TrialStatus result(double share, List<String> shortInputs, Finding... findings) {
        return result(share, shortInputs, Map.of(), findings);
    }

    private static TrialStatus result(double share, List<String> shortInputs, Map<String, Double> shortItems, Finding... findings) {
        Report report = new Report(share >= 1, null, null, true, "2.1.28", Map.of(), 0, shortInputs, shortItems, List.of(findings));
        return new TrialStatus(UUID.randomUUID(), TrialStatus.Stage.DONE, 10, 150, List.of(new Product(RED, ProductKind.MADE, 1, share)), null, report);
    }

    private static Reinforcement advice(Reinforcement present, Supply supply, TrialStatus trial) {
        return RepairAdvice.after(VANILLA_2, CALCULATED, 1, present, trial, supply);
    }

    @Test
    void whatRunsShortGetsMoreMachinesAndSoDoesWhatTheyNeed() {
        Reinforcement advice = advice(Reinforcement.NONE, Supply.FULL, result(0.7, List.of(), FEW_GEARS));

        // 15 of 60 gears a minute were missing, and all plates of gears are most of the iron.
        assertThat(advice.machines()).containsEntry(GEARS, 0.25).containsEntry("iron-plate", 0.25).doesNotContainKeys(RED, "copper-plate");
        assertThat(advice.belts()).containsEntry(GEARS, 0.25).containsEntry("iron-plate", 0.25);
    }

    @Test
    void sharesAddUpFromBlueprintToBlueprint() {
        Reinforcement present = new Reinforcement(Map.of(GEARS, 0.2), Map.of());

        assertThat(advice(present, Supply.FULL, result(0.7, List.of(), FEW_GEARS)).machines()).containsEntry(GEARS, 0.5);
    }

    /** After ten minutes, machines still live on what lay on the belts, so nothing waits long enough for a finding. */
    @Test
    void aShortageIsFollowedToItsBeginning() {
        TrialStatus trial = result(1, List.of(), Map.of(RED, 0.8, GEARS, 0.8));

        assertThat(advice(Reinforcement.NONE, Supply.FULL, trial).machines()).containsEntry(GEARS, 0.25).doesNotContainKey(RED);
    }

    @Test
    void withoutACauseEverythingOnTheWayToTheProductGetsMore() {
        assertThat(advice(Reinforcement.NONE, Supply.FULL, result(0.8, List.of())).machines()).containsKeys(RED, GEARS, "iron-plate", "copper-plate").containsEntry(RED, 0.25);
    }

    @Test
    void whatDoesNotArriveGetsMoreBelts() {
        TrialStatus trial = result(0.7, List.of("iron-ore"), finding(FindingKind.NOT_DELIVERED, "copper-plate", List.of()));

        assertThat(advice(Reinforcement.NONE, Supply.FULL, trial)).isEqualTo(new Reinforcement(Map.of(), Map.of("iron-ore", 0.25, "copper-plate", 0.25)));
        assertThat(advice(Reinforcement.NONE, Supply.ONE_LANE, trial).belts()).containsEntry("iron-ore", 1.0);
    }

    /** A game that only this test plays. */
    private static class Game implements Repair.Workshop {
        private final Function<ProductionPlan, TrialStatus> outcome;
        private final List<ProductionPlan> exported = new ArrayList<>();
        private final List<RepairStatus> shown = new ArrayList<>();
        private State state = State.FINE;
        private TrialStatus known;
        private boolean isAlwaysTheSame;
        private int played;

        Game(Function<ProductionPlan, TrialStatus> outcome) {
            this.outcome = outcome;
        }

        @Override
        public CheckedBlueprint export(ExportRequest request) {
            exported.add(request.plan());
            return new CheckedBlueprint(new ExportedBlueprint(isAlwaysTheSame ? "0abc" : "0abc" + exported.size(), null, null, List.of(), List.of(), List.of(), 1, null, null, null, null, List.of()),
                    new ConnectionCheck(state, 1, List.of(), 0, 0));
        }

        @Override
        public TrialStatus known(ExportedBlueprint blueprint) {
            return known;
        }

        @Override
        public TrialStatus play(TrialRequest request, Consumer<TrialStatus> onChange) {
            played++;
            return outcome.apply(request.plan());
        }

        RepairStatus repair() throws Exception {
            ExportRequest request = new ExportRequest(PLAN, new FactoryLayout(List.of(), List.of()), "Test", null, null, FactoryStyle.COMPACT);
            new Repair(VANILLA_2, CALCULATED, request, Supply.FULL, new RepairStatus(UUID.randomUUID(), Stage.WAITING, 9, null, List.of(), null, null), this, shown::add).run();
            return shown.getLast();
        }
    }

    private static double gears(ProductionPlan plan) {
        return plan.reinforcement().machines().getOrDefault(GEARS, 0.0);
    }

    @Test
    void theFactoryIsBuiltAgainUntilItWorks() throws Exception {
        Game game = new Game(p -> gears(p) >= 0.5 ? result(1, List.of()) : result(0.6 + gears(p), List.of(), FEW_GEARS));

        RepairStatus status = game.repair();

        assertThat(status.stage()).isEqualTo(Stage.DONE);
        assertThat(status.attempts()).extracting(Attempt::result).containsExactly(Result.BELOW_PLAN, Result.BELOW_PLAN, Result.WORKS);
        assertThat(status.outcome().works()).isTrue();
        assertThat(status.outcome().isBetter()).isTrue();
        assertThat(status.outcome().before()).isEqualTo(0.6);
        assertThat(status.outcome().changes().reinforcement().machines().get(GEARS)).isGreaterThan(0.5);
    }

    @Test
    void theTrialOfThePlayerIsNotPlayedAgain() throws Exception {
        Game game = new Game(p -> result(1, List.of()));
        game.known = result(0.6, List.of(), FEW_GEARS);

        assertThat(game.repair().outcome().works()).isTrue();
        assertThat(game.played).isEqualTo(1);
    }

    @Test
    void aFactoryThatWorksStaysAsItIs() throws Exception {
        RepairStatus status = new Game(p -> result(1, List.of())).repair();

        assertThat(status.attempts()).hasSize(1);
        assertThat(status.outcome().isBetter()).isFalse();
        assertThat(status.outcome().works()).isTrue();
    }

    @Test
    void anotherArrangementIsTriedWhenMoreMachinesDoNotHelp() throws Exception {
        RepairStatus status = new Game(p -> p.logistics().compactness() == Compactness.LOOSE ? result(1, List.of()) : result(0.6, List.of(), FEW_GEARS)).repair();

        assertThat(status.outcome().works()).isTrue();
        assertThat(status.outcome().changes().compactness()).isEqualTo(Compactness.LOOSE);
        // Those machines were of no use.
        assertThat(status.outcome().changes().reinforcement()).isEqualTo(Reinforcement.NONE);
    }

    @Test
    void brokenConnectionsAreNotPlayed() throws Exception {
        Game game = new Game(p -> result(1, List.of()));
        game.state = State.FAULTY;

        RepairStatus status = game.repair();

        assertThat(game.played).isZero();
        assertThat(status.attempts()).extracting(a -> a.changes().compactness()).containsExactly(Compactness.TIGHT, Compactness.NORMAL, Compactness.LOOSE);
        assertThat(status.outcome().isBetter()).isFalse();
        assertThat(status.outcome().trialId()).isNull();
    }

    /** Every blueprint only shows the next shortage, and the product comes last. */
    @Test
    void shortagesOneBehindAnotherAreNotGivenUp() throws Exception {
        List<String> chain = List.of("a", "b", "c", "d");
        List<Integer> played = new ArrayList<>();
        RepairStatus status = new Game(p -> {
            played.add(1);
            int solved = played.size() - 1;
            Map<String, Double> left = chain.stream().skip(solved).collect(Collectors.toMap(i -> i, i -> 0.6));
            return left.isEmpty() ? result(1, List.of()) : result(0.6, List.of(), left, FEW_GEARS);
        }).repair();

        assertThat(status.outcome().works()).isTrue();
        assertThat(status.outcome().changes().compactness()).isEqualTo(Compactness.TIGHT);
    }

    @Test
    void theSameBlueprintIsPlayedOnce() throws Exception {
        Game game = new Game(p -> result(0.6, List.of(), FEW_GEARS));
        game.isAlwaysTheSame = true;

        assertThat(game.repair().outcome().isBetter()).isFalse();
        assertThat(game.played).isEqualTo(1);
    }

    @Test
    void theBestOfSeveralFaultyFactoriesWins() throws Exception {
        RepairStatus status = new Game(p -> result(gears(p) == 0 ? 0.6 : gears(p) < 0.5 ? 0.9 : 0.7, List.of(), FEW_GEARS)).repair();

        assertThat(status.outcome().works()).isFalse();
        assertThat(status.outcome().isBetter()).isTrue();
        assertThat(status.outcome().after()).isEqualTo(0.9);
        assertThat(gears(PLAN.withReinforcement(status.outcome().changes().reinforcement()))).isEqualTo(0.25);
        assertThat(status.attempts()).hasSizeLessThanOrEqualTo(9);
    }

    @Test
    void anArrangementThatFailsDoesNotEndTheRepair() throws Exception {
        Game game = new Game(p -> p.logistics().compactness() == Compactness.NORMAL ? result(1, List.of()) : result(0.6, List.of(), FEW_GEARS)) {
            @Override
            public CheckedBlueprint export(ExportRequest request) {
                if (gears(request.plan()) > 0 && request.plan().logistics().compactness() != Compactness.NORMAL) {
                    throw new IllegalStateException("overlap");
                }
                return super.export(request);
            }
        };

        RepairStatus status = game.repair();

        assertThat(status.attempts()).extracting(Attempt::result).contains(Result.IMPOSSIBLE);
        assertThat(status.outcome().works()).isTrue();
    }

    @Test
    void aFactoryThatCannotBeLaidOutIsNotRepaired() {
        Game game = new Game(p -> result(1, List.of())) {
            @Override
            public CheckedBlueprint export(ExportRequest request) {
                throw new InvalidRequestException("Za duża", List.of());
            }
        };

        assertThatThrownBy(game::repair).isInstanceOf(InvalidRequestException.class);
    }
}
