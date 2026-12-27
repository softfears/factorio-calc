package com.factorioplanner.production;

import com.factorioplanner.common.Lists;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Everything the user decides about a factory. Omitted choices fall back to the dataset's defaults,
 * so a plan with one target is already complete.
 *
 * @param recipeChoices        recipe by item id
 * @param importedItems        items delivered from outside; their production is not expanded
 * @param conversionRecipes    recipes allowed to process by-products; {@code null} means the dataset's list
 * @param machineChoices       machine by recipe category
 * @param machineSetups        default equipment by machine id
 * @param recipeSetups         equipment of a single production step by recipe id
 * @param fuelChoices          fuel by fuel category
 * @param includeFuel          whether fuel of burner machines is part of the production chain
 * @param researchLevels       level by productivity research id
 * @param resourceYieldPercent yield of oil fields and similar
 */
public record ProductionPlan(
        @NotBlank String datasetId,
        @NotNull @Size(max = 50) List<@Valid ProductionTarget> targets,
        Map<String, String> recipeChoices,
        Set<String> importedItems,
        List<String> conversionRecipes,
        Map<String, String> machineChoices,
        Map<String, @Valid MachineSetup> machineSetups,
        Map<String, @Valid MachineSetup> recipeSetups,
        Map<String, String> fuelChoices,
        Boolean includeFuel,
        Map<String, @PositiveOrZero @DecimalMax("1000") Integer> researchLevels,
        @Positive @DecimalMax("100000") Double resourceYieldPercent,
        @Valid LogisticsSettings logistics) {

    public ProductionPlan {
        targets = Lists.copyOrEmpty(targets);
        recipeChoices = recipeChoices == null ? Map.of() : Map.copyOf(recipeChoices);
        importedItems = importedItems == null ? Set.of() : Set.copyOf(importedItems);
        conversionRecipes = Lists.copyOrNull(conversionRecipes);
        machineChoices = machineChoices == null ? Map.of() : Map.copyOf(machineChoices);
        machineSetups = machineSetups == null ? Map.of() : Map.copyOf(machineSetups);
        recipeSetups = recipeSetups == null ? Map.of() : Map.copyOf(recipeSetups);
        fuelChoices = fuelChoices == null ? Map.of() : Map.copyOf(fuelChoices);
        includeFuel = includeFuel == null || includeFuel;
        researchLevels = researchLevels == null ? Map.of() : Map.copyOf(researchLevels);
        resourceYieldPercent = resourceYieldPercent == null ? 100.0 : resourceYieldPercent;
        logistics = logistics == null ? LogisticsSettings.DEFAULT : logistics;
    }
}
