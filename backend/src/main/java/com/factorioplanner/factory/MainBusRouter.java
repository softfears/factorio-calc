package com.factorioplanner.factory;

import com.factorioplanner.calculation.CalculationResult;
import com.factorioplanner.calculation.CalculationResult.Step;
import com.factorioplanner.common.WholeUnits;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.item.Item;
import com.factorioplanner.logistics.ItemTransport;
import com.factorioplanner.logistics.LogisticsCalculator;
import com.factorioplanner.recipe.Recipe;
import com.factorioplanner.recipe.RecipeKind;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Rebuilds direct connections as a main bus. What goes on the bus follows common practice
 * (<a href="https://wiki.factorio.com/Tutorial:Main_bus">wiki: main bus</a>); docs/budowa-fabryk.md gives the reasons.
 *
 * <ul>
 *   <li>Smelted plates, steel included, always start the bus. Ore and fuel go straight to the furnaces, and so do
 *   the plates that steel is made of.</li>
 *   <li>Other items join it when at least two production stages need them.</li>
 *   <li>Items that take more belts than their ingredients, such as copper cable, are made next to each consumer.</li>
 *   <li>Refinery products stay at the refinery, but the solids made from them go on the bus.</li>
 *   <li>Science packs go straight to the laboratories.</li>
 *   <li>Items that spoil never wait on the bus.</li>
 * </ul>
 */
final class MainBusRouter {

    private final GameDataset dataset;
    private final LogisticsCalculator logistics;
    private final SmeltingPart smelting;
    private final Map<String, Double> machinesRequired = new HashMap<>();
    private final Map<String, LayoutNode> nodes = new LinkedHashMap<>();
    /** Stand at the head of the bus, next to the raw materials. */
    private final Set<String> smelters = new HashSet<>();
    private List<ItemStream> streams;

    MainBusRouter(GameDataset dataset, LogisticsCalculator logistics, CalculationResult result,
                  List<LayoutNode> nodes, List<ItemStream> streams) {
        this.dataset = dataset;
        this.logistics = logistics;
        this.smelting = new SmeltingPart(dataset);
        for (Step step : result.steps()) {
            machinesRequired.put(step.recipeId(), step.machinesRequired());
        }
        nodes.forEach(n -> this.nodes.put(n.id(), n));
        this.streams = new ArrayList<>(streams);
    }

    List<LayoutNode> nodes() {
        return List.copyOf(nodes.values());
    }

    List<ItemStream> streams() {
        return List.copyOf(streams);
    }

    void route() {
        Set<String> items = streams.stream().map(ItemStream::itemId).collect(Collectors.toCollection(LinkedHashSet::new));
        // Decided for the untouched chain, before any stream is rerouted.
        nodes.values().stream().filter(this::isSmelter).forEach(n -> smelters.add(n.id()));
        List<String> onBus = items.stream().filter(this::belongsOnBus).toList();
        if (onBus.isEmpty()) {
            return;
        }
        onBus.forEach(this::addBus);
        items.stream().filter(i -> !onBus.contains(i)).forEach(this::makeOnSite);
    }

    // --- what goes on the bus ----------------------------------------------------------------------

    private boolean belongsOnBus(String itemId) {
        Item item = dataset.item(itemId);
        List<LayoutNode> producers = ends(itemId, true);
        List<LayoutNode> consumers = ends(itemId, false).stream().filter(n -> n.type() == NodeType.MACHINES).toList();
        if (consumers.isEmpty() || item.spoilSeconds() != null) {
            return false;
        }
        if (item.isEnergy()) {
            return false;
        }
        // Science packs have belts of their own, which several kinds share.
        if (consumers.stream().allMatch(n -> recipe(n).kind() == RecipeKind.RESEARCH)) {
            return false;
        }
        List<LayoutNode> elsewhere = consumers.stream().filter(n -> !smelters.contains(n.id())).toList();
        if (item.isFluid()) {
            return !elsewhere.isEmpty() && consumers.size() >= 2 && producers.stream().noneMatch(this::isRefinery);
        }
        if (producers.stream().allMatch(this::isRaw)) {
            return elsewhere.size() >= 2 || elsewhere.size() == 1 && consumers.size() > 1;
        }
        if (producers.stream().anyMatch(n -> n.type() == NodeType.SOURCE || smelters.contains(n.id()) || usesRefineryProduct(n))) {
            return !elsewhere.isEmpty();
        }
        return consumers.size() >= 2 && producers.stream().noneMatch(this::isBulky);
    }

    private List<LayoutNode> ends(String itemId, boolean sources) {
        return streams.stream().filter(s -> s.itemId().equals(itemId))
                .map(s -> nodes.get(sources ? s.source() : s.target())).distinct().toList();
    }

