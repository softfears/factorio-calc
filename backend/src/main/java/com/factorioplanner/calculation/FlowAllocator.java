package com.factorioplanner.calculation;

import com.factorioplanner.calculation.CalculationResult.Flow;
import com.factorioplanner.calculation.CalculationResult.FlowRole;
import com.factorioplanner.power.NuclearRecycling;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Connects producers with consumers of the same item. Producers share the demand in proportion to their
 * output. A process first uses its own product, as an inserter loop does in Kovarex enrichment.
 */
final class FlowAllocator {

    private static final double NEGLIGIBLE = 1e-9;

    private record Source(String recipeId, double perSecond) {
    }

    private record Sink(String recipeId, FlowRole role, double perSecond) {
    }

    private final List<Process> processes;
    private final Map<String, Double> crafts;

    FlowAllocator(List<Process> processes, Map<String, Double> crafts) {
        this.processes = processes;
        this.crafts = crafts;
    }

    List<Flow> allocate(String item, double imported, double demanded, double surplus) {
        List<Source> sources = new ArrayList<>();
        List<Sink> sinks = new ArrayList<>();
        List<Flow> flows = new ArrayList<>();
        for (Process process : processes) {
            double rate = crafts.get(process.id());
            double made = process.production().getOrDefault(item, 0.0) * rate;
            double ingredient = process.inputs().getOrDefault(item, 0.0) * rate;
            double fuel = item.equals(process.fuelItem()) ? process.fuelPerCraft() * rate : 0;

            double ownIngredient = Math.min(made, ingredient);
            double ownFuel = Math.min(made - ownIngredient, fuel);
            add(flows, new Flow(process.id(), process.id(), item, ownIngredient, FlowRole.INGREDIENT));
            add(flows, new Flow(process.id(), process.id(), item, ownFuel, FlowRole.FUEL));
            sources.add(new Source(process.id(), made - ownIngredient - ownFuel));
            sinks.add(new Sink(process.id(), FlowRole.INGREDIENT, ingredient - ownIngredient));
            sinks.add(new Sink(process.id(), FlowRole.FUEL, fuel - ownFuel));
        }
        sources.add(new Source(null, imported));
        sinks.add(new Sink(null, FlowRole.TARGET, demanded));
        sinks.add(new Sink(null, FlowRole.SURPLUS, surplus));

        if (item.equals(NuclearRecycling.RECOVERED)) preferRecovered(sources, sinks, flows);
        double total = sources.stream().mapToDouble(Source::perSecond).sum();
        if (total > 0) {
            for (Source source : sources) {
                for (Sink sink : sinks) {
                    add(flows, new Flow(source.recipeId(), sink.recipeId(), item,
                            source.perSecond() * sink.perSecond() / total, sink.role()));
                }
            }
        }
        return flows;
    }

    /** Recovered uranium goes back into fuel before the remaining producers share demand and surplus. */
    private static void preferRecovered(List<Source> sources, List<Sink> sinks, List<Flow> flows) {
        for (int i = 0; i < sources.size(); i++) {
            Source source = sources.get(i);
            if (!NuclearRecycling.REPROCESS.equals(source.recipeId())) continue;
            double remaining = source.perSecond();
            for (int j = 0; j < sinks.size() && remaining > NEGLIGIBLE; j++) {
                Sink sink = sinks.get(j);
                if (!NuclearRecycling.FUEL.equals(sink.recipeId()) || sink.role() != FlowRole.INGREDIENT) continue;
                double amount = Math.min(remaining, sink.perSecond());
                add(flows, new Flow(source.recipeId(), sink.recipeId(), NuclearRecycling.RECOVERED, amount, sink.role()));
                remaining -= amount;
                sinks.set(j, new Sink(sink.recipeId(), sink.role(), sink.perSecond() - amount));
            }
            sources.set(i, new Source(source.recipeId(), remaining));
        }
    }

    private static void add(List<Flow> flows, Flow flow) {
        if (flow.perSecond() > NEGLIGIBLE) {
            flows.add(flow);
        }
    }
}
