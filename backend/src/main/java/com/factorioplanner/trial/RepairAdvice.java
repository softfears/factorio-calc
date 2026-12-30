package com.factorioplanner.trial;

import com.factorioplanner.calculation.CalculationResult;
import com.factorioplanner.calculation.CalculationResult.Amount;
import com.factorioplanner.calculation.CalculationResult.Step;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.Reinforcement;
import com.factorioplanner.recipe.RecipeKind;
import com.factorioplanner.trial.TrialStatus.Product;
import com.factorioplanner.trial.TrialStatus.Report;
import com.factorioplanner.world.WorldReview;
import com.factorioplanner.world.WorldReview.Finding;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Turns what a trial has shown into more machines and belts for the next blueprint of the same factory. */
final class RepairAdvice {

    /** Fewer would hardly change anything, and the next trial costs a minute. */
    private static final double LEAST_MACHINES = 0.08;
    /** What stands behind a large shortage shows better when the rest of the factory runs again. */
    private static final double MOST_MACHINES = 0.4;
    private static final double MORE_BELTS = 0.25;
    /** A belt with one full lane carries half, so twice as many are needed. */
    private static final double BELTS_FOR_ONE_LANE = 1;
    /** For parts of the factory that are not short themselves, but have something to do with what is. */
    private static final double SOME_MACHINES = 0.12;
    private static final double UNEXPLAINED = 0.05;
    /** Like in a trial. */
    private static final double WORKS = 0.95;
    /** Below that, the spare machines that every factory has are enough. */
    private static final double NOTICEABLE = 0.02;
    /** From a product to the ore. */
    private static final int STEPS_BACK = 10;
    /** More would no longer be the factory that the player planned. */
    private static final double MOST = 1.5;

    private final GameDataset dataset;
    private final CalculationResult calculated;
    private final Map<String, Double> machines = new HashMap<>();
    private final Map<String, Double> belts = new HashMap<>();

    private RepairAdvice(GameDataset dataset, CalculationResult calculated) {
        this.dataset = dataset;
        this.calculated = calculated;
    }

    /** @return the same reinforcement when nothing in the result says what more could help */
    static Reinforcement after(GameDataset dataset, CalculationResult calculated, int copies, Reinforcement present, TrialStatus trial, Supply supply) {
        RepairAdvice advice = new RepairAdvice(dataset, calculated);
        advice.read(trial.report(), supply, copies);
        if (advice.machines.isEmpty() && advice.belts.isEmpty()) {
            // Trains hide where a shortage begins, because everything comes in full loads. Then the whole way to the product gets more.
            for (Product product : trial.products()) {
                double share = product.measured() / product.planned();
                if (share < WORKS) {
                    advice.makers(product.itemId()).forEach(maker -> advice.reinforce(maker, missing(share)));
                }
            }
        }
        if (advice.machines.isEmpty() && advice.belts.isEmpty()) {
            return present;
        }
        Map<String, Double> machines = added(present.machines(), advice.machines);
        Map<String, Double> belts = added(present.belts(), advice.belts);
        advice.supply(machines, belts);
        return new Reinforcement(rounded(machines), rounded(belts));
    }

    /** Every share is one of what the last blueprint had. */
    private static Map<String, Double> added(Map<String, Double> present, Map<String, Double> more) {
        Map<String, Double> result = new HashMap<>(present);
        more.forEach((id, share) -> result.merge(id, share, (old, s) -> Math.min(MOST, (1 + old) * (1 + s) - 1)));
        return result;
    }

    /** Whole percents are easier to tell, and the text of the blueprint does not depend on how they were added up. */
    private static Map<String, Double> rounded(Map<String, Double> shares) {
        Map<String, Double> result = new TreeMap<>(shares);
        result.replaceAll((id, share) -> Math.min(MOST, Math.round(share * 100) / 100.0));
        return result;
    }

