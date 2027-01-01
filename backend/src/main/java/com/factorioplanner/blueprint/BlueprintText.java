package com.factorioplanner.blueprint;

import com.factorioplanner.common.InvalidRequestException;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.ToDoubleFunction;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * Blueprints as the game wrote them, moved, joined and cut without losing anything they say: filters, circuits, names
 * of stations and whatever this application does not know.
 */
public final class BlueprintText {

    /** Side of a square that fits into what one radar lights up; the same as in exported factories. */
    public static final int SQUARE = BlueprintCut.SIZE;
    /**
     * Side of the grid that holds a blueprint at one place of the map. The place is in the middle of its cell, so the
     * player may point anywhere within half of it.
     */
    private static final int GRID = 20_000;
    private static final int MAXIMUM_JSON_BYTES = 256 * 1024 * 1024;
    /** Connection points of wires below this one are for circuits. */
    private static final int COPPER = 5;
    /** Most entities, and most tiles from one end to the other. */
    private static final int SMALL_CIRCUIT = 50;
    private static final String COUPLINGS = "stock_connections";
    private static final List<String> COUPLED = List.of("stock", "front", "back");
    private static final String SCHEDULES = "schedules";
    private static final String LOCOMOTIVES = "locomotives";
    private static final Comparator<Part> IN_ORDER = Comparator.comparingInt(Part::row).thenComparingInt(Part::column);
    /** Entity numbers of circuit connections before 2.0. */
    private static final String NUMBER = "entity_id";

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    static {
        // The text of a very large base is a single value.
        JSON.getFactory().setStreamReadConstraints(StreamReadConstraints.builder().maxStringLength(MAXIMUM_JSON_BYTES).build());
    }

    private final JsonNode content;
    private final double x;
    private final double y;

    /** Tiles covered by the middles of entities, rounded outwards. */
    public record Bounds(int left, int top, int right, int bottom) {
    }

    /** One tile that covers the ground. */
    public record Tile(String name, int x, int y) {
    }

    /** @param column counted from 0, like the row */
    public record Part(int column, int row) {
    }

    /**
     * @param whole everything in one blueprint
     * @param book  the same in squares; {@code null} when it fits in one
     * @param cutWires circuit wires between squares, which the player has to connect again
     */
    public record Written(String whole, String book, List<Part> parts, int cutWires) {
    }

    private BlueprintText(JsonNode content, double x, double y) {
        this.content = content;
        this.x = x;
        this.y = y;
    }

    /** Reads a single blueprint. Its positions plus {@code x} and {@code y} are places on the map. */
    public static BlueprintText read(String text, double x, double y) {
        JsonNode content;
        String encoded = text.strip();
        if (!encoded.startsWith("0")) throw invalid();
        try (InflaterInputStream in = new InflaterInputStream(new ByteArrayInputStream(Base64.getMimeDecoder().decode(encoded.substring(1))))) {
            byte[] json = in.readNBytes(MAXIMUM_JSON_BYTES + 1);
            if (json.length > MAXIMUM_JSON_BYTES) {
                throw new InvalidRequestException("Blueprint zapisu gry jest zbyt duży.", List.of());
            }
            JsonNode root = JSON.readTree(json);
            if (root == null) throw invalid();
            content = root.path("blueprint");
        } catch (IOException | IllegalArgumentException | StringIndexOutOfBoundsException e) {
            throw invalid();
        }
        if (!content.isObject()) {
            throw invalid();
        }
        return new BlueprintText(content, x, y);
    }

    private static InvalidRequestException invalid() {
        return new InvalidRequestException("Tekst blueprintu jest uszkodzony albo skopiowany tylko częściowo.", List.of());
    }

    /** The same blueprint somewhere else. */
    public BlueprintText at(double newX, double newY) {
        return new BlueprintText(content, newX, newY);
    }

