package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintContent.MachineGroup;
import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.blueprint.BlueprintPress.CheckedBlueprint;
import com.factorioplanner.blueprint.BlueprintPress.ExportRequest;
import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.factory.SmeltingPart;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.BusDirection;
import com.factorioplanner.production.Compactness;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.Smelting;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** Compare actual checked blueprints, not estimates of their reserved geometry. A bounded search uses one candidate at a time. */
public final class BlueprintOptimization {

    private static final Logger log = LoggerFactory.getLogger(BlueprintOptimization.class);

    private BlueprintOptimization() {}

    public record Search(Smelting smelting, Compactness compactness, int tried, int skipped) {}

    private static final List<Smelting> SIDES = List.of(Smelting.INCLUDED, Smelting.CENTRE_WEST,
            Smelting.CENTRE_EAST, Smelting.CENTRE_NORTH, Smelting.CENTRE_SOUTH);
    // Trying the more expensive TIGHTEST generator is useful for regular factories, but avoid
    // multiplying memory and latency for exports already split across several copies.
    private static final long SHAPE_SEARCH_LIMIT = 12_000;
    private static final Set<String> POWER_BUILDINGS = Set.of("nuclear-reactor", "heat-exchanger", "steam-turbine",
            "boiler", "steam-engine", "solar-panel", "accumulator", "heating-tower", "fusion-reactor", "fusion-generator", "lightning-collector", "lightning-rod");

    static boolean eligible(ExportRequest request) {
        return request.part() == FactoryPart.ALL && request.style() != FactoryStyle.CITY_BLOCKS
                && request.plan().smelting() != Smelting.SEPARATE;
    }

    static List<ProductionPlan> smeltingPlans(ExportRequest request) {
        if (!eligible(request)) return List.of();
        ProductionPlan plan = request.plan();
        boolean horizontal = request.style() == FactoryStyle.MAIN_BUS && plan.logistics().busDirection() == BusDirection.HORIZONTAL;
        Smelting current = switch (plan.smelting()) {
            case CENTRE_LEFT -> horizontal ? Smelting.CENTRE_SOUTH : Smelting.CENTRE_WEST;
            case CENTRE_RIGHT -> horizontal ? Smelting.CENTRE_NORTH : Smelting.CENTRE_EAST;
            default -> plan.smelting();
        };
        Smelting reversed = horizontal ? Smelting.CENTRE_EAST : Smelting.CENTRE_SOUTH;
        return SIDES.stream().filter(s -> s != current && (s == reversed) == (current == reversed))
                .map(plan::withSmelting).toList();
    }

    static CheckedBlueprint choose(GameDataset dataset, ExportRequest request, Function<ExportRequest, CheckedBlueprint> export) {
        CheckedBlueprint original = export.apply(request);
        CheckedBlueprint best = original;
        ProductionPlan chosen = request.plan();
        int tried = 1, skipped = 0;
        if (eligible(request)) {
            SmeltingPart furnaces = new SmeltingPart(dataset);
            List<ProductionPlan> plans = new ArrayList<>();
            if (request.layout().nodes().stream().anyMatch(n -> furnaces.contains(n.recipeId()))) {
                plans.addAll(smeltingPlans(request));
            }
            // Only keep the best candidate in memory. The original is the preservation reference.
            for (ProductionPlan candidate : plans) {
                tried++;
                CheckedBlueprint next = attempt(request, candidate, export);
                if (next == null || !preserves(original, next, request.includePower())) {
                    skipped++;
                } else if (better(best, next)) {
                    best = next;
                    chosen = candidate;
                }
            }
            // An explicit choice of NORMAL/LOOSE is not automatically tightened. The default TIGHT
            // can be compared once with TIGHTEST, with the selected smelting orientation held fixed.
            if (chosen.logistics().compactness() == Compactness.TIGHT && entityCount(best.blueprint()) <= SHAPE_SEARCH_LIMIT && best.blueprint().copies() == 1) {
                ProductionPlan tighter = chosen.withLogistics(chosen.logistics().withCompactness(Compactness.TIGHTEST));
                tried++;
                CheckedBlueprint next = attempt(request, tighter, export);
                if (next == null || !preserves(original, next, request.includePower())) {
                    skipped++;
                } else if (better(best, next)) {
                    best = next;
                    chosen = tighter;
                }
            }
        }
        return new CheckedBlueprint(best.blueprint(), best.check(), new Search(chosen.smelting(), chosen.logistics().compactness(), tried, skipped));
    }

    private static CheckedBlueprint attempt(ExportRequest request, ProductionPlan plan, Function<ExportRequest, CheckedBlueprint> export) {
        if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException();
        try {
            return export.apply(request.withPlan(plan));
        } catch (RuntimeException e) {
            if (Thread.currentThread().isInterrupted() || e instanceof java.util.concurrent.CancellationException) throw e;
            log.debug("Alternative layout rejected: {} / {}", plan.smelting(), plan.logistics().compactness(), e);
            return null;
        }
    }

    private static boolean better(CheckedBlueprint best, CheckedBlueprint next) {
        return best.check().state() != ConnectionCheck.State.FINE || area(next.blueprint()) < area(best.blueprint());
    }

    private static long area(ExportedBlueprint b) {
        return (long) b.content().width() * b.content().height() * b.copies();
    }

    private static long entityCount(ExportedBlueprint b) {
        return b.content().machines().stream().mapToLong(MachineGroup::count).sum()
                + b.content().others().stream().mapToLong(BlueprintContent.EntityCount::count).sum();
    }

    private record Equipment(String machine, String recipe, MachineSetup setup) {}

    private static Map<Equipment, Long> inventory(ExportedBlueprint b) {
        Map<Equipment, Long> counts = new HashMap<>();
        for (MachineGroup m : b.content().machines()) {
            counts.merge(new Equipment(m.machineId(), m.recipeId() != null ? m.recipeId() : m.suggestedRecipeId(), m.setup()),
                    (long) m.count() * b.copies(), Long::sum);
        }
        return counts;
    }

    private static Map<String, Long> power(ExportedBlueprint b) {
        Map<String, Long> counts = new HashMap<>();
        b.content().machines().forEach(m -> counts.merge(m.machineId(), (long) m.count() * b.copies(), Long::sum));
        b.content().others().forEach(e -> counts.merge(e.name(), (long) e.count() * b.copies(), Long::sum));
        counts.keySet().retainAll(POWER_BUILDINGS);
        return counts;
    }

    private static <K> boolean includes(Map<K, Long> before, Map<K, Long> after) {
        return before.entrySet().stream().allMatch(e -> after.getOrDefault(e.getKey(), 0L) >= e.getValue());
    }

    static boolean preserves(CheckedBlueprint original, CheckedBlueprint candidate, boolean withPower) {
        ExportedBlueprint before = original.blueprint(), after = candidate.blueprint();
        return candidate.check().state() == ConnectionCheck.State.FINE
                && (long) candidate.check().machines() * after.copies() >= (long) original.check().machines() * before.copies()
                && after.warnings().size() <= before.warnings().size()
                && includes(inventory(before), inventory(after))
                && (!withPower || includes(power(before), power(after)))
                && after.omissions().stream().allMatch(o -> before.omissions().stream().anyMatch(old ->
                    old.nodeId().equals(o.nodeId()) && old.reason() == o.reason() && old.count() >= o.count()));
    }
}
