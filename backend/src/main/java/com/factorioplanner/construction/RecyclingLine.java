package com.factorioplanner.construction;

import com.factorioplanner.calculation.CalculationResult.Amount;
import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Omission;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.PlacedEntity.MachineWork;
import com.factorioplanner.construction.PlacedEntity.SplitterPriority;
import com.factorioplanner.factory.LayoutAnalysis;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.production.MachinePerformanceCalculator;
import com.factorioplanner.production.ProductionPlan;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** A row of south-facing recyclers. Their mixed belt runs east across all the sorting stages. */
final class RecyclingLine {
    private final GameDataset dataset;
    private final ProductionPlan plan;
    private final QualitySorting sorting;
    private final Belt belt;
    private final int copies;
    private final List<PlacedEntity> consumers = new ArrayList<>();
    private final List<Port> open = new ArrayList<>();
    private final List<Link> links = new ArrayList<>();
    private BuildingSite site;

    private record Link(Port source, Port destination) {}

    RecyclingLine(GameDataset dataset, ProductionPlan plan, Pole pole, Belt belt, int copies) {
        this.dataset = dataset;
        this.plan = plan;
        this.sorting = new QualitySorting(dataset, pole);
        this.belt = belt;
        this.copies = copies;
    }

    static boolean supported(Omission o) {
        return o.reason() == ConstructedFactory.Reason.NEEDS_SORTING && o.machineId().equals("recycler");
    }

    /** One full input belt and one side of the common ejection belt per copy. */
    static int requiredCopies(LayoutAnalysis.NodeState state, Belt belt) {
        double demand = state.inputs().stream().mapToDouble(Amount::perSecond).sum();
        double returns = state.outputs().stream().mapToDouble(Amount::perSecond).sum();
        return Math.max(1, (int) Math.ceil(Math.max(demand, 2 * returns) / belt.itemsPerSecond() - 1e-8));
    }

