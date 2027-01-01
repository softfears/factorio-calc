package com.factorioplanner.construction;

import com.factorioplanner.construction.CompactBuilder.Result;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.LayoutNode;
import com.factorioplanner.factory.LayoutEdge;
import com.factorioplanner.factory.NodeType;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.logistics.LogisticsCalculator;
import com.factorioplanner.power.NuclearRecycling;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.RecipeSelector;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.stream.Collectors;

/** The fuel cycle is built and routed on its own site, before it is put beside the factory.
 * Neither a factory bus nor a city block can carry the plant's uranium or spent fuel. */
final class NuclearDistrict {
    private static final int GAP = 18;
    private static final Set<String> RECIPES = Set.of("uranium-processing", "kovarex-enrichment-process",
            NuclearRecycling.FUEL, NuclearRecycling.REPROCESS, "mine:uranium-ore");
    private final GameDataset dataset;
    private final ProductionPlan plan;
    private final Pole pole;
    private final RowDesigner designer;
    private final int pipeReach;
    private final Belt belt;

    NuclearDistrict(GameDataset dataset, ProductionPlan plan, Pole pole, RowDesigner designer, int pipeReach) {
        this.dataset = dataset;
        this.plan = plan;
        this.pole = pole;
        this.designer = designer;
        this.pipeReach = pipeReach;
        this.belt = new LogisticsCalculator(dataset, plan.logistics()).defaultBelt();
    }

    static Set<String> nodes(FactoryLayout layout) {
        Set<String> own = layout.nodes().stream().filter(n -> n.type() == NodeType.MACHINES && n.recipeId() != null && RECIPES.contains(n.recipeId()))
                .map(LayoutNode::id).collect(Collectors.toCollection(HashSet::new));
        // Include exclusive upstream suppliers (especially acid for uranium mining). A shared
        // smelter or refinery stays in the main factory; a bus is exclusive only if all its users are.
        Map<String, List<LayoutEdge>> outgoing = layout.edges().stream().collect(Collectors.groupingBy(LayoutEdge::source));
        boolean changed;
        do {
            changed = false;
            for (LayoutNode node : layout.nodes()) {
                if (own.contains(node.id()) || (node.type() != NodeType.MACHINES && node.type() != NodeType.BUS)) continue;
                List<LayoutEdge> uses = outgoing.getOrDefault(node.id(), List.of());
                if (!uses.isEmpty() && uses.stream().allMatch(e -> own.contains(e.target()))) changed |= own.add(node.id());
            }
        } while (changed);
        return own;
    }

