package com.factorioplanner.gamedata;

import com.factorioplanner.recipe.Recipe;
import com.factorioplanner.support.Datasets;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DatasetReaderTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static Map<String, GameDataset> readWith(String modId, String mod) throws Exception {
        Map<String, JsonNode> files = new HashMap<>();
        files.put("vanilla-2.1", Datasets.file("vanilla-2.1"));
        files.put(modId, JSON.readTree(mod));
        return new DatasetReader().read(files);
    }

    @Test
    void shippedDatasetsNameTheirVersionAndSource() {
        assertThat(Datasets.SPACE_AGE.content().gameVersion()).isEqualTo("2.1.28");
        assertThat(Datasets.VANILLA_1.content().source().url()).contains("wube/factorio-data");
        assertThat(Datasets.VANILLA_1.findItem("rocket-control-unit")).isPresent();
        assertThat(Datasets.VANILLA_2.findItem("rocket-control-unit")).isEmpty();
        assertThat(Datasets.SPACE_AGE.findMachine("foundry")).isPresent();
        assertThat(Datasets.VANILLA_2.findMachine("foundry")).isEmpty();
    }

    @Test
    void modAddsReplacesAndRemoves() throws Exception {
        GameDataset modded = readWith("mod", """
                {"extends": "vanilla-2.1", "id": "mod", "name": "Mod",
                 "items": [{"id": "alloy", "name": "Alloy", "type": "ITEM", "group": "other"}],
                 "recipes": [
                   {"id": "alloy", "name": "Alloy", "kind": "CRAFTING", "categories": ["smelting"], "seconds": 4,
                    "ingredients": [{"item": "iron-plate", "amount": 2}], "products": [{"item": "alloy", "amount": 1}]},
                   {"id": "iron-gear-wheel", "name": "Cheap gear", "kind": "CRAFTING", "categories": ["crafting"], "seconds": 0.5,
                    "ingredients": [{"item": "alloy", "amount": 1}], "products": [{"item": "iron-gear-wheel", "amount": 1}]}],
                 "defaults": {"recipes": {"alloy": "alloy", "pistol": null}},
                 "remove": {"recipes": ["coal-liquefaction"]}}""").get("mod");

        assertThat(modded.recipe("iron-gear-wheel").ingredients().getFirst().item()).isEqualTo("alloy");
        assertThat(modded.recipesProducing("alloy")).extracting(Recipe::id).containsExactly("alloy");
        assertThat(modded.findRecipe("coal-liquefaction")).isEmpty();
        assertThat(modded.findRecipe("iron-plate")).isPresent();
        assertThat(Datasets.VANILLA_2.recipe("iron-gear-wheel").ingredients().getFirst().item()).isEqualTo("iron-plate");
    }

    @Test
    void incompleteRecipeIsRejectedWithItsName() {
        assertThatThrownBy(() -> readWith("mod", """
                {"extends": "vanilla-2.1", "id": "mod",
                 "recipes": [{"id": "broken", "name": "Broken", "kind": "CRAFTING", "categories": ["crafting"], "seconds": 0,
                              "ingredients": [{"item": "ghost", "amount": 1}], "products": []}]}"""))
                .isInstanceOf(InvalidDatasetException.class)
                .hasMessageContaining("broken nie ma produktów")
                .hasMessageContaining("dodatniego czasu")
                .hasMessageContaining("ghost");
    }

    @Test
    void recipeWithoutMachineIsRejected() {
        assertThatThrownBy(() -> readWith("mod", """
                {"extends": "vanilla-2.1", "id": "mod",
                 "recipes": [{"id": "magic", "name": "Magic", "kind": "CRAFTING", "categories": ["magic"], "seconds": 1,
                              "products": [{"item": "coal", "amount": 1}]}]}"""))
                .hasMessageContaining("żadna maszyna nie obsługuje receptury magic");
    }

    @Test
    void missingBaseAndLoopsAreRejected() {
        assertThatThrownBy(() -> readWith("mod", "{\"extends\": \"nowhere\", \"id\": \"mod\"}"))
                .hasMessageContaining("nowhere");
        assertThatThrownBy(() -> readWith("mod", "{\"extends\": \"mod\", \"id\": \"mod\"}"))
                .hasMessageContaining("w kółko");
    }
}
