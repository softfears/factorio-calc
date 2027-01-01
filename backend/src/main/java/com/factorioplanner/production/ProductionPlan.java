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
 * @param researchLevels       level by id of a productivity research or of the laboratory speed research
 * @param resourceYieldPercent yield of oil fields and similar
 * @param planetId             where the factory stands; {@code null} mixes the recipes of all planets
 * @param power                the factory's own power plant; {@code null} means that power comes from outside
 * @param smelting             whether the furnaces are built with the factory; does not change any amounts
 * @param flooringId           what the ground under an exported factory is covered with; {@code null} leaves it bare
 * @param laboratoryPlace      where the laboratories of an exported factory stand
 * @param laboratoryScheme     how they are arranged; some arrangements add beacons, which also speeds them up in the calculation
 * @param defence              what protects an exported factory; {@code null} for nothing
 * @param robots               flying robots in an exported factory
 * @param modules              modules that the program chooses where the player has set none; {@code null} leaves those slots empty
 * @param partsLineSide        side of the factory on the map at which a separate line of building parts stands; {@code null} for either
 *                             the left or the right one
 * @param reinforcement        what an exported factory gets beyond the plan after a trial in the game; {@code null} for nothing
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
        @Valid LogisticsSettings logistics,
        String planetId,
        @Valid PowerSettings power,
        Smelting smelting,
        String flooringId,
        @Valid LaboratoryPlace laboratoryPlace,
        LaboratoryScheme laboratoryScheme,
        @Valid DefenceSettings defence,
        RobotNetwork robots,
        @Valid ModuleStrategy modules,
        LaboratoryPlace.Side partsLineSide,
        @Valid Reinforcement reinforcement) {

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
        smelting = smelting == null ? Smelting.INCLUDED : smelting;
        laboratoryPlace = laboratoryPlace == null ? LaboratoryPlace.DEFAULT : laboratoryPlace;
        laboratoryScheme = laboratoryScheme == null ? LaboratoryScheme.DIRECT : laboratoryScheme;
        robots = robots == null ? RobotNetwork.NONE : robots;
    }

    /** The same settings for other goals. Electricity is made only if it is one of them. */
    public ProductionPlan forGoals(List<ProductionTarget> goals, Set<String> imports) {
        return new ProductionPlan(datasetId, goals, recipeChoices, imports, conversionRecipes, machineChoices,
                machineSetups, recipeSetups, fuelChoices, includeFuel, researchLevels, resourceYieldPercent, logistics,
                planetId, power == null ? null : power.withoutDemand(), smelting, flooringId, laboratoryPlace, laboratoryScheme, defence, robots, modules, partsLineSide, reinforcement);
    }

    /** The same plan with other amounts of its goals. */
    public ProductionPlan withTargets(List<ProductionTarget> changed) {
        return new ProductionPlan(datasetId, changed, recipeChoices, importedItems, conversionRecipes, machineChoices,
                machineSetups, recipeSetups, fuelChoices, includeFuel, researchLevels, resourceYieldPercent, logistics,
                planetId, power, smelting, flooringId, laboratoryPlace, laboratoryScheme, defence, robots, modules, partsLineSide, reinforcement);
    }

    public ProductionPlan withLogistics(LogisticsSettings changed) {
        return new ProductionPlan(datasetId, targets, recipeChoices, importedItems, conversionRecipes, machineChoices,
                machineSetups, recipeSetups, fuelChoices, includeFuel, researchLevels, resourceYieldPercent, changed,
                planetId, power, smelting, flooringId, laboratoryPlace, laboratoryScheme, defence, robots, modules, partsLineSide, reinforcement);
    }

    /** Move the smelting district without changing production or the original saved plan. */
    public ProductionPlan withSmelting(Smelting changed) {
        return new ProductionPlan(datasetId, targets, recipeChoices, importedItems, conversionRecipes, machineChoices,
                machineSetups, recipeSetups, fuelChoices, includeFuel, researchLevels, resourceYieldPercent, logistics,
                planetId, power, changed, flooringId, laboratoryPlace, laboratoryScheme, defence, robots, modules, partsLineSide, reinforcement);
    }

    /** The same plan, exported with more machines and belts. */
    public ProductionPlan withReinforcement(Reinforcement changed) {
        return new ProductionPlan(datasetId, targets, recipeChoices, importedItems, conversionRecipes, machineChoices,
                machineSetups, recipeSetups, fuelChoices, includeFuel, researchLevels, resourceYieldPercent, logistics,
                planetId, power, smelting, flooringId, laboratoryPlace, laboratoryScheme, defence, robots, modules, partsLineSide, changed);
    }

    /** The same plan with other equipment of single production steps. */
    public ProductionPlan withRecipeSetups(Map<String, MachineSetup> setups) {
        return new ProductionPlan(datasetId, targets, recipeChoices, importedItems, conversionRecipes, machineChoices,
                machineSetups, setups, fuelChoices, includeFuel, researchLevels, resourceYieldPercent, logistics,
                planetId, power, smelting, flooringId, laboratoryPlace, laboratoryScheme, defence, robots, modules, partsLineSide, reinforcement);
    }
}
