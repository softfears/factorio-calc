package com.factorioplanner.trial;

import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.blueprint.BlueprintPress.CheckedBlueprint;
import com.factorioplanner.blueprint.BlueprintPress.ExportRequest;
import com.factorioplanner.blueprint.ConnectionCheck;
import com.factorioplanner.calculation.CalculationResult;
import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.Compactness;
import com.factorioplanner.production.LogisticsSettings;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.Reinforcement;
import com.factorioplanner.trial.RepairStatus.Attempt;
import com.factorioplanner.trial.RepairStatus.Changes;
import com.factorioplanner.trial.RepairStatus.Outcome;
import com.factorioplanner.trial.RepairStatus.Result;
import com.factorioplanner.trial.RepairStatus.Stage;
import com.factorioplanner.trial.TrialController.TrialRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Builds a factory again and again, each time with more of what ran short, until it keeps its plan in the game. When more
 * machines and belts do not help any more, the factory is arranged in another way. The best blueprint wins.
 */
final class Repair {

    private static final Logger log = LoggerFactory.getLogger(Repair.class);
    /** Differences below this are chance: whole items at the end of a measurement. */
    private static final double BETTER = 0.01;
    /** The same for everything that is missing together. */
    private static final double FURTHER = 0.1;
    /** Behind a shortage there may be another one, so a single change without effect does not mean that the way is wrong. */
    private static final int PATIENCE = 2;

    /** What the repair needs from the rest of the program. */
    interface Workshop {

        CheckedBlueprint export(ExportRequest request);

        /** The result of the player's own trial of this blueprint; {@code null} when there is none. */
        TrialStatus known(ExportedBlueprint blueprint);

        TrialStatus play(TrialRequest request, Consumer<TrialStatus> onChange) throws IOException, InterruptedException;
    }

    /** @param trial {@code null} when it was not played */
    record Built(Changes changes, CheckedBlueprint blueprint, TrialStatus trial, Attempt attempt) {

        double score() {
            return trial == null ? 0 : trial.score();
        }

        double missing() {
            return trial == null ? Double.MAX_VALUE : trial.missing();
        }
    }

    private final GameDataset dataset;
    private final CalculationResult calculated;
    private final ExportRequest request;
    private final Supply supply;
    private final Workshop workshop;
    private final Consumer<RepairStatus> onChange;
    private final List<Attempt> attempts = new ArrayList<>();
    /** By the text of the blueprint. */
    private final Map<String, TrialStatus> trials = new HashMap<>();
    private final Deque<Changes> arrangements = new ArrayDeque<>();
    private RepairStatus status;
    private Built first;
    private Built best;

    Repair(GameDataset dataset, CalculationResult calculated, ExportRequest request, Supply supply, RepairStatus status, Workshop workshop, Consumer<RepairStatus> onChange) {
        this.dataset = dataset;
        this.calculated = calculated;
        this.request = request;
        this.supply = supply;
        this.status = status;
        this.workshop = workshop;
        this.onChange = onChange;
    }