    /**
     * A small local smelter prevents the fuel cycle from depending on a belt carrying plates
     * across the main factory. Reuse the player's chosen iron smelting process and belt tier.
     * With imported plates or a partial export, retain the explicit plate inlet.
     */
    static BuildTask localIron(GameDataset dataset, ProductionPlan plan, FactoryLayout layout, Set<String> own,
                               BuildTask fuel, BuildTask main, BuildTask furnaces) {
        if (fuel == null || plan.importedItems().contains("iron-plate")) return fuel;
        RowTask template = java.util.stream.Stream.concat(main.tasks().values().stream(),
                        furnaces == null ? java.util.stream.Stream.empty() : furnaces.tasks().values().stream())
                .filter(t -> t.machine().categories().contains("smelting") && t.outputs().keySet().equals(Set.of("iron-plate"))
                        && t.fluids().isEmpty() && t.inputs().containsKey("iron-ore")
                        && suppliesDistrict(layout, t.nodeId(), own, "iron-plate"))
                .findFirst().orElse(null);
        if (template == null) return fuel;
        Map<String, RowTask> tasks = new LinkedHashMap<>(fuel.tasks());
        List<ItemNet> nets = new ArrayList<>();
        int count = 0;
        for (ItemNet net : fuel.nets()) {
            if (!net.item.equals("iron-plate") || !net.isSupplied || !net.producers.isEmpty() || net.supply <= 1e-9) {
                nets.add(net);
                continue;
            }
            String id = "nuclear-local-iron/" + count++;
            while (tasks.containsKey(id) || main.tasks().containsKey(id)) id += "-";
            double needed = net.supply;
            double rate = template.fullRate(net.item, true);
            int machines = Math.max(1, (int) Math.ceil(needed / rate - 1e-9));
            RowTask smelter = RowTask.create(id, template.process(), machines, Math.min(1, needed / (rate * machines)), dataset);
            if (!RowDesigner.isPossible(smelter)) {
                nets.add(net);
                continue;
            }
            ItemNet plates = net.copy();
            plates.producers.add(id);
            plates.isSupplied = false;
            plates.supply = 0;
            plates.isOre = false;
            smelter.belts().put(plates.item, plates.belt);
            nets.add(plates);
            for (String item : smelter.inputs().keySet()) {
                ItemNet input = new ItemNet(item);
                input.consumers.add(id);
                input.isSupplied = true;
                input.isOre = item.equals("iron-ore") || item.equals("coal");
                input.supply = PlanReader.rate(smelter, item, false);
                input.belt = template.belts().get(item);
                smelter.belts().put(item, input.belt);
                nets.add(input);
            }
            tasks.put(id, smelter);
            // The main smelter no longer has to deliver this share to the power district.
            // Keep its rounded-up machine count, but remove the work and the redundant outlet.
            BuildTask source = main.tasks().containsKey(template.nodeId()) ? main : furnaces;
            if (plan.targets().stream().noneMatch(t -> t.itemId().equals("iron-plate"))) {
                releaseProduct(source, template.nodeId(), "iron-plate", needed);
            }
        }
        return count == 0 ? fuel : new BuildTask(tasks, nets, fuel.laboratories(), fuel.omissions(), fuel.copies());
    }

    /** Local sulfur production avoids exporting a few units of sulfur at the far end of
     * the main bus just to feed the uranium mine's acid plant at the opposite end.
     * Only move an actual cross-district delivery, never a requested sulfur product.
     * The district receives the local chemical plant's process fluids directly. */
    static BuildTask localSulfur(GameDataset dataset, ProductionPlan plan, FactoryLayout layout, Set<String> own,
                                 BuildTask fuel, BuildTask main) {
        final String sulfur = "sulfur";
        if (fuel == null || plan.importedItems().contains(sulfur)
                || plan.targets().stream().anyMatch(t -> t.itemId().equals(sulfur))) return fuel;
        RowTask template = main.tasks().values().stream()
                .filter(t -> t.process().production().keySet().equals(Set.of(sulfur))
                        && t.process().consumption().keySet().equals(Set.of("water", "petroleum-gas"))
                        && suppliesDistrict(layout, t.nodeId(), own, sulfur))
                .findFirst().orElse(null);
        if (template == null || template.fullRate(sulfur, true) <= 0) return fuel;
        Map<String, RowTask> tasks = new LinkedHashMap<>(fuel.tasks());
        List<ItemNet> nets = new ArrayList<>(fuel.nets().stream().map(ItemNet::copy).toList());
        int count = 0;
        for (ItemNet net : List.copyOf(nets)) {
            if (!net.item.equals(sulfur) || !net.isSupplied || !net.producers.isEmpty() || net.supply <= 1e-9) continue;
            String id = "nuclear-local-sulfur/" + count;
            while (tasks.containsKey(id) || main.tasks().containsKey(id)) id += "-";
            double needed = net.supply;
            double rate = template.fullRate(sulfur, true);
            int machines = Math.max(1, (int) Math.ceil(needed / rate - 1e-9));
            RowTask plant = RowTask.create(id, template.process(), machines, Math.min(1, needed / (rate * machines)), dataset);
            if (!RowDesigner.isPossible(plant) || !releaseProduct(main, template.nodeId(), sulfur, needed)) continue;
            net.producers.add(id);
            net.isSupplied = false;
            net.supply = 0;
            plant.belts().put(sulfur, net.belt);
            for (String item : plant.process().consumption().keySet()) {
                ItemNet input = nets.stream().filter(n -> n.item.equals(item) && n.isSupplied && n.producers.isEmpty())
                        .findFirst().orElse(null);
                if (input == null) {
                    input = new ItemNet(item);
                    input.isSupplied = true;
                    nets.add(input);
                }
                input.consumers.add(id);
                input.supply += PlanReader.rate(plant, item, false);
            }
            tasks.put(id, plant);
            count++;
        }
        return count == 0 ? fuel : new BuildTask(tasks, nets, fuel.laboratories(), fuel.omissions(), fuel.copies());
    }

