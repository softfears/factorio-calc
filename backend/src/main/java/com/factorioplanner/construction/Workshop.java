package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.ConstructedFactory.RobotSupplies;
import com.factorioplanner.construction.ConstructedFactory.SparePart;
import com.factorioplanner.construction.PlacedEntity.ChestOrder;
import com.factorioplanner.construction.PlacedEntity.MachineWork;
import com.factorioplanner.construction.PlacedEntity.OfferChest;
import com.factorioplanner.construction.PlacedEntity.StockLimit;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.machine.Machine;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.recipe.Ingredient;
import com.factorioplanner.recipe.Recipe;
import com.factorioplanner.recipe.RecipeKind;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Machines beside the factory that keep the robots' network in spare parts and ammunition. Every machine has a chest for
 * which robots fetch the ingredients and one from which they take the product. An inserter fills the second only while the
 * network has too little, so nothing is made in excess.
 */
final class Workshop {

    private static final int MACHINE_SIZE = 3;
    /** Ordering chest, inserter, machine, inserter, offering chest. */
    private static final int CELL_WIDTH = MACHINE_SIZE + 4;
    /** Free columns between machines, for walking. */
    private static final int AISLE = 2;
    private static final int GAP = 2;
    /** Ingredients for so many crafts wait in the chest. */
    private static final int CRAFTS_WAITING = 2;
    /** Robots carry several at once, so tiny orders of common items would only waste flights. */
    private static final int SMALLEST_ORDER = 10;

    /** @param stock how many of the product the network keeps */
    private record Cell(Recipe recipe, Machine machine, String product, int stock) {
    }

    private final GameDataset dataset;
    private final BuildingSite site;
    private final Pole pole;
    private final String planetId;
    private final Set<String> offers;
    private final List<String> offered;
    /** Recipes for items that can be made of the offered ones; {@code null} for the others. */
    private final Map<String, Recipe> recipes = new LinkedHashMap<>();

    /** @param offers items that the network has already */
    Workshop(GameDataset dataset, BuildingSite site, Pole pole, String planetId, List<String> offers) {
        this.dataset = dataset;
        this.site = site;
        this.pole = pole;
        this.planetId = planetId;
        this.offered = offers;
        this.offers = new HashSet<>(offers);
    }

    /** @param parts what the network needs before the workshop itself needs parts as well */
    RobotSupplies build(List<SparePart> parts, List<Port> ports) {
        Map<String, Integer> wanted = new LinkedHashMap<>();
        parts.stream().filter(p -> p.qualityId() == null).forEach(p -> wanted.merge(p.itemId(), p.count(), Integer::sum));
        Stream.of(LogisticChests.ordering(dataset), LogisticChests.offering(dataset), DefenceRing.INSERTER, DefenceRing.LOADER)
                .forEach(id -> wanted.merge(id, SpareParts.FEWEST_SMALL_SPARES, Math::max));
        List<Cell> cells = List.of();
        // The machines of the workshop need spare ones too, which may be one more thing to make.
        for (int known = -1; known != wanted.size(); ) {
            known = wanted.size();
            cells = cells(wanted);
            cells.forEach(c -> wanted.putIfAbsent(c.machine().id(), SpareParts.FEWEST_SPARES));
        }
        Set<String> made = cells.stream().map(Cell::product).collect(Collectors.toSet());
        made.addAll(offers);
        List<SparePart> stock = wanted.entrySet().stream().filter(w -> made.contains(w.getKey())).map(w -> new SparePart(w.getKey(), null, w.getValue())).toList();
        return new RobotSupplies(offered, stock, cells.isEmpty() ? null : place(cells, ports));
    }

    // --- what to make ----------------------------------------------------------------------------

    private List<Cell> cells(Map<String, Integer> wanted) {
        Map<String, Integer> stock = new LinkedHashMap<>();
        wanted.forEach((item, count) -> need(item, count, stock));
        return stock.entrySet().stream().map(s -> {
            Recipe recipe = recipes.get(s.getKey());
            return new Cell(recipe, machine(recipe), s.getKey(), s.getValue());
        }).toList();
    }

    private void need(String item, int count, Map<String, Integer> stock) {
        if (offers.contains(item) || !isMakeable(item, new HashSet<>())) {
            return;
        }
        stock.merge(item, count, Math::max);
        recipes.get(item).ingredients().forEach(i -> need(i.item(), order(i), stock));
    }

    private int order(Ingredient ingredient) {
        int amount = (int) Math.ceil(CRAFTS_WAITING * ingredient.amount());
        return offers.contains(ingredient.item()) ? Math.max(SMALLEST_ORDER, amount) : amount;
    }

    /** Whether robots can bring everything for it, also for its ingredients. */
    private boolean isMakeable(String item, Set<String> above) {
        if (offers.contains(item)) {
            return true;
        }
        if (recipes.containsKey(item)) {
            return recipes.get(item) != null;
        }
        if (!above.add(item)) {
            return false;
        }
        Recipe recipe = dataset.findRecipe(Objects.requireNonNullElse(dataset.usualRecipe(item), item)).filter(r -> isSimple(r, item)).orElse(null);
        boolean isMakeable = recipe != null && recipe.ingredients().stream().allMatch(i -> isMakeable(i.item(), above));
        above.remove(item);
        recipes.put(item, isMakeable ? recipe : null);
        return isMakeable;
    }