    /** The same blueprint without entities of these names. */
    public BlueprintText without(Collection<String> names) {
        if (names.isEmpty()) {
            return this;
        }
        ObjectNode copy = ((ObjectNode) content).objectNode();
        copy.setAll((ObjectNode) content);
        ArrayNode kept = copy.putArray("entities");
        content.path("entities").forEach(entity -> {
            if (!names.contains(entity.path("name").asText())) {
                kept.add(entity);
            }
        });
        return new BlueprintText(copy, x, y);
    }

    public Bounds bounds() {
        double left = Double.MAX_VALUE;
        double top = Double.MAX_VALUE;
        double right = -Double.MAX_VALUE;
        double bottom = -Double.MAX_VALUE;
        for (String list : List.of("entities", "tiles")) {
            for (JsonNode node : content.path(list)) {
                double atX = x + node.path("position").path("x").asDouble();
                double atY = y + node.path("position").path("y").asDouble();
                left = Math.min(left, atX);
                top = Math.min(top, atY);
                right = Math.max(right, atX);
                bottom = Math.max(bottom, atY);
            }
        }
        return left > right ? new Bounds(0, 0, 0, 0)
                : new Bounds((int) Math.floor(left), (int) Math.floor(top), (int) Math.floor(right) + 1, (int) Math.floor(bottom) + 1);
    }

    public int entities() {
        return content.path("entities").size();
    }

    /**
     * Joins blueprints into one.
     *
     * @param pieces  the first one gives its version and icons
     * @param ground  tiles to add, counted like the map
     * @param isFixed whether the game puts it exactly where the pieces are now, wherever the player points nearby
     */
    public static Written write(List<BlueprintText> pieces, List<Tile> ground, String label, String description, boolean isFixed) {
        Collected all = new Collected(pieces, ground);
        String whole = encode(JSON.createObjectNode().set("blueprint", all.page(null, label, description, isFixed)));
        List<Part> parts = all.parts();
        if (parts.size() < 2) {
            return new Written(whole, null, List.of(), 0);
        }
        ObjectNode root = JSON.createObjectNode();
        ObjectNode book = root.putObject("blueprint_book").put("item", "blueprint-book").put("label", label).put("description", description)
                .put("active_index", 0);
        book.set("version", all.first.path("version"));
        if (all.first.path("icons").isArray()) {
            book.set("icons", all.first.get("icons"));
        }
        ArrayNode pages = book.putArray("blueprints");
        for (Part part : parts) {
            String title = (pages.size() + 1) + " z " + parts.size() + (isFixed ? "" : ": " + place(parts, part));
            ObjectNode page = all.page(part, title, description, isFixed);
            number(page.putArray("icons"), pages.size() + 1);
            pages.addObject().put("index", pages.size() - 1).set("blueprint", page);
        }
        return new Written(whole, encode(root), parts, all.cutWires());
    }

    private static String place(List<Part> parts, Part part) {
        int before = parts.indexOf(new Part(part.column() - 1, part.row())) + 1;
        int above = parts.indexOf(new Part(part.column(), part.row() - 1)) + 1;
        return parts.indexOf(part) == 0 ? "zacznij od tej części" : before > 0 ? "wklej na prawo od części " + before
                : above > 0 ? "wklej pod częścią " + above : "rząd " + (part.row() + 1) + ", kolumna " + (part.column() + 1);
    }

    private static void number(ArrayNode icons, int number) {
        String.valueOf(number).chars().limit(4).forEach(c -> icons.addObject().put("index", icons.size())
                .putObject("signal").put("type", "virtual").put("name", "signal-" + (char) c));
    }

    /** Entities of all pieces under common numbers. */
    private static final class Collected {

        private record Placed(ObjectNode node, double x, double y) {
        }

        private final JsonNode first;
        private final Map<Integer, Placed> entities = new LinkedHashMap<>();
        private final List<int[]> wires = new ArrayList<>();
        /** Which vehicles hang together, and what trains do. */
        private final List<ObjectNode> couplings = new ArrayList<>();
        private final List<ObjectNode> schedules = new ArrayList<>();
        private final List<Placed> tiles = new ArrayList<>();
        private final Map<Placed, Part> kept;
        private final int left;
        private final int top;