    /** Follow edges of the shared item through buses, not through unrelated manufacturing recipes. */
    private static boolean suppliesDistrict(FactoryLayout layout, String producer, Set<String> own, String item) {
        Set<String> buses = layout.nodes().stream().filter(n -> n.type() == NodeType.BUS).map(LayoutNode::id).collect(Collectors.toSet());
        Set<String> reached = new HashSet<>(Set.of(producer));
        while (true) {
            Set<String> next = layout.edges().stream().filter(e -> e.itemId().equals(item) && reached.contains(e.source()))
                    .map(LayoutEdge::target).collect(Collectors.toSet());
            if (next.stream().anyMatch(own::contains)) return true;
            if (!reached.addAll(next.stream().filter(buses::contains).toList())) return false;
        }
    }

    private static boolean releaseProduct(BuildTask source, String producer, String item, double amount) {
        RowTask task = source.tasks().get(producer);
        ItemNet delivery = source.nets().stream().filter(n -> n.item.equals(item) && n.producers.contains(producer)
                && n.isDelivered && n.delivery + 1e-6 >= amount).findFirst().orElse(null);
        double made = PlanReader.rate(task, item, true);
        if (delivery == null || made <= amount) return false; // do not touch an unrelated or exclusive output
        delivery.delivery = Math.max(0, delivery.delivery - amount);
        delivery.isDelivered = delivery.delivery > 1e-9;
        RowTask lighter = task.part(producer, task.machines(), task.utilization() * (made - amount) / made);
        source.tasks().put(producer, lighter);
        for (ItemNet input : source.nets()) {
            if (input.isSupplied && input.consumers.contains(producer)) {
                input.supply = Math.max(0, input.supply - PlanReader.rate(task, input.item, false) + PlanReader.rate(lighter, input.item, false));
            }
        }
        return true;
    }