    private boolean isSimple(Recipe recipe, String item) {
        return recipe.kind() == RecipeKind.CRAFTING && recipe.products().size() == 1 && recipe.produces(item) && !recipe.ingredients().isEmpty()
                && recipe.ingredients().stream().noneMatch(i -> dataset.item(i.item()).isFluid())
                && (recipe.surfaces().isEmpty() || planetId != null && recipe.surfaces().contains(planetId)) && machine(recipe) != null;
    }

    /** One that needs only electricity: the usual one, or else the slowest, which the player has had for longest. */
    private Machine machine(Recipe recipe) {
        List<String> usual = recipe.categories().stream().map(c -> dataset.content().defaults().machines().get(c)).filter(Objects::nonNull).toList();
        return dataset.machinesFor(recipe).stream().filter(m -> m.energy().fuelCategories().isEmpty() && m.size().equals(List.of(MACHINE_SIZE, MACHINE_SIZE)))
                .min(Comparator.comparing((Machine m) -> !usual.contains(m.id())).thenComparingDouble(Machine::speed)).orElse(null);
    }

    // --- where it stands -------------------------------------------------------------------------

    private Area place(List<Cell> cells, List<Port> ports) {
        int rows = Math.min(cells.size(), (int) Math.ceil(Math.sqrt(MACHINE_SIZE * cells.size())));
        int columns = Math.ceilDiv(cells.size(), rows);
        Area field = field(columns * (CELL_WIDTH + AISLE) - AISLE, rows * MACHINE_SIZE, ports);
        List<PlacedEntity> consumers = new ArrayList<>();
        for (int i = 0; i < cells.size(); i++) {
            consumers.addAll(add(cells.get(i), field.x() + i / rows * (CELL_WIDTH + AISLE), field.y() + i % rows * MACHINE_SIZE));
        }
        site.reserve(ports.stream().flatMap(p -> p.wayOut(field.width() + field.height())).toList());
        boolean isPowered = new PowerGrid(site, pole).supply(consumers);
        site.releaseReserved();
        if (!isPowered) {
            throw FactoryBuilder.invalid("Wybrane słupy nie dosięgną warsztatu. Wybierz średnie słupy albo stacje.");
        }
        return field;
    }

    private List<PlacedEntity> add(Cell cell, int left, int top) {
        int row = top + MACHINE_SIZE / 2;
        Map<String, Integer> order = cell.recipe().ingredients().stream().collect(Collectors.toMap(Ingredient::item, this::order, Integer::sum, LinkedHashMap::new));
        site.add(LogisticChests.ordering(dataset), new Tile(left, row), Direction.NORTH, new ChestOrder(order, null));
        List<PlacedEntity> consumers = List.of(
                PlacedEntity.small(DefenceRing.INSERTER, new Tile(left + 1, row), Direction.WEST, PlacedEntity.PLAIN),
                new PlacedEntity(cell.machine().id(), left + 2, top, MACHINE_SIZE, MACHINE_SIZE, Direction.NORTH,
                        new MachineWork(cell.recipe().id(), cell.machine().categories().contains("smelting"), new MachineSetup(null, null, List.of(), null))),
                PlacedEntity.small(DefenceRing.INSERTER, new Tile(left + 2 + MACHINE_SIZE, row), Direction.WEST, new StockLimit(cell.product(), cell.stock())));
        consumers.forEach(site::add);
        site.add(LogisticChests.offering(dataset), new Tile(left + CELL_WIDTH - 1, row), Direction.NORTH, new OfferChest(null));
        return consumers;
    }

    /** Beside the factory, as close to the middle of a side as the belts that the player continues allow. */
    private Area field(int width, int height, List<Port> ports) {
        Area factory = Area.around(site.entities());
        int west = factory.x() - GAP - width;
        int north = factory.y() - GAP - height;
        int east = factory.right() + GAP;
        int south = factory.bottom() + GAP;
        // Last come the corners, where no belt leaves.
        return Stream.concat(
                        Stream.concat(IntStream.rangeClosed(north, south).boxed().flatMap(y -> Stream.of(new Tile(east, y), new Tile(west, y))),
                                IntStream.rangeClosed(west, east).boxed().flatMap(x -> Stream.of(new Tile(x, south), new Tile(x, north)))),
                        Stream.of(new Tile(east, south)))
                .map(t -> new Area(t.x(), t.y(), width, height)).filter(a -> ports.stream().noneMatch(p -> isInTheWay(a, p)))
                .min(Comparator.comparingDouble(a -> Math.hypot(a.x() + a.width() / 2.0 - factory.x() - factory.width() / 2.0,
                        a.y() + a.height() / 2.0 - factory.y() - factory.height() / 2.0))).orElseThrow();
    }

    private static boolean isInTheWay(Area area, Port port) {
        boolean isInColumn = port.x() >= area.x() - GAP && port.x() < area.right() + GAP;
        boolean isInRow = port.y() >= area.y() - GAP && port.y() < area.bottom() + GAP;
        return switch (port.edge()) {
            case NORTH -> isInColumn && area.y() < port.y();
            case SOUTH -> isInColumn && area.bottom() > port.y();
            case WEST -> isInRow && area.x() < port.x();
            case EAST -> isInRow && area.right() > port.x();
        };
    }
}
