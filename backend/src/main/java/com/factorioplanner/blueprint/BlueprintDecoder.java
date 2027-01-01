package com.factorioplanner.blueprint;

import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.production.ModuleSelection;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.zip.InflaterInputStream;

/**
 * Reads the text the game exports: a version digit and base64 of deflated JSON, or, since 2.0, the JSON itself.
 *
 * @see <a href="https://wiki.factorio.com/Blueprint_string_format">Blueprint string format</a>
 */
public final class BlueprintDecoder {

    private static final int MAXIMUM_JSON_BYTES = 64 * 1024 * 1024;
    private static final int MAXIMUM_BLUEPRINTS = 1000;
    private static final int MAXIMUM_BOOK_DEPTH = 20;
    /** Highest direction before 2.0, which doubled the number of directions to 16. */
    private static final int LAST_OLD_DIRECTION = 7;

    private final ObjectMapper mapper = new ObjectMapper();

    /** @return every blueprint in the text; books are flattened in their order */
    List<Blueprint> decode(String text) {
        List<Blueprint> blueprints = new ArrayList<>();
        collect(parse(text.strip()), List.of(), blueprints);
        if (blueprints.isEmpty()) {
            throw invalid("W tym tekście nie ma żadnego blueprintu. Plany ulepszeń i rozbiórki nie zawierają fabryki.");
        }
        return blueprints;
    }

    /** The first blueprint of a text that this program wrote, with everything that the game reads. */
    public JsonNode raw(String text) {
        return parse(text).path("blueprint");
    }

    private JsonNode parse(String text) {
        try {
            if (text.startsWith("{") && text.length() > MAXIMUM_JSON_BYTES) {
                throw invalid("Ten blueprint jest za duży. Wklej pojedynczy blueprint zamiast całej księgi.");
            }
            byte[] json = text.startsWith("{") ? text.getBytes(StandardCharsets.UTF_8) : inflate(text);
            if (json.length > MAXIMUM_JSON_BYTES) {
                throw invalid("Ten blueprint jest za duży. Wklej pojedynczy blueprint zamiast całej księgi.");
            }
            JsonNode root = mapper.readTree(json);
            if (root == null || !root.isObject()) {
                throw notABlueprint();
            }
            return root;
        } catch (JsonProcessingException e) {
            throw notABlueprint();
        } catch (IOException e) {
            throw invalid("Tekst blueprintu jest uszkodzony albo skopiowany tylko częściowo.");
        }
    }

    private static byte[] inflate(String text) throws IOException {
        if (!text.startsWith("0")) {
            throw notABlueprint();
        }
        byte[] compressed;
        try {
            compressed = Base64.getMimeDecoder().decode(text.substring(1));
        } catch (IllegalArgumentException e) {
            throw notABlueprint();
        }
        try (InflaterInputStream in = new InflaterInputStream(new ByteArrayInputStream(compressed))) {
            byte[] json = in.readNBytes(MAXIMUM_JSON_BYTES + 1);
            if (json.length > MAXIMUM_JSON_BYTES) {
                throw invalid("Ten blueprint jest za duży. Wklej pojedynczy blueprint zamiast całej księgi.");
            }
            return json;
        }
    }

    private static void collect(JsonNode node, List<String> book, List<Blueprint> found) {
        if (node.path("blueprint").isObject()) {
            if (found.size() == MAXIMUM_BLUEPRINTS) {
                throw invalid("W księdze jest ponad " + MAXIMUM_BLUEPRINTS + " blueprintów. Wklej jej mniejszą część.");
            }
            found.add(blueprint(node.get("blueprint"), book));
        } else if (node.path("blueprint_book").isObject() && book.size() < MAXIMUM_BOOK_DEPTH) {
            JsonNode content = node.get("blueprint_book");
            List<String> path = new ArrayList<>(book);
            path.add(content.path("label").asText("Księga"));
            content.path("blueprints").forEach(child -> collect(child, List.copyOf(path), found));
        }
    }

    private static Blueprint blueprint(JsonNode node, List<String> book) {
        JsonNode entities = node.path("entities");
        int highest = 0;
        for (JsonNode entity : entities) {
            highest = Math.max(highest, entity.path("direction").asInt());
        }
        boolean sixteen = node.path("version").asLong() >>> 48 >= 2 || highest > LAST_OLD_DIRECTION;
        List<Blueprint.Entity> read = new ArrayList<>();
        entities.forEach(entity -> read.add(entity(entity, sixteen ? 4 : 2)));
        return new Blueprint(textOrNull(node, "label"), book, List.copyOf(read));
    }

    private static Blueprint.Entity entity(JsonNode node, int directionsPerTurn) {
        JsonNode position = node.path("position");
        String name = node.path("name").asText();
        int direction = node.path("direction").asInt();
        // Locomotives and wagons can stand at any angle, written as a part of a whole turn.
        int quarters = node.has("orientation") ? (int) Math.round(node.get("orientation").asDouble() * 4) : direction / directionsPerTurn;
        return new Blueprint.Entity(name, position.path("x").asDouble(), position.path("y").asDouble(),
                Math.floorMod(quarters, 4), textOrNull(node, "recipe"),
                textOrNull(node, "quality"), requests(node.path("items")),
                node.path("type").asText().equals("output"),
                name.endsWith("-rail") || name.contains("curved-rail") ? (Integer) (direction * 4 / directionsPerTurn) : null);
    }

    private static List<ModuleSelection> requests(JsonNode items) {
        List<ModuleSelection> requests = new ArrayList<>();
        if (items.isObject()) {
            // Before 2.0: {"speed-module": 4}
            items.properties().forEach(e -> addRequest(requests, e.getKey(), null, e.getValue().asInt()));
        }
        if (items.isArray()) {
            // Since 2.0: [{"id": {"name", "quality"}, "items": {"in_inventory": [{"inventory", "stack", "count"}]}}]
            for (JsonNode plan : items) {
                int count = 0;
                for (JsonNode place : plan.path("items").path("in_inventory")) {
                    count += place.path("count").asInt(1);
                }
                addRequest(requests, plan.path("id").path("name").asText(), textOrNull(plan.path("id"), "quality"), count);
            }
        }
        return List.copyOf(requests);
    }

    private static void addRequest(List<ModuleSelection> requests, String name, String quality, int count) {
        if (count > 0) {
            requests.add(new ModuleSelection(name, quality, count));
        }
    }

    private static String textOrNull(JsonNode node, String field) {
        String text = node.path(field).asText("");
        return text.isBlank() ? null : text;
    }

    private static InvalidRequestException notABlueprint() {
        return invalid("To nie jest blueprint z Factorio. W grze otwórz blueprint, wybierz „Eksportuj do tekstu” i skopiuj całość.");
    }

    private static InvalidRequestException invalid(String message) {
        return new InvalidRequestException(message, List.of());
    }
}