    Result attach(Result factory, BuildTask fuel, List<String> warnings, boolean leftFrontage) {
        PowerAttachment attachment = new PowerAttachment(dataset, plan, pole, leftFrontage, PowerAttachment.placedWatts(dataset, factory.site().entities()));
        // U-235 from ordinary uranium processing may already cover fuel demand (e.g. a separate U-238 target).
        // Keep the stale-layout check if the calculation really requires enrichment.
        boolean hasCells = fuel.tasks().values().stream().anyMatch(t -> t.process().id().equals(KovarexDistrict.RECIPE));
        boolean enriches = new RecipeSelector(dataset, plan).usesKovarex()
                && (hasCells || attachment.needsRecipe(KovarexDistrict.RECIPE));
        KovarexDistrict kovarex = enriches ? new KovarexDistrict(dataset, fuel, belt, pole) : null;
        Result production = buildFuel(kovarex == null ? fuel : kovarex.remainder(fuel));
        warnings.addAll(new BuildWarnings(dataset, production.stations(),
                kovarex == null ? fuel.nets() : fuel.nets().stream()
                        .filter(n -> !n.item.equals("uranium-235") && !n.item.equals("uranium-238")).toList(), production.scarce()).listSupplies());
        // All uranium routes, including the return from the reactors, are made here.
        Result plant = kovarex == null ? attachment.attach(production, fuel.copies(), warnings)
                : kovarex.attach(production, warnings, attachment, fuel.copies());
        warnings.add("Elektrownia atomowa ma osobny blok produkcji i przerobu paliwa. Doprowadź materiały do oznaczonych wejść tego bloku.");
        if (factory.site().entities().isEmpty()) return plant;

        Area main = Area.around(factory.site().entities());
        Area local = Area.around(plant.site().entities());
        // Try the same side at different alignments. Only ordinary ingredients can cross
        // the border, and only if a real output matches a local input.
        List<Integer> alignments = List.of(main.y() - local.y(), main.bottom() - local.bottom(), main.bottom() - local.y() + GAP);
        Joined best = null;
        for (int dy : alignments.stream().distinct().toList()) {
            Result moved = SectionPacker.moved(plant, main.right() + GAP - local.x(), dy);
            Result both = SectionPacker.merged(List.of(factory, moved));
            List<Port> open = new ArrayList<>(both.ports());
            PlantBelts router = new PlantBelts(both.site(), List.of(main, Area.around(moved.site().entities())), open);
            List<String> missed = new ArrayList<>();
            // The west-facing district has its own frontage for every material, including iron.
            // A shared main-factory output must not turn it into a cross-factory supply line.
            int connected = leftFrontage ? 0 : connectShared(factory.ports(), moved.ports(), router, open, missed);
            Area bounds = Area.around(both.site().entities());
            Joined attempt = new Joined(both, open, missed, connected, (long) bounds.width() * bounds.height());
            if (best == null || attempt.connected() > best.connected()
                    || attempt.connected() == best.connected() && attempt.area() < best.area()) best = attempt;
            if (missed.isEmpty()) break;
        }
        Result both = best.result();
        BuildingSite site = both.site();
        List<Port> open = best.ports();
        warnings.addAll(best.warnings());
        site.reserveRooms();
        site.reserve(open.stream().flatMap(p -> p.wayOut(3)).toList());
        if (!new PowerGrid(site, pole).connect()) {
            throw FactoryBuilder.invalid("Nie udało się połączyć sieci elektrycznej bloku atomowego i fabryki. Wybierz słupy o większym zasięgu.");
        }
        site.releaseReserved();
        // The entire fuel cycle and the solar field are to the right of this corridor.
        if (!dataset.content().gameVersion().startsWith("1.")
                && plant.site().entities().stream().anyMatch(e -> e.name().equals("accumulator"))) {
            site.nuclearPowerBoundary(main.right() + GAP / 2);
        }
        return new Result(site, List.copyOf(open), both.stations(), both.scarce());
    }

    private record Joined(Result result, List<Port> ports, List<String> warnings, int connected, long area) {}

    private Result buildFuel(BuildTask fuel) {
        if (fuel.tasks().isEmpty()) return new Result(new BuildingSite(), List.of(), List.of(), Set.of());
        Result compact = new CompactBuilder(designer, fuel.tasks().values(), fuel.nets(), pole,
                pipeReach, CompactBuilder.NARROWEST, plan.logistics().compactness(), null).build();
        if (compact != null) return compact;
        if (!pole.id().equals("medium-electric-pole")) {
            throw FactoryBuilder.invalid("Nie udało się ułożyć produkcji paliwa z wybranymi słupami. Wybierz średnie słupy.");
        }
        return new RoomyLayout(designer, pole, pipeReach).build(fuel);
    }

    private int connectShared(List<Port> main, List<Port> local, PlantBelts router, List<Port> open, List<String> warnings) {
        int connected = 0;
        Set<String> products = plan.targets().stream().map(t -> t.itemId()).collect(Collectors.toSet());
        for (Port input : local) {
            String item = input.itemId();
            if (!input.isInput() || dataset.item(item).isFluid() || item.contains("uranium") || products.contains(item)) continue;
            List<Port> sources = main.stream().filter(p -> !p.isInput() && p.itemId().equals(item) && open.contains(p))
                    .filter(p -> p.perSecond() + 1e-6 >= input.perSecond())
                    .sorted(Comparator.comparingInt(p -> Math.abs(p.x() - input.x()) + Math.abs(p.y() - input.y()))).toList();
            if (sources.isEmpty()) continue;
            Port source = sources.stream().filter(p -> router.connect(p, input, belt)).findFirst().orElse(null);
            if (source != null) {
                open.remove(source);
                open.remove(input);
                connected++;
            } else {
                warnings.add("Doprowadź " + item + " do osobnego wejścia bloku atomowego; nie udało się połączyć go z fabryką.");
            }
        }
        return connected;
    }
}