    /** Stronger machines take more and give more. What stands before them grows with them, unless it is already large enough. */
    private void supply(Map<String, Double> machines, Map<String, Double> belts) {
        for (int step = 0; step < STEPS_BACK; step++) {
            for (Step user : calculated.steps()) {
                for (Amount input : user.inputs()) {
                    double use = 0;
                    double more = 0;
                    for (Step other : users(input.itemId())) {
                        double taken = other.inputs().stream().filter(a -> a.itemId().equals(input.itemId())).mapToDouble(Amount::perSecond).sum();
                        use += taken;
                        more += taken * machines.getOrDefault(other.recipeId(), 0.0);
                    }
                    double share = use > 0 ? more / use : 0;
                    if (share < NOTICEABLE) {
                        continue;
                    }
                    makers(input.itemId()).forEach(maker -> machines.merge(maker.recipeId(), share, Math::max));
                    if (dataset.item(input.itemId()).isSolid()) {
                        belts.merge(input.itemId(), share, Math::max);
                    }
                }
            }
        }
    }

    private void read(Report report, Supply supply, int copies) {
        for (String item : report.shortInputs()) {
            addBelts(item, supply.hasOneLane() ? BELTS_FOR_ONE_LANE : MORE_BELTS);
        }
        for (Finding finding : report.findings()) {
            switch (finding.kind()) {
                case TOO_FEW_MACHINES -> addMachines(finding, report, copies);
                case NOT_DELIVERED -> finding.items().forEach(this::deliverMore);
                case BY_PRODUCT_BLOCKED -> finding.items().forEach(item -> users(item).forEach(user -> reinforce(user, SOME_MACHINES)));
                default -> {
                    // Only another arrangement can help.
                }
            }
        }
        report.shortItems().forEach((item, share) -> addForShortItem(item, share, report.shortItems()));
    }

    /**
     * An item can be short because its machines are too few or because something they take is. Only in the first case, more of
     * them help by as much as is missing. Where much less is made than the shortage before it explains, both are true.
     */
    private void addForShortItem(String item, double share, Map<String, Double> shortItems) {
        for (Step maker : makers(item)) {
            double before = maker.inputs().stream().mapToDouble(i -> shortItems.getOrDefault(i.itemId(), 1.0)).min().orElse(1);
            if (before == 1) {
                reinforce(maker, missing(share));
            } else if (share < before - UNEXPLAINED) {
                reinforce(maker, missing(share / before));
            }
        }
    }

    private static double missing(double share) {
        return Math.clamp(1 / Math.max(share, 0.01) - 1, LEAST_MACHINES, MOST_MACHINES);
    }

    private void addMachines(Finding finding, Report report, int copies) {
        Set<String> recipes = new LinkedHashSet<>();
        for (WorldReview.Step step : finding.steps()) {
            Step planned = calculated.steps().stream().filter(s -> s.recipeId().equals(step.recipeId())).findFirst().orElse(null);
            if (planned != null && recipes.add(step.recipeId())) {
                double made = planned.outputs().stream().mapToDouble(Amount::perSecond).max().orElse(0) * 60 / copies;
                reinforce(planned, Math.clamp(made > 0 ? step.perMinute() / made : 0, LEAST_MACHINES, MOST_MACHINES));
            }
        }
        for (String item : finding.items()) {
            Double share = report.shortItems().get(item);
            if (recipes.isEmpty() || share != null) {
                makers(item).forEach(maker -> reinforce(maker, missing(share == null ? 1 : share)));
            }
        }
    }

    private void deliverMore(String item) {
        if (dataset.item(item).isSolid()) {
            addBelts(item, MORE_BELTS);
        } else {
            makers(item).forEach(maker -> reinforce(maker, SOME_MACHINES));
        }
    }

    /** More machines, and belts for what they make. */
    private void reinforce(Step step, double share) {
        if (share >= NOTICEABLE) {
            machines.merge(step.recipeId(), share, Math::max);
            step.outputs().forEach(output -> addBelts(output.itemId(), share));
        }
    }

    private void addBelts(String item, double share) {
        if (dataset.item(item).isSolid()) {
            belts.merge(item, share, Math::max);
        }
    }

    /** Mines and pumps stand outside the blueprint. */
    private List<Step> makers(String item) {
        return calculated.steps().stream().filter(s -> s.kind() == RecipeKind.CRAFTING && s.outputs().stream().anyMatch(a -> a.itemId().equals(item))).toList();
    }

    private List<Step> users(String item) {
        return calculated.steps().stream().filter(s -> s.inputs().stream().anyMatch(a -> a.itemId().equals(item))).toList();
    }
}
