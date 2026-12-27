package com.factorioplanner.item;

import com.factorioplanner.gamedata.DatasetRegistry;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.recipe.Recipe;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;

@RestController
@RequestMapping("/api/v1/datasets/{datasetId}/items")
@Tag(name = "Przedmioty", description = "Przedmioty, surowce i płyny")
class ItemController {

    /** An item with everything that makes or uses it. */
    record ItemDetails(Item item, List<Recipe> producedBy, List<Recipe> consumedBy) {
    }

    private final DatasetRegistry registry;

    ItemController(DatasetRegistry registry) {
        this.registry = registry;
    }

    @GetMapping
    @Operation(summary = "Wyszukiwanie przedmiotów po nazwie lub identyfikatorze")
    List<Item> search(@PathVariable String datasetId, @RequestParam(defaultValue = "") String query) {
        String text = query.trim().toLowerCase(Locale.ROOT);
        return registry.get(datasetId).content().items().stream()
                .filter(i -> i.id().contains(text) || i.name().toLowerCase(Locale.ROOT).contains(text)).toList();
    }

    @GetMapping("/{itemId}")
    @Operation(summary = "Przedmiot z recepturami, które go wytwarzają i zużywają")
    ItemDetails get(@PathVariable String datasetId, @PathVariable String itemId) {
        GameDataset dataset = registry.get(datasetId);
        return new ItemDetails(dataset.item(itemId), dataset.recipesProducing(itemId), dataset.recipesConsuming(itemId));
    }
}
