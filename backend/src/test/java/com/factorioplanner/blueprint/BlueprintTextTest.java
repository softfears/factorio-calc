package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintText.Bounds;
import com.factorioplanner.blueprint.BlueprintText.Part;
import com.factorioplanner.blueprint.BlueprintText.Tile;
import com.factorioplanner.blueprint.BlueprintText.Written;
import com.factorioplanner.common.InvalidRequestException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class BlueprintTextTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    /** @param entities JSON of the entities, without brackets */
    public static String blueprint(String entities, String more) {
        String json = "{\"blueprint\":{\"item\":\"blueprint\",\"version\":562949958402048,\"entities\":[" + entities + "]" + more + "}}";
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DeflaterOutputStream out = new DeflaterOutputStream(bytes)) {
            out.write(json.getBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return "0" + Base64.getEncoder().encodeToString(bytes.toByteArray());
    }

    public static String entity(int number, String name, double x, double y) {
        return "{\"entity_number\":%d,\"name\":\"%s\",\"position\":{\"x\":%s,\"y\":%s}}".formatted(number, name, x, y);
    }

    public static JsonNode decode(String text) {
        try (InflaterInputStream in = new InflaterInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(text.substring(1))))) {
            return JSON.readTree(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Where the game puts everything when the player clicks near the middle of the map. */
    public static List<String> places(JsonNode page) {
        JsonNode corner = page.path("position-relative-to-grid");
        List<String> places = new ArrayList<>();
        for (String kind : List.of("entities", "tiles")) {
            page.path(kind).forEach(e -> places.add(e.path("name").asText() + " " + (corner.path("x").asDouble() + e.path("position").path("x").asDouble())
                    + " " + (corner.path("y").asDouble() + e.path("position").path("y").asDouble())));
        }
        return places;
    }

    @Test
    void rejectsUnsupportedExchangeVersion() {
        String text = blueprint(entity(1, "steel-chest", 0.5, 0.5), "");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> BlueprintText.read("1" + text.substring(1), 0, 0))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void keepsWhatItDoesNotKnow() {
        String chest = "{\"entity_number\":4,\"name\":\"steel-chest\",\"position\":{\"x\":1.5,\"y\":1.5},\"bar\":7,\"from-a-mod\":{\"a\":[1]}}";
        Written written = BlueprintText.write(List.of(BlueprintText.read(blueprint(chest, ""), 0, 0)), List.of(), "Baza", "", false);
        JsonNode node = decode(written.whole()).path("blueprint").path("entities").get(0);
        assertThat(node.path("bar").asInt()).isEqualTo(7);
        assertThat(node.path("from-a-mod").toString()).isEqualTo("{\"a\":[1]}");
        assertThat(written.book()).isNull();
    }

    @Test
    void joinsPiecesUnderNewNumbers() {
        String pair = entity(1, "small-lamp", 0.5, 0.5) + "," + entity(2, "small-lamp", 3.5, 0.5);
        BlueprintText piece = BlueprintText.read(blueprint(pair, ",\"wires\":[[1,1,2,1]]"), 10, 20);
        JsonNode page = decode(BlueprintText.write(List.of(piece, piece.at(100, 20)), List.of(new Tile("concrete", 50, 20)), "x", "", true).whole()).path("blueprint");
        assertThat(places(page)).containsExactly("small-lamp 10.5 20.5", "small-lamp 13.5 20.5", "small-lamp 100.5 20.5", "small-lamp 103.5 20.5", "concrete 50.0 20.0");
        assertThat(page.path("wires").toString()).isEqualTo("[[1,1,2,1],[3,1,4,1]]");
        assertThat(page.path("absolute-snapping").asBoolean()).isTrue();
    }

    @Test
    void renumbersConnectionsFromBefore2() {
        String pole = "{\"entity_number\":%d,\"name\":\"small-electric-pole\",\"position\":{\"x\":%s,\"y\":0.5},\"neighbours\":[%d],"
                + "\"connections\":{\"1\":{\"red\":[{\"entity_id\":%d}]}}}";
        BlueprintText piece = BlueprintText.read(blueprint(pole.formatted(1, "0.5", 2, 2) + "," + pole.formatted(2, "300.5", 1, 1), ""), 0, 0);
        Written written = BlueprintText.write(List.of(piece, piece.at(0, 10)), List.of(), "x", "", false);
        JsonNode third = decode(written.whole()).path("blueprint").path("entities").get(2);
        assertThat(third.path("neighbours").toString()).isEqualTo("[4]");
        assertThat(third.at("/connections/1/red/0/entity_id").asInt()).isEqualTo(4);
        // The other end is in the other square.
        JsonNode cut = decode(written.book()).at("/blueprint_book/blueprints/0/blueprint/entities/0");
        assertThat(cut.path("neighbours")).isEmpty();
        assertThat(cut.at("/connections/1/red")).isEmpty();
    }

    @Test
    void cutsLargeBlueprintsIntoSquaresThatStayInPlace() {
        String corners = entity(1, "small-lamp", 0.5, 0.5) + "," + entity(2, "small-lamp", 250.5, 0.5) + "," + entity(3, "small-lamp", 0.5, 250.5);
        BlueprintText piece = BlueprintText.read(blueprint(corners, ",\"wires\":[[1,1,2,1],[1,5,3,5]]"), -400, 33);
        Written written = BlueprintText.write(List.of(piece), List.of(), "x", "", true);
        assertThat(written.parts()).containsExactly(new Part(0, 0), new Part(1, 0), new Part(0, 1));
        assertThat(written.cutWires()).as("copper wires come back by themselves").isEqualTo(1);
        List<String> places = new ArrayList<>();
        decode(written.book()).at("/blueprint_book/blueprints").forEach(p -> places.addAll(places(p.path("blueprint"))));
        assertThat(places).containsExactly("small-lamp -399.5 33.5", "small-lamp -149.5 33.5", "small-lamp -399.5 283.5");
    }

    @Test
    void movesOnlyByEvenNumbersBecauseOfRails() {
        BlueprintText piece = BlueprintText.read(blueprint(entity(1, "straight-rail", 7, 9), ""), 0, 0);
        JsonNode corner = decode(BlueprintText.write(List.of(piece), List.of(), "x", "", true).whole()).at("/blueprint/position-relative-to-grid");
        assertThat(corner.path("x").asInt() % 2).isZero();
        assertThat(corner.path("y").asInt() % 2).isZero();
    }

    @Test
    void measuresAndLeavesOut() {
        BlueprintText piece = BlueprintText.read(blueprint(entity(1, "small-lamp", 0.5, 0.5) + "," + entity(2, "car", 9.2, -3.7), ""), 100, 0);
        assertThat(piece.bounds()).isEqualTo(new Bounds(100, -4, 110, 1));
        BlueprintText parked = piece.without(Set.of("car"));
        assertThat(parked.entities()).isEqualTo(1);
        assertThat(parked.bounds()).isEqualTo(new Bounds(100, 0, 101, 1));
        assertThat(piece.entities()).isEqualTo(2);
    }

    @Test
    void refusesBrokenText() {
        for (String text : List.of("0", "hello", blueprint("", "").substring(0, 30), "0" + Base64.getEncoder().encodeToString(new byte[40]))) {
            assertThatThrownBy(() -> BlueprintText.read(text, 0, 0)).isInstanceOf(InvalidRequestException.class);
        }
    }
}
