package com.factorioplanner.calculation;

import com.factorioplanner.production.MachinePerformance;
import com.factorioplanner.recipe.Recipe;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * A recipe with its machine: what exactly goes in and comes out per craft.
 *
 * @param performance  {@code null} for processes without a machine
 * @param inputs       ingredients per craft, without fuel
 * @param outputs      expected products per craft, productivity and resource yield included
 * @param fuelItem     {@code null} when no fuel item is burned or fuel is not part of the plan
 * @param burntResult  item left after burning the fuel, or {@code null}
 */
public record Process(
        Recipe recipe,
        MachinePerformance performance,
        Map<String, Double> inputs,
        Map<String, Double> outputs,
        String fuelItem,
        double fuelPerCraft,
        String burntResult) {

    public String id() {
        return recipe.id();
    }

    /** Ingredients and fuel. */
    public Map<String, Double> consumption() {
        if (fuelItem == null) {
            return inputs;
        }
        Map<String, Double> all = new HashMap<>(inputs);
        all.merge(fuelItem, fuelPerCraft, Double::sum);
        return all;
    }

    /** Products and what remains of the fuel. */
    public Map<String, Double> production() {
        if (burntResult == null) {
            return outputs;
        }
        Map<String, Double> all = new HashMap<>(outputs);
        all.merge(burntResult, fuelPerCraft, Double::sum);
        return all;
    }

    /** Positive: net output, negative: net consumption. */
    public double net(String item) {
        return production().getOrDefault(item, 0.0) - consumption().getOrDefault(item, 0.0);
    }

    public Set<String> items() {
        Set<String> items = new LinkedHashSet<>(production().keySet());
        items.addAll(consumption().keySet());
        return items;
    }
}
