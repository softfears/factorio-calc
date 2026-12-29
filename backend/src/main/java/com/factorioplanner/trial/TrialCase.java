package com.factorioplanner.trial;

import com.factorioplanner.calculation.CalculationResult;
import com.factorioplanner.calculation.CalculationResult.Amount;
import com.factorioplanner.calculation.CalculationResult.ItemBalance;
import com.factorioplanner.calculation.CalculationResult.Step;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.gamedata.ProductivityResearch;
import com.factorioplanner.logistics.InserterCapacityLevel;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.ProductionTarget;
import com.factorioplanner.recipe.RecipeKind;
import com.factorioplanner.trial.TrialController.TrialRequest;
import com.factorioplanner.trial.TrialStatus.Product;
import com.factorioplanner.trial.TrialStatus.ProductKind;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** What the game has to know about one blueprint, and what the blueprint has to make. */
final class TrialCase {

    private static final int TICKS_PER_MINUTE = 3600;

    private final GameDataset dataset;
    private final TrialRequest request;
    private final ProductionPlan plan;
    /** Recipe of the laboratories; {@code null} when none stand in the blueprint. */
    private final Step laboratories;
    private final List<Product> goals = new ArrayList<>();
    private final Map<String, Double> stocked = new LinkedHashMap<>();

    TrialCase(GameDataset dataset, TrialRequest request, CalculationResult calculated) {
        this.dataset = dataset;
        this.request = request;
        this.plan = request.plan();
        this.laboratories = !request.hasLaboratories() ? null
                : calculated.steps().stream().filter(s -> s.kind() == RecipeKind.RESEARCH).findFirst().orElse(null);
        Set<String> targets = plan.targets().stream().map(ProductionTarget::itemId).collect(Collectors.toSet());
        Map<String, Double> outputs = new LinkedHashMap<>();
        request.ports().stream().filter(p -> !p.isInput()).forEach(p -> outputs.merge(p.itemId(), p.perSecond(), Double::sum));
        // Furnaces alone make none of the targets. Beside a target, everything else is a by-product.
        boolean hasTarget = laboratories != null || !request.stocks().isEmpty() || outputs.keySet().stream().anyMatch(targets::contains);
        outputs.forEach((item, rate) -> {
            if (rate > 0 && (!hasTarget || targets.contains(item))) {
                goals.add(new Product(item, ProductKind.MADE, rate, 0, null));
            }
        });
        if (laboratories != null) {
            laboratories.inputs().forEach(a -> goals.add(new Product(a.itemId(), ProductKind.RESEARCHED, a.perSecond() / request.copies(), 0, null)));
        }
        Map<String, Double> demanded = calculated.items().stream().collect(Collectors.toMap(ItemBalance::itemId, ItemBalance::demanded));
        Set<String> chests = new LinkedHashSet<>();
        request.stocks().forEach(s -> chests.add(s.itemId()));
        for (String item : chests) {
            double rate = demanded.getOrDefault(item, 0.0) / request.copies();
            if (rate > 0 && !outputs.containsKey(item)) {
                stocked.put(item, rate / request.stocks().stream().filter(s -> s.itemId().equals(item)).count());
                goals.add(new Product(item, ProductKind.MADE, rate, 0, null));
            }
        }
    }

    List<Product> goals() {
        return goals;
    }

    Set<String> inputs() {
        return request.ports().stream().filter(Port::isInput).map(Port::itemId).collect(Collectors.toSet());
    }

    static String key(Product product) {
        return (product.kind() == ProductKind.RESEARCHED ? "used:" : "out:") + product.itemId();
    }

    /** The settings file of the mod. */
    String lua(int gameMinutes) {
        Map<String, Object> table = new LinkedHashMap<>();
        table.put("text", request.text().strip());
        table.put("totalTicks", gameMinutes * TICKS_PER_MINUTE);
        InserterCapacityLevel capacity = dataset.content().inserterCapacityLevels().stream()
                .filter(l -> l.level() <= plan.logistics().inserterCapacityLevel()).reduce((a, b) -> b).orElse(new InserterCapacityLevel(0, 1, 1));
        table.put("hand", capacity.hand());
        table.put("bulkHand", capacity.bulkHand());
        table.put("beltStack", plan.logistics().beltStackSize());
        table.put("labSpeed", dataset.content().labResearch().speedBonus(level(dataset.content().labResearch().id())));
        List<ProductivityResearch> research = dataset.content().productivityResearch();
        table.put("labProductivity", research.stream().mapToDouble(r -> r.researchPerLevel() * level(r.id())).sum());
        Map<String, Double> recipes = new HashMap<>();
        research.forEach(r -> r.recipes().forEach((id, bonus) -> {
            if (level(r.id()) > 0) {
                recipes.merge(id, bonus * level(r.id()), Double::sum);
            }
        }));
        table.put("recipeProductivity", recipes);
        table.put("packs", laboratories == null ? List.of() : laboratories.inputs().stream().map(Amount::itemId).toList());
        table.put("cycle", laboratories == null ? 1 : dataset.recipe(laboratories.recipeId()).seconds());
        table.put("ports", request.ports().stream().map(this::port).toList());
        table.put("chests", request.stocks().stream().filter(s -> stocked.containsKey(s.itemId()))
                .map(s -> Map.of("x", s.x(), "y", s.y(), "item", s.itemId(), "rate", stocked.get(s.itemId()))).toList());
        table.put("goals", goals.stream().collect(Collectors.toMap(TrialCase::key, Product::planned)));
        return "return " + LuaTable.write(table) + "\n";
    }

    private int level(String research) {
        return plan.researchLevels().getOrDefault(research, 0);
    }

    private Map<String, Object> port(Port port) {
        Map<String, Object> table = new LinkedHashMap<>();
        table.put("x", port.x());
        table.put("y", port.y());
        table.put("item", port.itemId());
        table.put("input", port.isInput());
        table.put("fluid", dataset.item(port.itemId()).isFluid());
        table.put("rate", port.isInput() && request.supply().isLimited() ? port.perSecond() * request.supply().share() : port.perSecond());
        table.put("limited", !port.isInput() || request.supply().isLimited());
        table.put("oneSide", port.isInput() && request.supply().hasOneLane());
        return table;
    }
}
