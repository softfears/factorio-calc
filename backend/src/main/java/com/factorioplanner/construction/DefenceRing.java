package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.AmmoSupply;
import com.factorioplanner.construction.ConstructedFactory.BuiltDefence;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.PlacedEntity.ChestOrder;
import com.factorioplanner.construction.PlacedEntity.Sign;
import com.factorioplanner.defence.Defence;
import com.factorioplanner.defence.Defence.Kind;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.item.Item;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.production.DefenceSettings;
import com.factorioplanner.production.DefenceSettings.Strength;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Surrounds a finished factory with mines, a wall and turrets. A belt round the factory brings ammunition to the turrets
 * and a pipe brings fuel. In a factory with robots there is no such belt: every turret orders its ammunition from them.
 * Belts and pipes of the factory pass under all of it, and every side has a gate.
 */
final class DefenceRing {

    static final String CHEST = "steel-chest";
    /** Robots bring to it what it asks for. The name changed in Factorio 2.0. */
    private static final List<String> ORDERING_CHESTS = List.of("requester-chest", "logistic-chest-requester");
    static final String INSERTER = "inserter";
    static final String LOADER = "fast-inserter";
    static final String GATE = "gate";

    /** Each side of the belt carries one kind. */
    private static final int KINDS_ON_BELT = 2;
    /** Ammunition with smaller stacks is too dear to fill a whole belt with it, so every turret has a chest. */
    private static final int SMALLEST_STACK_ON_BELT = 100;
    private static final int ITEMS_PER_LANE = 4;
    /** A turret takes about ten pieces itself, so this is a spare filling, without tying up dear ammunition. */
    private static final int LARGEST_ORDER = 20;
    private static final int SMALLEST_ORDER = 5;

    /** How far to its sides a turret hits what stands as close as the mines. */
    private static final int LINE_OF_FIRE = 3;

    private static final int GATE_WIDTH = 4;
    /** With a tile on each side in which underground pipes come up. */
    private static final int PASSAGE_WIDTH = GATE_WIDTH + 2;
    /** A long belt gets more chests, up to what one side of the slowest belt can take. */
    private static final int MOST_LOADERS = 3;
    /** How long the belt may take to fill, in seconds. */
    private static final double FILLING_TIME = 600;
    private static final double TICKS_PER_SECOND = 60;
    /** Pipelines of the game work up to 320 tiles without a pump. */
    private static final int PUMP_SPACING = 200;
    private static final int PUMP_LENGTH = 2;
    private static final Map<Strength, Integer> MINE_SPACING = Map.of(Strength.LIGHT, 4, Strength.NORMAL, 3, Strength.HEAVY, 2);

    /** One tile of a row all the way round. */
    private record Step(RingSide side, int along, Tile tile) {
    }

    /** @param ports where the player connects the factory now */
    record Result(List<Port> ports, BuiltDefence defence, List<String> warnings) {
    }

    private final GameDataset dataset;
    private final DefenceSettings settings;
    private final BuildingSite site;
    private final Pole pole;
    private final Area factory;
    private final List<Defence> turrets;
    private final boolean isFedByRobots;
    /** Empty when robots bring the ammunition. */
    private final List<String> beltAmmo;
    private final RingRows rows;
    private final int depth;
    /** Chests for each kind of ammunition on the belt. */
    private final int loaders;
    private final List<RingSide> sides;
    /** Tiles along each side that turrets keep free. */
    private final Map<RingSide, Set<Integer>> reserved = new HashMap<>();
    /** First tile of the gate on each side that has one. */
    private final Map<RingSide, Integer> gates = new HashMap<>();
    /** Tiles along each side where mines would be shot by the player's own turrets. */
    private final Map<RingSide, Set<Integer>> lineOfFire = new HashMap<>();
    /** Tiles in which a branch leads fuel to a turret. */
    private final Set<Tile> branches = new HashSet<>();
    private final List<PlacedEntity> consumers = new ArrayList<>();