    /** Comes out of the ground, on site or delivered. */
    private boolean isRaw(LayoutNode node) {
        return switch (node.type()) {
            case MACHINES -> recipe(node).kind().isExtraction();
            case SOURCE -> dataset.recipesProducing(node.itemId()).stream().anyMatch(r -> r.kind().isExtraction());
            case SINK, BUS -> false;
        };
    }

    /** A furnace, or anything else that turns nothing but raw materials into one solid. */
    private boolean isSmelter(LayoutNode node) {
        if (node.type() != NodeType.MACHINES || isRaw(node)) {
            return false;
        }
        if (smelting.contains(node.recipeId())) {
            return true;
        }
        Recipe recipe = recipe(node);
        List<ItemStream> inputs = streams.stream().filter(s -> s.target().equals(node.id())).toList();
        return recipe.products().size() == 1 && dataset.item(recipe.products().getFirst().item()).isSolid()
                && !inputs.isEmpty() && inputs.stream().allMatch(s -> isRaw(nodes.get(s.source())));
    }

    private boolean isRefinery(LayoutNode node) {
        return node.type() == NodeType.MACHINES
                && recipe(node).products().stream().filter(p -> dataset.item(p.item()).isFluid()).count() > 1;
    }

    private boolean usesRefineryProduct(LayoutNode node) {
        return streams.stream().filter(s -> s.target().equals(node.id()) && dataset.item(s.itemId()).isFluid())
                .anyMatch(s -> ends(s.itemId(), true).stream().anyMatch(this::isRefinery));
    }

    /** Takes more room on belts than what it is made of. */
    private boolean isBulky(LayoutNode node) {
        if (node.type() != NodeType.MACHINES) {
            return false;
        }
        Recipe recipe = recipe(node);
        double in = recipe.ingredients().stream().filter(i -> dataset.item(i.item()).isSolid()).mapToDouble(i -> i.amount()).sum();
        double out = recipe.products().stream().filter(p -> dataset.item(p.item()).isSolid()).mapToDouble(p -> p.amount()).sum();
        return in > 0 && out > in;
    }

    private Recipe recipe(LayoutNode node) {
        return dataset.recipe(node.recipeId());
    }

    // --- rerouting ---------------------------------------------------------------------------------

    private void addBus(String itemId) {
        String bus = "bus/" + itemId;
        Map<String, Double> entering = new LinkedHashMap<>();
        Map<String, Double> leaving = new LinkedHashMap<>();
        List<ItemStream> rest = new ArrayList<>();
        boolean isForSmelters = ends(itemId, true).stream().allMatch(n -> isRaw(n) || smelters.contains(n.id()));
        for (ItemStream stream : streams) {
            if (stream.itemId().equals(itemId) && !(isForSmelters && smelters.contains(stream.target()))) {
                entering.merge(stream.source(), stream.perSecond(), Double::sum);
                leaving.merge(stream.target(), stream.perSecond(), Double::sum);
            } else {
                rest.add(stream);
            }
        }
        entering.forEach((source, rate) -> rest.add(new ItemStream(source, bus, itemId, rate)));
        leaving.forEach((target, rate) -> rest.add(new ItemStream(bus, target, itemId, rate)));
        streams = rest;
        double total = leaving.values().stream().mapToDouble(Double::doubleValue).sum();
        ItemTransport transport = logistics.transport(dataset.item(itemId), total);
        nodes.put(bus, LayoutNode.bus(bus, itemId, transport.beltId(), Math.max(1, transport.built())));
    }

    /** Gives every consumer of a bulky item its own machines, so that the item never travels between blocks. */
    private void makeOnSite(String itemId) {
        List<LayoutNode> producers = ends(itemId, true);
        List<ItemStream> uses = streams.stream().filter(s -> s.itemId().equals(itemId)).toList();
        if (uses.size() < 2 || producers.size() != 1 || !isBulky(producers.getFirst())) {
            return;
        }
        LayoutNode producer = producers.getFirst();
        double required = machinesRequired.getOrDefault(producer.recipeId(), 0.0);
        boolean single = new HashSet<>(recipe(producer).products().stream().map(p -> p.item()).toList()).size() == 1;
        if (!single || required <= 0) {
            return;
        }
        double total = uses.stream().mapToDouble(ItemStream::perSecond).sum();
        List<ItemStream> inputs = streams.stream().filter(s -> s.target().equals(producer.id())).toList();
        streams.removeAll(inputs);
        streams.removeAll(uses);
        nodes.remove(producer.id());
        for (int i = 0; i < uses.size(); i++) {
            ItemStream use = uses.get(i);
            double share = use.perSecond() / total;
            String id = producer.id() + "/" + (i + 1);
            nodes.put(id, new LayoutNode(id, NodeType.MACHINES, producer.recipeId(), null,
                    WholeUnits.toBuild(required * share), producer.setup(), null, 0, 0));
            inputs.forEach(input -> streams.add(input.to(id, share)));
            streams.add(use.from(id));
        }
    }
}
