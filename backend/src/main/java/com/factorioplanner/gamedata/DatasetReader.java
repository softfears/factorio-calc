package com.factorioplanner.gamedata;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Turns dataset files into datasets. A file with {@code "extends"} is a mod: it is merged over its base, adding
 * or replacing elements by id. Ids listed in {@code "remove"} (by section) disappear.
 */
public final class DatasetReader {

    private static final String EXTENDS = "extends";
    private static final String REMOVE = "remove";

    private final ObjectMapper mapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, true)
            .configure(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES, false);

    /** @param files parsed dataset files by id, in any order */
    public Map<String, GameDataset> read(Map<String, JsonNode> files) {
        Map<String, GameDataset> datasets = new LinkedHashMap<>();
        for (String id : files.keySet()) {
            ObjectNode complete = resolve(id, files, new ArrayList<>());
            try {
                datasets.put(id, new GameDataset(mapper.treeToValue(complete, DatasetContent.class)));
            } catch (JsonProcessingException e) {
                throw new InvalidDatasetException("Nie można odczytać zestawu danych " + id + ": " + e.getOriginalMessage(), e);
            }
        }
        return datasets;
    }

    private ObjectNode resolve(String id, Map<String, JsonNode> files, List<String> path) {
        if (path.contains(id)) {
            throw new InvalidDatasetException("Zestawy danych rozszerzają się w kółko: " + String.join(" -> ", path) + " -> " + id);
        }
        if (!(files.get(id) instanceof ObjectNode own)) {
            throw new InvalidDatasetException("Brak bazowego zestawu danych: " + id);
        }
        if (!own.hasNonNull(EXTENDS)) {
            return own;
        }
        path.add(id);
        ObjectNode merged = resolve(own.get(EXTENDS).asText(), files, path).deepCopy();
        remove(merged, own.path(REMOVE));
        own.properties().forEach(e -> {
            if (!e.getKey().equals(EXTENDS) && !e.getKey().equals(REMOVE)) {
                merged.set(e.getKey(), merge(merged.get(e.getKey()), e.getValue()));
            }
        });
        return merged;
    }

    private static void remove(ObjectNode target, JsonNode removals) {
        removals.properties().forEach(section -> {
            Set<String> ids = new HashSet<>();
            section.getValue().forEach(id -> ids.add(id.asText()));
            if (target.get(section.getKey()) instanceof ArrayNode elements) {
                for (int i = elements.size() - 1; i >= 0; i--) {
                    if (ids.contains(elements.get(i).path("id").asText())) {
                        elements.remove(i);
                    }
                }
            }
        });
    }

    private static JsonNode merge(JsonNode base, JsonNode overlay) {
        if (base instanceof ObjectNode baseObject && overlay instanceof ObjectNode overlayObject) {
            overlayObject.properties().forEach(e -> {
                if (e.getValue().isNull()) {
                    baseObject.remove(e.getKey());
                } else {
                    baseObject.set(e.getKey(), merge(baseObject.get(e.getKey()), e.getValue()));
                }
            });
            return baseObject;
        }
        if (base instanceof ArrayNode baseArray && overlay instanceof ArrayNode overlayArray && identified(overlayArray)) {
            return mergeById(baseArray, overlayArray);
        }
        return overlay;
    }

    private static boolean identified(ArrayNode array) {
        return !array.isEmpty() && array.get(0).has("id");
    }

    private static ArrayNode mergeById(ArrayNode base, ArrayNode overlay) {
        Map<String, Integer> positions = new HashMap<>();
        for (int i = 0; i < base.size(); i++) {
            positions.put(base.get(i).path("id").asText(), i);
        }
        for (JsonNode element : overlay) {
            Integer position = positions.get(element.path("id").asText());
            if (position == null) {
                base.add(element);
            } else {
                base.set(position, element);
            }
        }
        return base;
    }
}