    /** @param isFedByRobots whether robots bring the ammunition; their network has to reach every entity with a {@link ChestOrder} */
    DefenceRing(GameDataset dataset, DefenceSettings settings, BuildingSite site, Pole pole, boolean isFedByRobots) {
        this.dataset = dataset;
        this.settings = settings;
        this.site = site;
        this.pole = pole;
        this.factory = Area.around(site.entities());
        List<Defence> chosen = dataset.content().defences().stream().filter(d -> settings.buildingIds().contains(d.id())).toList();
        this.turrets = chosen.stream().filter(d -> d.kind() == Kind.TURRET).toList();
        this.isFedByRobots = isFedByRobots;
        this.beltAmmo = turrets.stream().filter(t -> !isFedByRobots).map(Defence::ammoId).filter(Objects::nonNull).distinct()
                .filter(ammo -> isCheap(dataset.item(ammo))).limit(KINDS_ON_BELT).toList();
        this.rows = RingRows.of(chosen, isFedByRobots ? turrets.stream().anyMatch(t -> t.ammoId() != null && !isInWall(t)) : !beltAmmo.isEmpty());
        this.depth = rows.end() + (pole.size() > 1 ? pole.size() : 0) + settings.margin();
        Area outer = new Area(factory.x() - depth, factory.y() - depth, factory.width() + 2 * depth, factory.height() + 2 * depth);
        this.sides = List.of(new RingSide(outer, Direction.NORTH), new RingSide(outer, Direction.EAST),
                new RingSide(outer, Direction.SOUTH), new RingSide(outer, Direction.WEST));
        sides.forEach(s -> {
            reserved.put(s, new HashSet<>());
            lineOfFire.put(s, new HashSet<>());
        });
        this.loaders = beltAmmo.isEmpty() ? 0 : Math.clamp((int) Math.ceil(itemsOnBelt()
                / (FILLING_TIME * TICKS_PER_SECOND / dataset.findInserter(LOADER).orElseThrow().cycleTicks())), 1, MOST_LOADERS);
    }

    /** One kind fills one side of the belt. */
    private int itemsOnBelt() {
        return (round(rows.ammo(), sides.getFirst(), rows.ammo()).size() - 1) * ITEMS_PER_LANE;
    }

    /** Where the belt begins: its end, the chests of the first kind, those of the second kind one tile further and a sign. */
    private int loadingWidth() {
        return beltAmmo.isEmpty() ? 0 : loaders + 3;
    }

    private static boolean isCheap(Item ammo) {
        return ammo.stackSize() != null && ammo.stackSize() >= SMALLEST_STACK_ON_BELT;
    }

    Result build(List<Port> ports) {
        int before = site.entities().size();
        Map<Port, PortLine> lines = ports.stream().map(p -> PortLine.of(p, sides.get(p.edge().ordinal()))).filter(l -> l.isClear(site))
                .collect(Collectors.toMap(PortLine::port, Function.identity(), (a, b) -> a, LinkedHashMap::new));
        lines.values().forEach(l -> reserved.get(l.side()).add(l.along()));
        sides.forEach(this::reserveGate);

        List<Port> connected = new ArrayList<>();
        Step loading = beltAmmo.isEmpty() && rows.pipe() == RingRows.NONE ? null : reserveLoading();
        sides.forEach(this::placeTurrets);
        if (!beltAmmo.isEmpty()) {
            layBelt(loading);
        }
        if (rows.pipe() != RingRows.NONE) {
            connected.add(layPipe(loading));
        }
        sides.forEach(this::placeWall);
        sides.forEach(this::placeMines);

        List<Port> blocked = new ArrayList<>();
        for (Port port : ports) {
            Port moved = lines.containsKey(port) ? lines.get(port).build(site, dataset, rows::isSupply) : null;
            if (moved == null) {
                blocked.add(port);
            }
            connected.add(moved == null ? port : moved);
        }
        placePoles();
        return new Result(connected, summary(before), warnings(blocked));
    }

    // --- places that turrets keep free -----------------------------------------------------------

    /** Turrets, gates and chests stay clear of the corners, where belts and pipes turn. */
    private int first() {
        return rows.end();
    }

    private int last(RingSide side) {
        return side.length() - rows.end();
    }

    private boolean isFree(RingSide side, int from, int width) {
        return from >= first() && from + width <= last(side)
                && IntStream.range(from, from + width).noneMatch(reserved.get(side)::contains);
    }

    private void reserve(RingSide side, int from, int width) {
        IntStream.range(from, from + width).forEach(reserved.get(side)::add);
    }