        Collected(List<BlueprintText> pieces, List<Tile> ground) {
            this.first = pieces.getFirst().content;
            int offset = 0;
            Set<Long> covered = new HashSet<>();
            for (BlueprintText piece : pieces) {
                int highest = 0;
                for (JsonNode node : piece.content.path("entities")) {
                    ObjectNode copy = node.deepCopy();
                    int number = node.path("entity_number").asInt();
                    highest = Math.max(highest, number);
                    shift(copy, offset);
                    entities.put(offset + number, piece.placed(copy));
                }
                for (JsonNode wire : piece.content.path("wires")) {
                    wires.add(new int[]{wire.get(0).asInt() + offset, wire.get(1).asInt(), wire.get(2).asInt() + offset, wire.get(3).asInt()});
                }
                for (JsonNode node : piece.content.path(COUPLINGS)) {
                    ObjectNode copy = node.deepCopy();
                    for (String end : COUPLED) {
                        if (copy.has(end)) {
                            copy.put(end, copy.get(end).asInt() + offset);
                        }
                    }
                    couplings.add(copy);
                }
                for (JsonNode node : piece.content.path(SCHEDULES)) {
                    ObjectNode copy = node.deepCopy();
                    ArrayNode locomotives = copy.putArray(LOCOMOTIVES);
                    for (JsonNode number : node.path(LOCOMOTIVES)) {
                        locomotives.add(number.asInt() + offset);
                    }
                    schedules.add(copy);
                }
                for (JsonNode node : piece.content.path("tiles")) {
                    Placed tile = piece.placed(node.deepCopy());
                    if (covered.add(key(tile.x(), tile.y()))) {
                        tiles.add(tile);
                    }
                }
                offset += highest;
            }
            for (Tile tile : ground) {
                if (covered.add(key(tile.x(), tile.y()))) {
                    tiles.add(new Placed(JSON.createObjectNode().put("name", tile.name()), tile.x(), tile.y()));
                }
            }
            List<Placed> all = new ArrayList<>(entities.values());
            all.addAll(tiles);
            // Rails stand only on every second tile, so blueprints may move by even numbers alone.
            this.left = even(all.stream().mapToDouble(Placed::x).min().orElse(0));
            this.top = even(all.stream().mapToDouble(Placed::y).min().orElse(0));
            this.kept = keptTogether();
        }

        private static long key(double x, double y) {
            return (long) Math.floor(x) << 32 ^ (long) Math.floor(y) & 0xffffffffL;
        }

        private static int even(double value) {
            return Math.floorDiv((int) Math.floor(value) - 2, 2) * 2;
        }

        /** Numbers in connections from before 2.0; those of 2.0 are in one list for the whole blueprint. */
        private static void shift(JsonNode node, int offset) {
            if (offset == 0) {
                return;
            }
            if (node instanceof ObjectNode object) {
                if (object.has(NUMBER)) {
                    object.put(NUMBER, object.get(NUMBER).asInt() + offset);
                }
                if (object.path("neighbours").isArray()) {
                    List<Integer> numbers = new ArrayList<>();
                    object.get("neighbours").forEach(n -> numbers.add(n.asInt() + offset));
                    ArrayNode moved = object.putArray("neighbours");
                    numbers.forEach(moved::add);
                }
            }
            node.forEach(child -> shift(child, offset));
        }

