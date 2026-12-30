package com.factorioplanner.simulation;

import com.factorioplanner.production.ModuleSelection;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

/** Settings of entities that 1.1 and 2.0 write in different ways. */
final class EntityJson {

    private EntityJson() {
    }

    /** {@code null} for normal quality. */
    static String quality(JsonNode node) {
        return node.hasNonNull("quality") ? node.path("quality").asText() : null;
    }

    static List<ModuleSelection> modules(JsonNode entity) {
        List<ModuleSelection> modules = new ArrayList<>();
        JsonNode items = entity.path("items");
        if (items.isArray()) {
            items.forEach(i -> modules.add(new ModuleSelection(i.path("id").path("name").asText(), quality(i.path("id")), i.path("items").path("in_inventory").size())));
        } else {
            items.properties().forEach(e -> modules.add(new ModuleSelection(e.getKey(), null, e.getValue().asInt())));
        }
        return modules;
    }
}