    /** @return the best blueprint; its status is done */
    Built run() throws IOException, InterruptedException {
        LogisticsSettings logistics = request.plan().logistics();
        Reinforcement present = request.plan().reinforcement() == null ? Reinforcement.NONE : request.plan().reinforcement();
        boolean isCity = request.style() == FactoryStyle.CITY_BLOCKS;
        Changes changes = new Changes(present, isCity ? null : logistics.compactness(), isCity ? logistics.cityBlockSize() : null);
        if (isCity) {
            Stream.of(128, 160, 96).filter(size -> !size.equals(changes.cityBlockSize())).forEach(size -> arrangements.add(new Changes(null, null, size)));
        } else {
            // The tightest one takes several times longer and leaves even less room for belts.
            Stream.of(Compactness.NORMAL, Compactness.LOOSE, Compactness.TIGHT).filter(c -> c != changes.compactness()).forEach(c -> arrangements.add(new Changes(null, c, null)));
        }
        first = build(changes);
        best = first;
        Built last = first;
        // A factory with many shortages, one behind another, comes closer to its plan long before it makes more.
        Built furthest = first;
        int withoutEffect = 0;
        while (!best.attempt().result().equals(Result.WORKS) && attempts.size() < status.mostAttempts()) {
            Reinforcement stronger = last.trial() == null ? last.changes().reinforcement()
                    : RepairAdvice.after(dataset, calculated, last.blueprint().blueprint().copies(), last.changes().reinforcement(), last.trial(), supply);
            Changes next = new Changes(stronger, last.changes().compactness(), last.changes().cityBlockSize());
            if (withoutEffect >= PATIENCE || next.equals(last.changes())) {
                if (arrangements.isEmpty()) {
                    break;
                }
                // What has not helped only takes room.
                Changes other = arrangements.removeFirst();
                next = new Changes(furthest.changes().reinforcement(), other.compactness(), other.cityBlockSize());
                withoutEffect = 0;
            }
            last = build(next);
            boolean isFurther = last.missing() < furthest.missing() - FURTHER;
            if (isFurther) {
                furthest = last;
            }
            boolean isBetter = isBetter(last, best);
            if (isBetter) {
                best = last;
            }
            withoutEffect = isFurther || isBetter ? 0 : withoutEffect + 1;
        }
        onChange.accept(status.done(attempts, new Outcome(best.changes(), best.attempt().result() == Result.WORKS, best != first, first.attempt().reached(),
                best.attempt().reached(), best.trial() == null ? null : best.trial().id())));
        return best;
    }

    private static boolean isBetter(Built one, Built other) {
        boolean works = one.attempt().result() == Result.WORKS;
        return works != (other.attempt().result() == Result.WORKS) ? works : one.score() > other.score() + BETTER;
    }

    private Built build(Changes changes) throws IOException, InterruptedException {
        show(Stage.ARRANGING, null);
        ProductionPlan plan = plan(changes);
        CheckedBlueprint blueprint;
        try {
            blueprint = workshop.export(request.withPlan(plan));
        } catch (InvalidRequestException | IllegalStateException e) {
            if (attempts.isEmpty()) {
                throw e;
            }
            // One arrangement that fails must not take the others with it.
            log.info("A repaired factory could not be laid out: {}", e.toString());
            return ended(changes, null, null, Result.IMPOSSIBLE, 0);
        }
        if (Thread.interrupted()) {
            throw new InterruptedException();
        }
        if (blueprint.check().state() == ConnectionCheck.State.FAULTY) {
            return ended(changes, blueprint, null, Result.BROKEN_CONNECTIONS, 0);
        }
        ExportedBlueprint exported = blueprint.blueprint();
        // Some changes leave the factory as it was, and the game would only say the same again.
        TrialStatus played = attempts.isEmpty() ? workshop.known(exported) : trials.get(exported.text());
        if (played == null) {
            played = workshop.play(new TrialRequest(plan, exported.text(), exported.ports(), exported.stocks(), exported.copies(), exported.laboratories() != null, supply),
                    now -> show(Stage.PLAYING, now));
        }
        trials.put(exported.text(), played);
        return ended(changes, blueprint, played, played.report().works() ? Result.WORKS : Result.BELOW_PLAN, played.report().works() ? 1 : played.reached());
    }

    private Built ended(Changes changes, CheckedBlueprint blueprint, TrialStatus played, Result result, double reached) {
        Attempt attempt = new Attempt(changes, result, reached);
        attempts.add(attempt);
        return new Built(changes, blueprint, played, attempt);
    }

    private ProductionPlan plan(Changes changes) {
        LogisticsSettings logistics = request.plan().logistics();
        logistics = changes.compactness() == null ? logistics.withCityBlockSize(changes.cityBlockSize()) : logistics.withCompactness(changes.compactness());
        return request.plan().withLogistics(logistics).withReinforcement(changes.reinforcement());
    }

    private void show(Stage stage, TrialStatus played) {
        status = status.at(stage, played, attempts);
        onChange.accept(status);
    }
}