    /** As close to the middle of the side as the belts of the factory allow. */
    private void reserveGate(RingSide side) {
        int middle = (side.length() - PASSAGE_WIDTH) / 2;
        IntStream.range(first(), last(side)).filter(a -> isFree(side, a, PASSAGE_WIDTH)).boxed()
                .min(Comparator.comparingInt(a -> Math.abs(a - middle))).ifPresent(a -> {
                    reserve(side, a, PASSAGE_WIDTH);
                    gates.put(side, a + 1);
                });
    }

    private boolean isGate(RingSide side, int along) {
        Integer gate = gates.get(side);
        return gate != null && along >= gate && along < gate + GATE_WIDTH;
    }

    private Step reserveLoading() {
        int width = loadingWidth() + (rows.pipe() == RingRows.NONE ? 0 : 1);
        for (RingSide side : sides) {
            for (int along = first(); along < last(side); along++) {
                if (isFree(side, along, width)) {
                    reserve(side, along, width);
                    return new Step(side, along, side.tile(along, 0));
                }
            }
        }
        throw FactoryBuilder.invalid("Wokół tej fabryki nie ma miejsca na zasilanie obrony. Zwiększ odstęp między fabryką a obroną.");
    }

    // --- turrets ---------------------------------------------------------------------------------

    private void placeTurrets(RingSide side) {
        Map<Defence, Integer> widths = turrets.stream().collect(Collectors.toMap(Function.identity(), this::widthWithSupply));
        for (TurretRow.Placement placement : TurretRow.fill(turrets, widths, settings.strength().overlap(), first(), last(side),
                a -> !reserved.get(side).contains(a))) {
            Defence turret = placement.turret();
            int along = placement.along();
            // One that would shoot through the wall stands in it, a tile ahead. All others touch the supply row.
            boolean isInWall = isInWall(turret);
            int inner = isInWall ? rows.wall() - 2 + turret.depth() : rows.supply() == RingRows.NONE ? rows.end() - 1 : rows.supply() - 1;
            if (turret.friendlyFire()) {
                IntStream.range(along - LINE_OF_FIRE, along + turret.width() + LINE_OF_FIRE).forEach(lineOfFire.get(side)::add);
            }
            PlacedEntity placed = side.building(turret.id(), along, inner - turret.depth() + 1, turret.width(), turret.depth(), side.outward(),
                    PlacedEntity.PLAIN);
            site.add(placed);
            if (turret.electric()) {
                consumers.add(placed);
            }
            int beside = along + turret.width();
            if (beltAmmo.contains(turret.ammoId())) {
                addInserter(INSERTER, side.tile(along + turret.width() / 2, rows.supply()), side.inward());
            } else if (hasChestBehind(turret)) {
                addInserter(INSERTER, side.tile(along + turret.width() / 2, rows.supply()), side.inward());
                addTurretChest(turret, side.tile(along + turret.width() / 2, rows.ammo()));
            } else if (turret.ammoId() != null) {
                addInserter(INSERTER, side.tile(beside, inner), side.forward());
                addTurretChest(turret, side.tile(beside + 1, inner));
            }
            if (turret.fluidId() != null) {
                branch(side, beside, inner);
            }
        }
    }

    private int widthWithSupply(Defence turret) {
        if (turret.fluidId() != null) {
            return turret.width() + 1;
        }
        return turret.width() + (turret.ammoId() == null || beltAmmo.contains(turret.ammoId()) || hasChestBehind(turret) ? 0 : 2);
    }

    private boolean isInWall(Defence turret) {
        return turret.friendlyFire() && settings.buildingIds().stream().flatMap(id -> dataset.findDefence(id).stream()).anyMatch(d -> d.kind() == Kind.WALL);
    }

    /** Robots reach any row, so the chest leaves the room beside the turret to the next one. In the wall it cannot. */
    private boolean hasChestBehind(Defence turret) {
        return isFedByRobots && turret.ammoId() != null && !isInWall(turret);
    }

    private int orderOf(String ammo) {
        return Math.clamp(Objects.requireNonNullElse(dataset.item(ammo).stackSize(), 1), SMALLEST_ORDER, LARGEST_ORDER);
    }

    private void addTurretChest(Defence turret, Tile tile) {
        if (isFedByRobots) {
            String chest = ORDERING_CHESTS.stream().filter(id -> dataset.findItem(id).isPresent()).findFirst().orElseThrow();
            site.add(chest, tile, Direction.NORTH, new ChestOrder(turret.ammoId(), orderOf(turret.ammoId()), "Amunicja: " + turret.name()));
        } else {
            site.add(CHEST, tile, Direction.NORTH, PlacedEntity.PLAIN);
        }
    }

