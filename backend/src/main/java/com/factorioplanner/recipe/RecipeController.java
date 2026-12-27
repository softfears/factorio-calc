package com.factorioplanner.recipe;

import com.factorioplanner.gamedata.DatasetRegistry;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.machine.Machine;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/datasets/{datasetId}/recipes")
@Tag(name = "Receptury")
class RecipeController {

    record RecipeDetails(Recipe recipe, List<Machine> machines) {
    }

    private final DatasetRegistry registry;

    RecipeController(DatasetRegistry registry) {
        this.registry = registry;
    }

    @GetMapping
    @Operation(summary = "Receptury, opcjonalnie tylko wytwarzające lub zużywające dany przedmiot")
    List<Recipe> list(
            @PathVariable String datasetId,
            @RequestParam(required = false) String produces,
            @RequestParam(required = false) String consumes,
            @RequestParam(required = false) RecipeKind kind) {
        return registry.get(datasetId).recipes().stream()
                .filter(r -> produces == null || r.produces(produces))
                .filter(r -> consumes == null || r.consumes(consumes))
                .filter(r -> kind == null || r.kind() == kind).toList();
    }

    @GetMapping("/{recipeId}")
    @Operation(summary = "Receptura z maszynami, które mogą ją wykonać")
    RecipeDetails get(@PathVariable String datasetId, @PathVariable String recipeId) {
        GameDataset dataset = registry.get(datasetId);
        Recipe recipe = dataset.recipe(recipeId);
        return new RecipeDetails(recipe, dataset.machinesFor(recipe));
    }
}