        /**
         * Trains must not be cut in two, and circuit wires between two blueprints are lost, so the entities of one train or
         * one small circuit all go to the last of their squares. Large circuits run through a whole base.
         */
        private Map<Placed, Part> keptTogether() {
            List<Integer> numbers = List.copyOf(entities.keySet());
            Map<Integer, Integer> positions = new HashMap<>();
            numbers.forEach(n -> positions.put(n, positions.size()));
            Links trains = new Links(numbers.size());
            for (ObjectNode coupling : couplings) {
                int[] ends = COUPLED.stream().filter(coupling::has).mapToInt(end -> coupling.get(end).asInt()).filter(positions::containsKey).map(positions::get).toArray();
                IntStream.range(1, ends.length).forEach(i -> trains.join(ends[0], ends[i]));
            }
            Links circuits = new Links(numbers.size());
            wires.stream().filter(w -> w[1] < COPPER && positions.containsKey(w[0]) && positions.containsKey(w[2]))
                    .forEach(w -> circuits.join(positions.get(w[0]), positions.get(w[2])));
            Map<Placed, Part> kept = new IdentityHashMap<>();
            Stream.concat(trains.groups().stream(), circuits.groups().stream().filter(g -> g.size() <= SMALL_CIRCUIT && isNarrow(g.stream().map(i -> entities.get(numbers.get(i))).toList()))).forEach(group -> {
                List<Placed> members = group.stream().map(i -> entities.get(numbers.get(i))).toList();
                Part last = members.stream().map(this::squareOf).max(IN_ORDER).orElseThrow();
                members.stream().filter(m -> !squareOf(m).equals(last)).forEach(m -> kept.put(m, last));
            });
            return kept;
        }

        private static boolean isNarrow(List<Placed> placed) {
            return Stream.<ToDoubleFunction<Placed>>of(Placed::x, Placed::y).map(p -> placed.stream().mapToDouble(p).summaryStatistics())
                    .allMatch(s -> s.getMax() - s.getMin() <= SMALL_CIRCUIT);
        }

        private Part partOf(Placed placed) {
            Part other = kept.get(placed);
            return other != null ? other : squareOf(placed);
        }

        private Part squareOf(Placed placed) {
            return new Part((int) Math.floor((placed.x() - left) / SQUARE), (int) Math.floor((placed.y() - top) / SQUARE));
        }

        List<Part> parts() {
            Set<Part> parts = new HashSet<>();
            entities.values().forEach(e -> parts.add(partOf(e)));
            tiles.forEach(t -> parts.add(partOf(t)));
            return parts.stream().sorted(IN_ORDER).toList();
        }

        /** Copper wires come back by themselves when poles are built, circuit wires do not. */
        int cutWires() {
            return (int) wires.stream().filter(w -> w[1] < COPPER && entities.containsKey(w[0]) && entities.containsKey(w[2])
                    && !partOf(entities.get(w[0])).equals(partOf(entities.get(w[2])))).count();
        }

        /** @param part {@code null} for everything */
        ObjectNode page(Part part, String label, String description, boolean isFixed) {
            ObjectNode page = JSON.createObjectNode().put("item", "blueprint").put("label", label).put("description", description);
            page.set("version", first.path("version"));
            if (part == null && first.path("icons").isArray()) {
                page.set("icons", first.get("icons"));
            }
            int cornerX = left + (part == null ? 0 : part.column() * SQUARE);
            int cornerY = top + (part == null ? 0 : part.row() * SQUARE);
            int shift = isFixed ? GRID / 2 : 0;
            if (isFixed) {
                page.put("absolute-snapping", true).putObject("snap-to-grid").put("x", GRID).put("y", GRID);
                page.putObject("position-relative-to-grid").put("x", cornerX - shift).put("y", cornerY - shift);
            } else if (part != null) {
                page.put("absolute-snapping", true).putObject("snap-to-grid").put("x", SQUARE).put("y", SQUARE);
            }
            Map<Integer, Integer> numbers = new HashMap<>();
            entities.forEach((number, entity) -> {
                if (part == null || part.equals(partOf(entity))) {
                    numbers.put(number, numbers.size() + 1);
                }
            });
            ArrayNode written = page.putArray("entities");
            entities.forEach((number, entity) -> {
                if (numbers.containsKey(number)) {
                    ObjectNode node = entity.node().deepCopy();
                    renumber(node, numbers);
                    node.put("entity_number", numbers.get(number));
                    position(node, entity, cornerX - shift, cornerY - shift);
                    written.add(node);
                }
            });
            List<int[]> kept = wires.stream().filter(w -> numbers.containsKey(w[0]) && numbers.containsKey(w[2])).toList();
            if (!kept.isEmpty()) {
                ArrayNode list = page.putArray("wires");
                kept.forEach(w -> list.addArray().add(numbers.get(w[0])).add(w[1]).add(numbers.get(w[2])).add(w[3]));
            }
            writeTrains(page, numbers);
            List<Placed> floor = tiles.stream().filter(t -> part == null || part.equals(partOf(t))).toList();
            if (!floor.isEmpty()) {
                ArrayNode list = page.putArray("tiles");
                floor.forEach(t -> {
                    ObjectNode node = t.node().deepCopy();
                    position(node, t, cornerX - shift, cornerY - shift);
                    list.add(node);
                });
            }
            return page;
        }

