package com.factorioplanner.blueprint;

import com.factorioplanner.construction.ConstructedFactory;
import com.factorioplanner.construction.Direction;
import com.factorioplanner.construction.PlacedEntity;
import com.factorioplanner.construction.PlacedEntity.BeaconWork;
import com.factorioplanner.construction.PlacedEntity.ChestOrder;
import com.factorioplanner.construction.PlacedEntity.InserterFilter;
import com.factorioplanner.construction.PlacedEntity.LaboratoryWork;
import com.factorioplanner.construction.PlacedEntity.MachineWork;
import com.factorioplanner.construction.PlacedEntity.OfferChest;
import com.factorioplanner.construction.PlacedEntity.Plain;
import com.factorioplanner.construction.PlacedEntity.PoleKind;
import com.factorioplanner.construction.PlacedEntity.RobotRequest;
import com.factorioplanner.construction.PlacedEntity.Sign;
import com.factorioplanner.construction.PlacedEntity.SplitterPriority;
import com.factorioplanner.construction.PlacedEntity.StockLimit;
import com.factorioplanner.construction.PlacedEntity.UndergroundEnd;
import com.factorioplanner.production.BeaconSelection;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.production.ModuleSelection;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

/**
 * Writes a factory as the text that the game imports.
 *
 * @see <a href="https://wiki.factorio.com/Blueprint_string_format">Blueprint string format</a>
 */
public final class BlueprintWriter {

    /** Slots for modules in crafting machines, as the game numbers inventories. */
    private static final int MODULE_INVENTORY = 4;
    private static final int LABORATORY_MODULE_INVENTORY = 3;
    private static final int BEACON_MODULE_INVENTORY = 1;
    /** Copper wire of a pole in {@code defines.wire_connector_id}. */
    private static final int COPPER = 5;
    private static final int MOST_ICONS = 4;

    private final ObjectMapper mapper = new ObjectMapper();

    /** A rectangle covered with one kind of tile. */
    record Ground(String tile, int left, int top, int width, int height) {
    }

    /**
     * @param ground      {@code null} to leave the ground as it is
     * @param gameVersion for example 2.1.28; the format changed in 2.0
     * @param icons       items shown on the blueprint, the first four are used
     */
    String write(ConstructedFactory factory, Ground ground, String gameVersion, String label, String description, List<String> icons) {
        long version = version(gameVersion);
        boolean modern = version >>> 48 >= 2;
        ObjectNode root = mapper.createObjectNode();
        ObjectNode blueprint = root.putObject("blueprint");
        blueprint.put("item", "blueprint").put("label", label).put("description", description).put("version", version);
        ArrayNode signals = blueprint.putArray("icons");
        for (int i = 0; i < Math.min(MOST_ICONS, icons.size()); i++) {
            signals.addObject().put("index", i + 1).putObject("signal").put("type", "item").put("name", icons.get(i));
        }

        int[] numbers = new int[factory.entities().size()];
        List<ObjectNode> written = new ArrayList<>();
        ArrayNode entities = blueprint.putArray("entities");
        for (int i = 0; i < numbers.length; i++) {
            PlacedEntity entity = factory.entities().get(i);
            if (!isKnown(entity, modern)) {
                written.add(null);
                continue;
            }
            numbers[i] = entities.size() + 1;
            ObjectNode node = entities.addObject().put("entity_number", numbers[i]).put("name", entity.name());
            node.putObject("position").put("x", entity.centreX()).put("y", entity.centreY());
            if (entity.direction() != Direction.NORTH) {
                node.put("direction", entity.direction().ordinal() * (modern ? 4 : 2));
            }
            writeDetails(node, entity, modern);
            written.add(node);
        }
        if (modern) {
            ArrayNode wires = blueprint.putArray("wires");
            factory.wires().forEach(w -> wires.addArray().add(numbers[w.from()]).add(COPPER).add(numbers[w.to()]).add(COPPER));
        } else {
            factory.wires().forEach(w -> {
                written.get(w.from()).withArray("neighbours").add(numbers[w.to()]);
                written.get(w.to()).withArray("neighbours").add(numbers[w.from()]);
            });
        }
        if (ground != null) {
            writeTiles(blueprint.putArray("tiles"), ground);
        }
        return encode(root);
    }

    private static void writeTiles(ArrayNode tiles, Ground ground) {
        for (int y = ground.top(); y < ground.top() + ground.height(); y++) {
            for (int x = ground.left(); x < ground.left() + ground.width(); x++) {
                tiles.addObject().put("name", ground.tile()).putObject("position").put("x", x).put("y", y);
            }
        }
    }

    /** Entities that the game version has; the others are left out of the blueprint. */
    static List<PlacedEntity> known(ConstructedFactory factory, String gameVersion) {
        boolean modern = version(gameVersion) >>> 48 >= 2;
        return factory.entities().stream().filter(e -> isKnown(e, modern)).toList();
    }

    private static boolean isKnown(PlacedEntity entity, boolean modern) {
        return modern || !(entity.details() instanceof Sign);
    }