    /** @param pickup side from which it takes; it puts down on the opposite one */
    private void addInserter(String name, Tile tile, Direction pickup) {
        PlacedEntity inserter = PlacedEntity.small(name, tile, pickup, PlacedEntity.PLAIN);
        site.add(inserter);
        consumers.add(inserter);
    }

    /** Connects a turret, whose openings are on both sides of its inner row, with the pipe round the factory. */
    private void branch(RingSide side, int along, int inner) {
        site.pipe(side.tile(along, inner));
        if (rows.ammo() == RingRows.NONE) {
            site.pipe(side.tile(along, rows.supply()));
        } else {
            site.undergroundPipe(side.tile(along, rows.supply()), side.tile(along, rows.pipe() - 1));
        }
        branches.add(side.tile(along, rows.pipe()));
    }

    // --- ammunition and fuel ---------------------------------------------------------------------

    /** The row at this depth all the way round, clockwise. */
    private List<Step> round(int row, RingSide side, int along) {
        List<Step> steps = new ArrayList<>();
        int start = sides.indexOf(side);
        for (int i = 0; i <= sides.size(); i++) {
            RingSide at = sides.get((start + i) % sides.size());
            // Every side ends where the next one begins.
            int from = i == 0 ? along : row;
            int to = i == sides.size() ? along : at.length() - 1 - row;
            IntStream.range(from, to).forEach(a -> steps.add(new Step(at, a, at.tile(a, row))));
        }
        return steps;
    }

    /** The belt ends just before its beginning. Each inserter fills the side of the belt that is farther from it. */
    private void layBelt(Step loading) {
        Belt belt = dataset.content().belts().stream().min(Comparator.comparingDouble(Belt::itemsPerSecond)).orElseThrow();
        RingSide side = loading.side();
        int start = loading.along() + 1;
        List<Step> steps = round(rows.ammo(), side, start);
        steps.removeLast();
        steps.forEach(s -> site.beltTile(belt, s.tile(), s.side().forward()));

        addChests(side, start, rows.supply(), side.outward(), beltAmmo.getFirst());
        if (beltAmmo.size() > 1) {
            addChests(side, start + 1, rows.ammo() + 1, side.inward(), beltAmmo.getLast());
        }
    }

    /**
     * Chests whose inserters put ammunition on the belt.
     *
     * @param row     of the inserters
     * @param towards where the chests stand, seen from the inserters
     */
    private void addChests(RingSide side, int along, int row, Direction towards, String ammo) {
        int behind = row + (towards == side.inward() ? 1 : -1);
        for (int i = along; i < along + loaders; i++) {
            addInserter(LOADER, side.tile(i, row), towards);
            site.add(CHEST, side.tile(i, behind), Direction.NORTH, PlacedEntity.PLAIN);
        }
        site.add(PlacedEntity.SIGN, side.tile(along + loaders, behind), Direction.NORTH, new Sign(ammo, false, "Amunicja obrony"));
    }

    /** @return where the player connects the fuel */
    private Port layPipe(Step loading) {
        RingSide side = loading.side();
        int along = loading.along() + loadingWidth();
        List<Step> steps = round(rows.pipe(), side, along);
        int end = IntStream.range(0, steps.size()).filter(i -> branches.contains(steps.get(i).tile())).max().orElse(0);
        List<Tile> run = new ArrayList<>();
        int sincePump = 0;
        for (int i = 0; i <= end; i++) {
            Step step = steps.get(i);
            sincePump++;
            if (i == 0 || step.along() == rows.pipe() || branches.contains(step.tile())) {
                layRun(run);
                site.pipe(step.tile());
            } else if (sincePump > PUMP_SPACING && i + 1 < end && takesPump(step) && takesPump(steps.get(i + 1)) && isCovered(run)) {
                layRun(run);
                PlacedEntity pump = step.side().building(BuildingSite.PUMP, step.along(), rows.pipe(), PUMP_LENGTH, 1, step.side().forward(),
                        PlacedEntity.PLAIN);
                site.add(pump);
                consumers.add(pump);
                sincePump = 0;
                i++;
            } else {
                run.add(step.tile());
            }
        }
        String fluid = turrets.stream().map(Defence::fluidId).filter(Objects::nonNull).findFirst().orElseThrow();
        double perSecond = site.entities().stream().mapToDouble(e -> dataset.findDefence(e.name()).map(Defence::fluidPerSecond).orElse(0.0)).sum();
        Tile entry = side.tile(along, rows.pipe());
        Port port = new Port(fluid, true, perSecond, entry.x(), entry.y(), ConstructedFactory.Edge.values()[side.outward().ordinal()]);
        // Goes in before the wall, under which it has to pass.
        return new PortLine(port, side, along, rows.pipe()).build(site, dataset, this::isWall);
    }