        private void writeTrains(ObjectNode page, Map<Integer, Integer> numbers) {
            ArrayNode coupled = JSON.createArrayNode();
            for (ObjectNode coupling : couplings) {
                if (numbers.containsKey(coupling.path(COUPLED.getFirst()).asInt())) {
                    ObjectNode copy = coupling.deepCopy();
                    for (String end : COUPLED) {
                        Integer number = numbers.get(copy.path(end).asInt());
                        if (number == null) {
                            copy.remove(end);
                        } else {
                            copy.put(end, number);
                        }
                    }
                    coupled.add(copy);
                }
            }
            ArrayNode planned = JSON.createArrayNode();
            for (ObjectNode schedule : schedules) {
                List<Integer> present = new ArrayList<>();
                schedule.path(LOCOMOTIVES).forEach(n -> present.add(numbers.get(n.asInt())));
                present.removeIf(Objects::isNull);
                if (!present.isEmpty()) {
                    ObjectNode copy = schedule.deepCopy();
                    ArrayNode locomotives = copy.putArray(LOCOMOTIVES);
                    present.forEach(locomotives::add);
                    planned.add(copy);
                }
            }
            if (!coupled.isEmpty()) {
                page.set(COUPLINGS, coupled);
            }
            if (!planned.isEmpty()) {
                page.set(SCHEDULES, planned);
            }
        }

        private static void position(ObjectNode node, Placed placed, int cornerX, int cornerY) {
            node.putObject("position").put("x", placed.x() - cornerX).put("y", placed.y() - cornerY);
        }

        /** Leaves out connections to entities of other pages. */
        private static void renumber(JsonNode node, Map<Integer, Integer> numbers) {
            if (node instanceof ArrayNode list) {
                for (int i = list.size() - 1; i >= 0; i--) {
                    if (list.get(i).has(NUMBER) && !numbers.containsKey(list.get(i).get(NUMBER).asInt())) {
                        list.remove(i);
                    }
                }
            }
            if (node instanceof ObjectNode object) {
                if (object.has(NUMBER)) {
                    object.put(NUMBER, numbers.get(object.get(NUMBER).asInt()));
                }
                if (object.path("neighbours").isArray()) {
                    List<Integer> known = new ArrayList<>();
                    object.get("neighbours").forEach(n -> known.add(numbers.get(n.asInt())));
                    ArrayNode kept = object.putArray("neighbours");
                    known.stream().filter(n -> n != null).forEach(kept::add);
                }
            }
            node.forEach(child -> renumber(child, numbers));
        }
    }

    private Collected.Placed placed(ObjectNode node) {
        JsonNode position = node.path("position");
        return new Collected.Placed(node, x + position.path("x").asDouble(), y + position.path("y").asDouble());
    }

    private static String encode(JsonNode root) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
        try (DeflaterOutputStream out = new DeflaterOutputStream(bytes, deflater)) {
            out.write(JSON.writeValueAsBytes(root));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            deflater.end();
        }
        return "0" + new String(Base64.getEncoder().encode(bytes.toByteArray()), StandardCharsets.US_ASCII);
    }
}