    private void writeDetails(ObjectNode node, PlacedEntity entity, boolean modern) {
        switch (entity.details()) {
            case Plain() -> {
            }
            case MachineWork work -> {
                if (!work.choosesItself()) {
                    node.put("recipe", work.recipeId());
                    if (modern) {
                        node.put("recipe_quality", "normal");
                    }
                }
                writeSetup(node, work.setup(), MODULE_INVENTORY, modern);
            }
            case LaboratoryWork(MachineSetup setup) -> writeSetup(node, setup, LABORATORY_MODULE_INVENTORY, modern);
            case PoleKind(String qualityId) -> {
                if (modern && qualityId != null) {
                    node.put("quality", qualityId);
                }
            }
            case UndergroundEnd(boolean isEntrance) -> node.put("type", isEntrance ? "input" : "output");
            case SplitterPriority(String input, String output) -> {
                if (input != null) {
                    node.put("input_priority", input);
                }
                if (output != null) {
                    node.put("output_priority", output);
                }
            }
            case BeaconWork(BeaconSelection beacon) ->
                    writeSetup(node, new MachineSetup(null, beacon.qualityId(), beacon.modules(), null), BEACON_MODULE_INVENTORY, modern);
            case InserterFilter(List<String> itemIds) -> {
                ArrayNode filters = node.putArray("filters");
                for (String itemId : itemIds) {
                    ObjectNode filter = filters.addObject().put("index", filters.size()).put("name", itemId);
                    if (modern) {
                        filter.put("quality", "normal").put("comparator", "=");
                    }
                }
                if (modern) {
                    node.put("use_filters", true);
                }
            }
            case RobotRequest(int constructionRobots, int logisticRobots) -> {
                if (modern) {
                    writeRequests(node, constructionRobots, logisticRobots);
                }
            }
            case ChestOrder order -> writeOrder(node, order, modern);
            case OfferChest(Integer slots) -> {
                if (slots != null) {
                    node.put("bar", slots);
                }
            }
            case StockLimit(String itemId, int count) -> {
                ObjectNode behaviour = node.putObject("control_behavior").put("connect_to_logistic_network", true);
                ObjectNode condition = behaviour.putObject("logistic_condition").put("constant", count).put("comparator", "<");
                condition.putObject("first_signal").put("type", "item").put("name", itemId);
            }
            case Sign sign -> {
                node.put("text", sign.text()).put("always_show", true);
                node.putObject("icon").put("type", sign.isFluid() ? "fluid" : "item").put("name", sign.itemId());
            }
        }
    }

    /** Robots fly to a roboport that asks for them, so the player puts all of them into one. */
    private static void writeRequests(ObjectNode node, int constructionRobots, int logisticRobots) {
        ArrayNode filters = node.putObject("request_filters").putArray("sections").addObject().put("index", 1).putArray("filters");
        filters.addObject().put("index", 1).put("name", ConstructedFactory.CONSTRUCTION_ROBOT).put("quality", "normal").put("comparator", "=")
                .put("count", constructionRobots);
        if (logisticRobots > 0) {
            filters.addObject().put("index", 2).put("name", ConstructedFactory.LOGISTIC_ROBOT).put("quality", "normal").put("comparator", "=")
                    .put("count", logisticRobots);
        }
    }

    private static void writeOrder(ObjectNode node, ChestOrder order, boolean modern) {
        ArrayNode filters;
        if (modern) {
            ObjectNode section = node.putObject("request_filters").putArray("sections").addObject().put("index", 1);
            if (order.group() != null) {
                section.put("group", order.group());
            }
            filters = section.putArray("filters");
        } else {
            filters = node.putArray("request_filters");
        }
        order.items().forEach((itemId, count) -> {
            ObjectNode filter = filters.addObject().put("index", filters.size()).put("name", itemId).put("count", count);
            if (modern) {
                filter.put("quality", "normal").put("comparator", "=");
            }
        });
    }

    private static void writeSetup(ObjectNode node, MachineSetup setup, int inventory, boolean modern) {
        if (modern && setup.qualityId() != null) {
            node.put("quality", setup.qualityId());
        }
        if (setup.modules().isEmpty()) {
            return;
        }
        if (!modern) {
            ObjectNode items = node.putObject("items");
            setup.modules().forEach(m -> items.put(m.moduleId(), m.count()));
            return;
        }
        ArrayNode items = node.putArray("items");
        int slot = 0;
        for (ModuleSelection module : setup.modules()) {
            ObjectNode request = items.addObject();
            ObjectNode id = request.putObject("id").put("name", module.moduleId());
            if (module.qualityId() != null) {
                id.put("quality", module.qualityId());
            }
            ArrayNode places = request.putObject("items").putArray("in_inventory");
            for (int i = 0; i < module.count(); i++) {
                places.addObject().put("inventory", inventory).put("stack", slot++);
            }
        }
    }

    /** Four 16-bit numbers: major, minor, patch and developer version. */
    private static long version(String text) {
        List<Integer> parts = Stream.of(text.split("\\.")).map(Integer::parseInt).toList();
        long version = 0;
        for (int i = 0; i < 4; i++) {
            version = version << 16 | (i < parts.size() ? parts.get(i) : 0);
        }
        return version;
    }

    private String encode(JsonNode root) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
        try (DeflaterOutputStream out = new DeflaterOutputStream(bytes, deflater)) {
            out.write(mapper.writeValueAsBytes(root));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            deflater.end();
        }
        return "0" + Base64.getEncoder().encodeToString(bytes.toByteArray());
    }
}