    /** A pump needs room for the pipe behind it as well, so it never stands beside a branch, a corner or a gate. */
    private boolean takesPump(Step step) {
        return IntStream.rangeClosed(step.along() - 2, step.along() + 2).noneMatch(a -> isGate(step.side(), a)
                || branches.contains(step.side().tile(a, rows.pipe()))) && step.along() > rows.end() && step.along() < last(step.side()) - 1;
    }

    /** Whether pipes fit there up to its last tile. */
    private boolean isCovered(List<Tile> run) {
        return run.size() != 1 && (run.isEmpty() || isPipeTile(run.getLast()));
    }

    private void layRun(List<Tile> run) {
        if (!run.isEmpty() && !StraightPipe.build(site, run, this::isPipeTile, dataset.content().pipeline().undergroundDistance())) {
            throw new IllegalStateException("No way for the pipe round the factory at " + run.getFirst());
        }
        run.clear();
    }

    /** People walk through the gates, so nothing stands in their way there. */
    private boolean isPipeTile(Tile tile) {
        return sides.stream().noneMatch(s -> s.depth(tile) == rows.pipe() && isGate(s, s.along(tile)));
    }

    // --- wall and mines --------------------------------------------------------------------------

    private boolean isWall(int row) {
        return rows.wall() != RingRows.NONE && row >= rows.wall() && row < rows.wall() + RingRows.WALL_THICKNESS;
    }

    private void placeWall(RingSide side) {
        if (rows.wall() == RingRows.NONE) {
            return;
        }
        String wall = dataset.content().defences().stream().filter(d -> d.kind() == Kind.WALL && settings.buildingIds().contains(d.id()))
                .findFirst().orElseThrow().id();
        for (int row = rows.wall(); isWall(row); row++) {
            for (int along = row; along < side.length() - 1 - row; along++) {
                if (!site.isFree(side.tile(along, row))) {
                    continue;
                }
                // The game turns a gate along the wall that it closes.
                site.add(isGate(side, along) ? GATE : wall, side.tile(along, row), isGate(side, along) && side.outward().dx == 0 ? Direction.EAST
                        : Direction.NORTH, PlacedEntity.PLAIN);
            }
        }
    }

    private void placeMines(RingSide side) {
        if (rows.mines() == RingRows.NONE) {
            return;
        }
        String mine = dataset.content().defences().stream().filter(d -> d.kind() == Kind.MINE && settings.buildingIds().contains(d.id()))
                .findFirst().orElseThrow().id();
        int spacing = MINE_SPACING.get(settings.strength());
        for (int row = 0; row < 2; row++) {
            for (int along = row; along < side.length() - 1 - row; along++) {
                // Beside belts and pipes there is room for a sign.
                boolean isKept = IntStream.rangeClosed(along - 1, along + 1).anyMatch(reserved.get(side)::contains)
                        || lineOfFire.get(side).contains(along);
                if (!isKept && (along + row * (spacing / 2)) % spacing == 0) {
                    site.add(mine, side.tile(along, rows.mines() + row), Direction.NORTH, PlacedEntity.PLAIN);
                }
            }
        }
    }

    // --- electricity -----------------------------------------------------------------------------