    /** Work on a copy. An incomplete route must leave the original ports and the separate page intact. */
    CompactBuilder.Result attach(CompactBuilder.Result factory, Omission group, LayoutAnalysis.NodeState state,
                                 List<String> warnings) {
        var recipe = dataset.recipe(group.recipeId());
        if (state.setup() == null || state.inputs().size() != 1 || state.outputs().isEmpty()
                || recipe.ingredients().size() != 1 || recipe.products().stream().anyMatch(p -> !dataset.item(p.item()).isSolid())
                || belt.splitterId() == null || belt.undergroundId() == null || belt.undergroundDistance() < 3) return null;
        Amount input = state.inputs().getFirst();
        if (!input.itemId().equals(recipe.ingredients().getFirst().item()) || input.perSecond() <= 0
                || requiredCopies(state, belt) > copies) return null;
        int count = Math.ceilDiv(group.count(), copies);
        if (count > 1000) return null;
        boolean quality = new MachinePerformanceCalculator(dataset).calculate(recipe, state.setup(), plan.researchLevels()).qualityChance() > 0;
        var tiers = dataset.content().qualities().stream().filter(q -> quality && q.level() > 0).toList();
        Area bound = Area.around(factory.site().entities());
        int y = bound.y() - 12;
        int branches = (int) state.outputs().stream().filter(o -> factory.ports().stream()
                .anyMatch(p -> p.isInput() && p.itemId().equals(o.itemId()))).count();
        int x = bound.x() - 4 - 3 * count - 2 * branches - (2 + 2 * tiers.size()) * state.outputs().size();
        site = factory.site().copy();
        open.addAll(factory.ports());
        int start = x;
        site.beltTile(belt, new Tile(x, y - 7), Direction.SOUTH);
        Port inlet = new Port(input.itemId(), true, input.perSecond() / copies, x, y - 7, Edge.NORTH);
        open.add(inlet);
        for (int i = 0; i < count; i++, x += 3) {
            for (int j = 0; j < 3; j++) {
                site.beltTile(belt, new Tile(x + j, y - 6), Direction.EAST);
                site.beltTile(belt, new Tile(x + j, y), Direction.EAST);
            }
            var machine = new PlacedEntity("recycler", x + 1, y - 4, 2, 4, Direction.SOUTH,
                    new MachineWork(group.recipeId(), true, state.setup()));
            var arm = PlacedEntity.small("bulk-inserter", new Tile(x + 1, y - 5), Direction.NORTH, PlacedEntity.PLAIN);
            site.add(machine);
            site.add(arm);
            consumers.add(machine);
            consumers.add(arm);
        }
        // Keep the last ejection off the splitter itself.
        site.beltTile(belt, new Tile(x++, y), Direction.EAST);
        for (int i = 0; i < state.outputs().size(); i++) {
            Amount output = state.outputs().get(i);
            boolean more = i + 1 < state.outputs().size();
            String item = output.itemId();
            for (var tier : tiers) {
                sorting.branch(site, belt, new Tile(x, y), Direction.EAST, 1, item, tier, consumers);
                x += 2;
            }
            Port target = factory.ports().stream().filter(p -> p.isInput() && p.itemId().equals(item))
                    .min(Comparator.comparingInt(Port::x)).orElse(null);
            double available = output.perSecond() / copies;
            site.prioritySplitter(belt, new Tile(x, y), new Tile(x, y - 1), Direction.EAST,
                    new SplitterPriority(null, "left", item, "normal"));
            if (more) site.beltTile(belt, new Tile(x + 1, y), Direction.EAST);
            site.beltTile(belt, new Tile(x + 1, y - 1), Direction.NORTH);
            if (target != null) {
                // Prefer the factory. The other outlet must remain accessible when the factory backs up.
                site.splitter(belt, new Tile(x + 1, y - 2), Direction.NORTH, "right");
                site.beltTile(belt, new Tile(x + 2, y - 3), Direction.EAST);
                site.beltTile(belt, new Tile(x + 3, y - 3), Direction.SOUTH);
                site.undergroundBelt(belt, new Tile(x + 3, y - 2), new Tile(x + 3, y + 1));
                if (more) {
                    site.beltTile(belt, new Tile(x + 2, y), Direction.EAST);
                    site.beltTile(belt, new Tile(x + 3, y), Direction.EAST);
                }
                Port source = new Port(item, false, available, x + 3, y + 1, Edge.SOUTH);
                links.add(new Link(source, target));
                open.add(source);
            } else {
                site.beltTile(belt, new Tile(x + 1, y - 2), Direction.NORTH);
            }
            site.beltTile(belt, new Tile(x + 1, y - 3), Direction.NORTH);
            bufferOverflow(x, y - 4);
            open.add(new Port(item, false, Math.max(0, available - (target == null ? 0 : target.perSecond())),
                    x + 1, y - 9, Edge.NORTH));
            x += target == null ? 2 : 4;
        }
        Area row = new Area(start, y - 9, x - start, 13);
        PlantBelts router = new PlantBelts(site, List.of(bound, row), open);
        Port supply = factory.ports().stream().filter(p -> !p.isInput() && p.itemId().equals(input.itemId())).findFirst().orElse(null);
        if (supply != null) links.add(new Link(supply, inlet));
        for (Link link : links) {
            Port from = link.source(), to = link.destination();
            Port end = to;
            if (from.perSecond() + 1e-6 < to.perSecond()) {
                List<Port> pair = router.mergeInputs(to, belt);
                if (pair.isEmpty()) return null;
                end = pair.getFirst();
                Port extra = pair.getLast();
                open.add(new Port(extra.itemId(), true, to.perSecond() - from.perSecond(), extra.x(), extra.y(), extra.edge()));
            }
            if (!router.connect(from, end, belt)) return null;
            open.remove(from);
            open.remove(to);
        }
        if (!sorting.power(site, open, consumers)) return null;
        if (!tiers.isEmpty()) warnings.add("Wyższe jakości z recyklingu trafiają do osobnych skrzyń. Zapewnij ich odbiór.");
        warnings.add("Recykling: " + count + " maszyn. Nadwyżki trafiają do skrzyń, gdy taśmy wyjściowe są zajęte. Gdy odbiór ruszy, zapasy wracają na taśmę. Pełne skrzynie mogą zatrzymać recykling.");
        return new CompactBuilder.Result(site, List.copyOf(open), factory.stations(), factory.scarce());
    }

    /** The east lane leads to the exported port. Only a backed-up port should fill the chest. */
    private void bufferOverflow(int x, int y) {
        site.splitter(belt, new Tile(x, y), Direction.NORTH, "right");
        // Keep space for power poles between the two rows of inserters.
        site.undergroundBelt(belt, new Tile(x + 1, y - 1), new Tile(x + 1, y - 4));
        site.beltTile(belt, new Tile(x + 1, y - 5), Direction.NORTH);
        site.beltTile(belt, new Tile(x, y - 1), Direction.NORTH);
        var arm = PlacedEntity.small("bulk-inserter", new Tile(x, y - 2), Direction.SOUTH, PlacedEntity.PLAIN);
        site.add(arm);
        consumers.add(arm);
        site.add("passive-provider-chest", new Tile(x, y - 3), Direction.NORTH, PlacedEntity.PLAIN);
        // Rejoin downstream of the splitter so stored items can never loop back into the chest.
        var unload = PlacedEntity.small("bulk-inserter", new Tile(x, y - 4), Direction.SOUTH, PlacedEntity.PLAIN);
        site.add(unload);
        consumers.add(unload);
        site.beltTile(belt, new Tile(x, y - 5), Direction.EAST);
    }
}
