package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintContent.MachineGroup;
import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.LayoutAnalyzer;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.machine.Machine;
import com.factorioplanner.production.PlanValidator;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.recipe.Recipe;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Shows what blueprints contain and turns them into a part of a factory layout. */
public final class BlueprintImporter {

    /** Previews are left out when a book has more entities than this. */
    private static final int MAXIMUM_DRAWN_IN_TOTAL = 120_000;

    private final LayoutAnalyzer analyzer;

    public BlueprintImporter(LayoutAnalyzer analyzer) {
        this.analyzer = analyzer;
    }

    /** @param warnings parts of the equipment that had to be left out */
    public record PlacedBlueprint(FactoryLayout layout, List<String> warnings) {
    }

    List<BlueprintContent> read(GameDataset dataset, List<Blueprint> blueprints) {
        boolean draw = blueprints.stream().mapToInt(b -> b.entities().size()).sum() <= MAXIMUM_DRAWN_IN_TOTAL;
        List<BlueprintContent> contents = new ArrayList<>();
        for (int i = 0; i < blueprints.size(); i++) {
            contents.add(new BlueprintReader(dataset).read(i, blueprints.get(i), draw));
        }
        return contents;
    }

    /** @param recipes recipes chosen for machine groups the blueprint says nothing about; without a choice the suggestion counts */
    PlacedBlueprint place(GameDataset dataset, ProductionPlan plan, Blueprint blueprint, Map<String, String> recipes) {
        new PlanValidator(dataset).validate(plan);
        BlueprintContent content = new BlueprintReader(dataset).read(0, blueprint, false);
        return place(dataset, plan, content.machines(), content.beltId(), recipes);
    }

    /** Connects groups of machines from anywhere, not only from a blueprint, into a part of a factory layout. */
    public PlacedBlueprint place(GameDataset dataset, ProductionPlan plan, List<MachineGroup> machines, String beltId, Map<String, String> recipes) {
        BlueprintLayoutBuilder builder = new BlueprintLayoutBuilder(dataset, plan, analyzer, beltId);
        boolean empty = true;
        for (MachineGroup group : machines) {
            String recipeId = group.recipeId() != null ? group.recipeId() : recipes.getOrDefault(group.id(), group.suggestedRecipeId());
            if (recipeId != null) {
                builder.addMachines(group, recipe(dataset, recipeId, dataset.machine(group.machineId())));
                empty = false;
            }
        }
        if (empty) {
            throw new InvalidRequestException("Nie ma tu maszyn z recepturą, więc nie ma czego dodać do planu.", List.of());
        }
        return new PlacedBlueprint(builder.build(), List.copyOf(builder.warnings()));
    }

    private static Recipe recipe(GameDataset dataset, String recipeId, Machine machine) {
        Recipe recipe = dataset.recipe(recipeId);
        if (!machine.canRun(recipe)) {
            throw new InvalidRequestException("Maszyna " + machine.name() + " nie wykona receptury " + recipe.name() + ".", List.of());
        }
        return recipe;
    }
}