    private void placePoles() {
        if (consumers.isEmpty()) {
            return;
        }
        int reach = (int) Math.min(pole.wireReach(), 2 * pole.supplyDistance());
        // Large poles do not fit between the inserters, so they stand behind the whole defence.
        int row = pole.size() > 1 ? rows.end() : rows.supply();
        List<Step> steps = round(row, sides.getFirst(), row);
        int next = 0;
        while (next < steps.size()) {
            int from = next;
            int best = IntStream.iterate(Math.min(steps.size() - 1, from + reach), i -> i > from, i -> i - 1).filter(i -> takesPole(steps.get(i), row))
                    .findFirst().orElse(from);
            if (best == from) {
                next++;
                continue;
            }
            site.add(poleAt(steps.get(best), row));
            next = best;
        }
        for (PlacedEntity consumer : consumers) {
            if (site.entities().stream().noneMatch(e -> isPole(e) && pole.powers(new Tile(e.left(), e.top()), consumer))) {
                powerAlone(consumer);
            }
        }
        if (!new PowerGrid(site, pole).connect()) {
            throw FactoryBuilder.invalid("Wybrane słupy nie połączą obrony z fabryką. Wybierz słupy o większym zasięgu.");
        }
    }

    private PlacedEntity poleAt(Step step, int row) {
        PlacedEntity place = step.side().building(pole.id(), step.along(), row, pole.size(), pole.size(), Direction.NORTH, PlacedEntity.PLAIN);
        return pole.at(new Tile(place.left(), place.top()));
    }

    private boolean takesPole(Step step, int row) {
        return step.along() + pole.size() <= step.side().length() - row
                && IntStream.range(step.along(), step.along() + pole.size()).noneMatch(a -> isGate(step.side(), a))
                && poleAt(step, row).tiles().stream().allMatch(site::isFree);
    }

    private boolean isPole(PlacedEntity entity) {
        return entity.name().equals(pole.id());
    }

    private void powerAlone(PlacedEntity consumer) {
        int reach = (int) Math.ceil(pole.supplyDistance()) + pole.size();
        IntStream.range(consumer.left() - reach, consumer.left() + consumer.width() + reach).boxed()
                .flatMap(x -> IntStream.range(consumer.top() - reach, consumer.top() + consumer.height() + reach).mapToObj(y -> new Tile(x, y)))
                .filter(t -> pole.powers(t, consumer) && pole.at(t).tiles().stream().allMatch(site::isFree)).findFirst()
                .ifPresentOrElse(t -> site.add(pole.at(t)), () -> {
                    throw FactoryBuilder.invalid("Wybrane słupy nie dosięgną wieżyczek i podajników obrony. Wybierz średnie słupy albo stacje.");
                });
    }

    // --- summary ---------------------------------------------------------------------------------

    private BuiltDefence summary(int before) {
        List<PlacedEntity> added = site.entities().subList(before, site.entities().size());
        Map<String, Integer> items = new LinkedHashMap<>();
        added.forEach(e -> items.merge(e.name(), 1, Integer::sum));
        List<AmmoSupply> ammo = turrets.stream().map(Defence::ammoId).filter(Objects::nonNull).distinct().map(id -> beltAmmo.contains(id)
                ? new AmmoSupply(id, loaders, itemsOnBelt(), 0)
                : new AmmoSupply(id, turrets.stream().filter(t -> id.equals(t.ammoId())).mapToInt(t -> items.getOrDefault(t.id(), 0)).sum(), 0,
                        isFedByRobots ? orderOf(id) : 0)).toList();
        double idle = added.stream().mapToDouble(e -> dataset.findDefence(e.name()).map(Defence::drainWatts)
                .or(() -> dataset.findInserter(e.name()).map(i -> i.drainWatts())).orElse(0.0)).sum();
        return new BuiltDefence(factory, items, ammo, idle);
    }

    private List<String> warnings(List<Port> blocked) {
        List<String> warnings = new ArrayList<>();
        if (!blocked.isEmpty()) {
            warnings.add("Tych taśm i rur nie dało się wyprowadzić pod obroną, więc doprowadź je sam: "
                    + blocked.stream().map(p -> dataset.item(p.itemId()).name()).distinct().collect(Collectors.joining(", ")) + ".");
        }
        if (rows.wall() != RingRows.NONE && gates.isEmpty()) {
            warnings.add("Między taśmami nie zmieściła się żadna brama. Zostaw przejście w murze sam.");
        }
        List<String> missing = turrets.stream().filter(t -> site.entities().stream().noneMatch(e -> e.name().equals(t.id()))).map(Defence::name).toList();
        if (!missing.isEmpty()) {
            warnings.add("Dla tych wieżyczek zabrakło miejsca. Zwiększ odstęp od fabryki albo wybierz mniej rodzajów: " + String.join(", ", missing) + ".");
        }
        return warnings;
    }
}
