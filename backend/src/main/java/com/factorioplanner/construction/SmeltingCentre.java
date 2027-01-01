package com.factorioplanner.construction;

import com.factorioplanner.construction.CompactBuilder.Result;
import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.SmeltingLine.Plan;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.production.Compactness;
import com.factorioplanner.production.Reinforcement;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToLongBiFunction;
import java.util.function.ToLongFunction;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * All furnaces together beside a finished factory that takes plates at its northern edge.
 *
 * <p>Every belt that the factory expects gets furnaces of its own, so nothing has to be divided or balanced. The lines of
 * furnaces lie one below the other, and sections of them also one behind another ({@link SmeltingStack}). Their belts go up between them and the factory, over its northern edge and down into
 * it: the lowest line feeds the nearest belt, so that they never cross. Other inputs of the factory are led up to the new
 * edge, and the plates pass below them.
 */
final class SmeltingCentre {

    /** Free columns between the centre and the factory. */
    private static final int GAP = 1;
    /** Adjacent lines use their own inserter rows. Passing belts reserve extra rows in SmeltingStack. */
    static final int LINE_GAP = 0;
    /** Columns west of the furnaces for the belts with ore. */
    static final int ENTRY = 3;
    /** Furnaces beyond the planned stream of a belt, like the spare machines of the factory. */
    private static final double SPARE = 1 + RowTask.SPARE;
    /** A long line can be folded into so many shorter ones. */
    private static final int MOST_FOLDS = 9;
    /** Materialize only the most promising shapes; scoring the real belts and poles can reverse the estimate. */
    private static final int TRIED_WIDTHS = 5;
    private static final double NOTICEABLE = 0.01;

    /**
     * @param whole    the factory with its centre
     * @param alone    only the centre, at the same place
     * @param isJoined whether belts lead from the one to the other
     */
    record Attached(Result whole, Result alone, boolean isJoined) {

        Attached mirrored() {
            return new Attached(whole.mirrored(), alone.mirrored(), isJoined);
        }
    }

    /** A belt with plates. @param port of the factory; {@code null} when they leave the blueprint */
    record Want(Plan plan, Plan before, double perSecond, Port port) {

        Belt belt() {
            return plan.task().belts().get(plan.made());
        }

        /** Belts that a line needs from outside, with ore and fuel. */
        int feeds() {
            return plan.task().inputs().size() + (before == null ? 0 : before.task().inputs().size() - 1);
        }
    }

    /** @param lines from the lowest */
    record Bundle(Want want, List<SmeltingLine> lines) {

        /** Lines that join a belt come up beside it. */
        int columns() {
            return lines.stream().anyMatch(l -> l.changesSides) ? 3 : lines.size() > 1 ? 2 : 1;
        }

        int width() {
            return lines.stream().mapToInt(l -> l.width).max().orElseThrow();
        }
    }

    private final RowDesigner designer;
    private final Pole pole;
    private final int pipeReach;
    private final BuildTask furnaces;
    private final Reinforcement reinforcement;
    private final List<ItemNet> factoryNets;
    private final Map<String, RowTask> factoryTasks;

    /** @param factory without furnaces */
    SmeltingCentre(RowDesigner designer, Pole pole, int pipeReach, BuildTask furnaces, BuildTask factory, Reinforcement reinforcement) {
        this.designer = designer;
        this.pole = pole;
        this.pipeReach = pipeReach;
        this.furnaces = furnaces;
        this.reinforcement = reinforcement == null ? Reinforcement.NONE : reinforcement;
        this.factoryNets = factory.nets();
        this.factoryTasks = factory.tasks();
    }

    /**
     * @param side of the factory where the centre stands, not the south
     * @return {@code null} when there is no way to power it with these poles
     */
    Attached attach(Result factory, Edge side) {
        if (side == Edge.EAST) {
            Attached mirrored = attach(factory.mirrored(), Edge.WEST);
            return mirrored == null ? null : mirrored.mirrored();
        }
        List<Want> wants = wants(factory.ports());
        Attached joined = wants == null ? null : side == Edge.NORTH ? joinAbove(factory, wants) : join(factory, wants);
        return joined != null ? joined : besides(factory, side);
    }

    // --- what is needed --------------------------------------------------------------------------

    /** @return {@code null} when some furnaces do not fit into lines, such as foundries with their pipes */
    private List<Want> wants(List<Port> ports) {
        Map<String, Plan> plans = new HashMap<>();
        for (RowTask task : furnaces.tasks().values()) {
            Plan plan = Plan.create(task, designer);
            if (plan == null) {
                return null;
            }
            plans.putIfAbsent(plan.made(), plan);
        }
        List<Want> wants = new ArrayList<>();
        for (Port port : ports.stream().filter(p -> p.isInput() && plans.containsKey(p.itemId())).sorted(Comparator.comparingInt(Port::x)).toList()) {
            if (port.edge() != Edge.NORTH || !addWant(wants, plans, port.itemId(), port.perSecond() * headroom(port.itemId())
                    * (1 + reinforcement.ofMachines(plans.get(port.itemId()).task().process().recipe())), port)) {
                return null;
            }
        }
        for (String item : plans.keySet().stream().sorted().toList()) {
            double made = furnaces.nets().stream().filter(n -> n.item.equals(item)).mapToDouble(n -> n.delivery).sum();
            double leaving = made - factoryNets.stream().filter(n -> n.item.equals(item)).mapToDouble(n -> n.supply).sum();
            double most = plans.get(item).task().belts().get(item).itemsPerSecond() * TrackPlanner.USABLE_SHARE;
            for (; leaving > NOTICEABLE * made; leaving -= most) {
                if (!addWant(wants, plans, item, Math.min(leaving, most), null)) {
                    return null;
                }
            }
        }
        return wants;
    }

    private static boolean addWant(List<Want> wants, Map<String, Plan> plans, String item, double perSecond, Port port) {
        Plan plan = plans.get(item);
        List<Plan> before = plan.task().inputs().keySet().stream().map(plans::get).filter(p -> p != null).toList();
        // Plates of plates of plates do not exist in the game.
        if (before.size() > 1 || !before.isEmpty() && before.getFirst().task().inputs().keySet().stream().anyMatch(plans::containsKey)) {
            return false;
        }
        // Planned with some room, a belt to the factory still has to be full until all others are.
        double most = plan.task().belts().get(item).itemsPerSecond() * (port == null ? TrackPlanner.USABLE_SHARE : 1);
        wants.add(new Want(plan, before.isEmpty() ? null : before.getFirst(), Math.min(most, perSecond), port));
        return true;
    }

    /** Until all belts are full, the machines work without a break and take more plates than planned. */
    private double headroom(String item) {
        List<ItemNet> nets = factoryNets.stream().filter(n -> n.item.equals(item)).toList();
        double planned = nets.stream().flatMap(n -> n.consumers.stream()).map(factoryTasks::get).mapToDouble(t -> t.plannedRate(item, false) * t.machines()).sum();
        double peak = nets.stream().flatMap(n -> n.consumers.stream()).map(factoryTasks::get).mapToDouble(t -> t.peakRate(item, false)).sum();
        return planned > 0 ? Math.max(SPARE, peak / planned) : SPARE;
    }

    private static int mostWithOre(Plan plan) {
        return plan.task().inputs().keySet().stream().mapToInt(i -> (int) Math.floor(plan.task().belts().get(i).itemsPerSecond() * ItemNet.ORE_SHARE / plan.task().fullRate(i, false) + 1e-6)).min().orElseThrow();
    }

    /** @param folds how many times shorter than the longest possible the lines are */
    private Bundle bundle(Want want, int folds) {
        Plan plan = want.plan();
        int most = plan.most();
        if (want.before() != null) {
            most = Math.min(most, (int) Math.floor(want.before().most() * want.before().speed() / plan.task().fullRate(want.before().made(), false) + 1e-6));
        }
        // Ore on one side of its belt has to reach the last furnace.
        most = Math.min(most, want.before() == null ? mostWithOre(plan)
                : (int) Math.floor(mostWithOre(want.before()) * want.before().speed() / plan.task().fullRate(want.before().made(), false) + 1e-6));
        most = Math.max(1, Math.ceilDiv(most, folds));
        int machines = Math.max(1, (int) Math.ceil(want.perSecond() / plan.speed() - 1e-6));
        List<SmeltingLine> lines = lines(want, machines, most, 1);
        // Of three equal lines two would share a side.
        while (!fitsOnBothSides(lines, plan) && lines.size() < machines) {
            lines = lines(want, machines, most, lines.size() + 1);
        }
        return new Bundle(want, lines);
    }

    private List<SmeltingLine> lines(Want want, int machines, int most, int minimumRows) {
        return rowSizes(machines, most, minimumRows).stream()
                .map(share -> new SmeltingLine(want.plan(), share, want.before(), pole)).toList();
    }

    /** Evenly fold the row without rounding away even a single furnace or exceeding the belt capacity. */
    static List<Integer> rowSizes(int machines, int most, int minimumRows) {
        int count = Math.max(Math.ceilDiv(machines, most), minimumRows);
        List<Integer> sizes = new ArrayList<>(count);
        for (int left = machines, open = count; open > 0; open--) {
            int share = Math.ceilDiv(left, open);
            sizes.add(share);
            left -= share;
        }
        return sizes;
    }

    /**
     * A single row of furnaces fills one side of its belt. Several such lines together can need both, so every other one then
     * changes sides.
     *
     * @return whether both sides together carry what the lines make
     */
    private static boolean fitsOnBothSides(List<SmeltingLine> lines, Plan plan) {
        double most = plan.mostOnOneSide() * (1 + NOTICEABLE);
        if (lines.stream().mapToDouble(l -> l.perSecond).sum() <= most) {
            return true;
        }
        double[] sides = new double[2];
        for (int i = 0; i < lines.size(); i++) {
            lines.get(i).changesSides = i % 2 == 1;
            sides[i % 2] += lines.get(i).perSecond;
        }
        return Math.max(sides[0], sides[1]) <= most;
    }

    /**
     * Steel needs twice as many furnaces in a line as iron. So lines are folded until all of them fit into the same width.
     *
     * @return a choice for every useful width
     */
    private List<List<Bundle>> choices(List<Want> wants) {
        List<List<Bundle>> choices = wants.stream().map(w -> IntStream.rangeClosed(1, MOST_FOLDS).mapToObj(folds -> bundle(w, folds)).toList()).toList();
        return choices.stream().flatMap(List::stream).map(Bundle::width).distinct().sorted()
                .map(width -> choices.stream().map(c -> c.stream().filter(b -> b.width() <= width).findFirst().orElse(c.getLast())).toList()).toList();
    }

    private static int width(List<Bundle> bundles) {
        return bundles.stream().mapToInt(Bundle::width).max().orElse(0) + bundles.stream().mapToInt(Bundle::columns).sum() + GAP + ENTRY;
    }

    private static int height(List<Bundle> bundles) {
        return bundles.stream().flatMap(b -> b.lines().stream()).mapToInt(l -> l.height + LINE_GAP).sum();
    }

    // --- layout ----------------------------------------------------------------------------------

    /** With all lines in one stack or, where that takes less ground, with some of them behind others. */
    private Attached join(Result factory, List<Want> wants) {
        Area area = Area.around(factory.site().entities());
        ToLongFunction<List<Bundle>> ground = b -> (long) (area.width() + width(b)) * Math.max(area.height(), height(b));
        List<List<Bundle>> candidates = choices(wants);
        List<Integer> widths = IntStream.range(0, candidates.size()).boxed()
                .sorted(Comparator.comparingLong(i -> ground.applyAsLong(candidates.get(i))))
                .limit(TRIED_WIDTHS).toList();
        ToLongBiFunction<Integer, Integer> stacked = (width, height) -> (long) (area.width() + GAP + wants.size() + width) * Math.max(area.height(), height);
        SmeltingStack.Arrangement tiers = SmeltingStack.smallest(choices(wants), stacked);
        Attached best = tiers.isPlain() ? null : join(factory, tiers.bundles(), new SmeltingStack(tiers));
        for (int index : widths) {
            // Moving and building lines mutates their positions. Never reuse them from another attempt.
            Attached candidate = join(factory, choices(wants).get(index), null);
            if (candidate != null && (best == null || smaller(candidate, best))) best = candidate;
        }
        return best;
    }

    private static boolean smaller(Attached candidate, Attached previous) {
        int area = Long.compare(ground(candidate), ground(previous));
        return area < 0 || area == 0 && candidate.whole().site().entities().size() < previous.whole().site().entities().size();
    }

    private static long ground(Attached attached) {
        Area area = Area.around(attached.whole().site().entities());
        return (long) area.width() * area.height();
    }

    /** @param stack of the bundles; {@code null} to put their lines one below another, right beside the belts to the factory */
    private Attached join(Result factory, List<Bundle> bundles, SmeltingStack stack) {
        BuildingSite site = factory.site().copy();
        int before = site.entities().size();
        Area area = Area.around(site.entities());
        List<Bundle> joined = bundles.stream().filter(b -> b.want().port() != null).toList();
        // The first belt turns above the factory, each of the others one row higher.
        int first = area.y() - 2;
        int edge = first - joined.size();
        List<Port> ports = new ArrayList<>(factory.ports());
        List<Port> own = new ArrayList<>();
        joined.forEach(b -> ports.remove(b.want().port()));
        int last = joined.stream().mapToInt(b -> b.want().port().x()).max().orElse(Integer.MIN_VALUE);
        for (Port port : List.copyOf(ports)) {
            if (port.isInput() && port.edge() == Edge.NORTH && port.x() < last) {
                int beside = IntStream.range(0, joined.size()).filter(i -> joined.get(i).want().port().x() == port.x() + 1).findFirst().orElse(-1);
                if (!raise(site, port, edge, beside < 0 ? null : first - beside)) {
                    return null;
                }
                Port raised = new Port(port.itemId(), true, port.perSecond(), port.x(), edge);
                ports.set(ports.indexOf(port), raised);
                own.add(raised);
                own.add(new Port(port.itemId(), false, port.perSecond(), port.x(), port.y() - 1));
            }
        }

        int[] columns = new int[bundles.size()];
        int next = area.x() - GAP - 1;
        for (int i = 0; i < columns.length; i++) {
            columns[i] = next;
            next -= stack == null ? bundles.get(i).columns() : 1;
        }
        List<BuildWarnings.Station> stations = new ArrayList<>();
        int[] rows = new int[columns.length];
        if (stack == null) {
            int left = next - bundles.stream().mapToInt(Bundle::width).max().orElseThrow();
            int top = area.y();
            for (int i = bundles.size() - 1; i >= 0; i--) {
                for (SmeltingLine line : bundles.get(i).lines().reversed()) {
                    line.moveTo(next - line.width, top);
                    top += line.height + LINE_GAP;
                    List<Port> ores = line.build(site, left - ENTRY).stream().map(SmeltingLine.Entry::port).toList();
                    ports.addAll(ores);
                    own.addAll(ores);
                    line.stations().forEach(stations::add);
                }
            }
        } else {
            int byX = next - SmeltingStack.COLUMN - 1;
            int byY = area.y() - stack.top();
            stack.site().entities().forEach(e -> site.add(e.moved(byX, byY)));
            List<Port> ores = stack.entries().stream().map(p -> p.moved(byX, byY)).toList();
            ports.addAll(ores);
            own.addAll(ores);
            stations.addAll(stack.stations());
            Arrays.setAll(rows, i -> stack.rows()[i] + byY);
        }
        for (int i = 0; i < bundles.size(); i++) {
            Port port = bundles.get(i).want().port();
            int row = port == null ? edge : first - i;
            int top = row + (port == null ? 0 : 1);
            if (stack == null) {
                rise(site, bundles.get(i), columns[i], top);
            } else {
                Belt belt = bundles.get(i).want().belt();
                SmeltingLine.straight(site, belt, new Tile(next + 1, rows[i]), new Tile(columns[i] - 1, rows[i]), Direction.EAST);
                SmeltingLine.straight(site, belt, new Tile(columns[i], rows[i]), new Tile(columns[i], top), Direction.NORTH);
            }
            if (port == null) {
                Port leaving = new Port(bundles.get(i).want().plan().made(), false, bundles.get(i).want().perSecond(), columns[i], edge, Edge.NORTH);
                ports.add(leaving);
                own.add(leaving);
            } else if (lead(site, bundles.get(i).want().belt(), new Tile(columns[i], row), port)) {
                own.add(new Port(port.itemId(), false, port.perSecond(), port.x(), port.y() - 1));
            } else {
                return null;
            }
        }
        return result(factory, site, before, ports, own, stations, true);
    }

    /** The lines stand upright side by side above the factory, in the order of its inputs. */
    private Attached joinAbove(Result factory, List<Want> wants) {
        Area area = Area.around(factory.site().entities());
        // What only passes by stands in the same order as at the factory.
        List<Want> strands = Stream.concat(
                factory.ports().stream().filter(p -> p.edge() == Edge.NORTH).sorted(Comparator.comparingInt(Port::x))
                        .map(p -> wants.stream().filter(w -> w.port() == p).findFirst().orElse(null)),
                wants.stream().filter(w -> w.port() == null)).toList();
        ToLongBiFunction<Integer, Integer> ground = (width, height) -> (long) Math.max(area.width(), height) * (area.height() + width);
        Attached joined = joinAbove(factory, SmeltingStack.smallest(withGaps(wants, strands), ground));
        // Belts between the lines leave less room for poles. A plain stack can also win once
        // the connection corridors and input extensions occupy real tiles.
        Attached plain = joinAbove(factory, SmeltingStack.smallestPlain(withGaps(wants, strands), ground));
        return joined == null || plain != null && smaller(plain, joined) ? plain : joined;
    }

    /** @param strands {@code null} for what only passes by */
    private List<List<Bundle>> withGaps(List<Want> wants, List<Want> strands) {
        return choices(wants).stream().map(choice -> strands.stream().map(w -> w == null ? null : choice.get(wants.indexOf(w))).toList()).toList();
    }

    private Attached joinAbove(Result factory, SmeltingStack.Arrangement arrangement) {
        BuildingSite site = factory.site().copy();
        int before = site.entities().size();
        SmeltingFront front = new SmeltingFront(site, Area.around(site.entities()), pipeReach, pole, this::beltOf);
        return front.build(factory.ports(), arrangement) ? result(factory, site, before, front.ports(), front.own(), front.stations(), true) : null;
    }

    private Attached result(Result factory, BuildingSite site, int before, List<Port> ports, List<Port> own, List<BuildWarnings.Station> stations, boolean isJoined) {
        BuildingSite centre = new BuildingSite();
        site.entities().subList(before, site.entities().size()).forEach(centre::add);
        site.rooms().addAll(factory.site().rooms());
        if (!new PowerGrid(site, pole).connect() || !new PowerGrid(centre, pole).connect()) {
            return null;
        }
        return new Attached(new Result(site, ports, Stream.concat(factory.stations().stream(), stations.stream()).toList(), factory.scarce()),
                new Result(centre, own, stations, Set.of()), isJoined);
    }

    /**
     * Leads an input of the factory straight up.
     *
     * @param crossing row in which plates need this column to come up and turn into the next one; {@code null} without such a row
     */
    private boolean raise(BuildingSite site, Port port, int edge, Integer crossing) {
        Tile above = new Tile(port.x(), port.y() - 1);
        if (!isFree(site, port.x(), edge, above.y())) {
            return false;
        }
        Belt belt = beltOf(port.itemId());
        if (belt != null) {
            if (crossing == null) {
                SmeltingLine.straight(site, belt, new Tile(port.x(), edge), above, Direction.SOUTH);
            } else {
                SmeltingLine.straight(site, belt, new Tile(port.x(), edge), new Tile(port.x(), crossing - 2), Direction.SOUTH);
                site.undergroundBelt(belt, new Tile(port.x(), crossing - 1), new Tile(port.x(), crossing + 1));
                SmeltingLine.straight(site, belt, new Tile(port.x(), crossing + 2), above, Direction.SOUTH);
            }
            return true;
        }
        pipe(site, new Tile(port.x(), edge), above, pipeReach);
        return true;
    }

    /** Underground as far as possible, so that it joins no other pipes beside it. Nothing when the end lies before the start. */
    static void pipe(BuildingSite site, Tile from, Tile to, int reach) {
        Direction direction = from.towards(to);
        int left = Math.abs(to.x() - from.x()) + Math.abs(to.y() - from.y());
        for (Tile tile = from; left >= 0; ) {
            int length = Math.min(reach, left);
            // The next pair may not leave a single tile over.
            length -= left - length == 1 ? 1 : 0;
            Tile end = new Tile(tile.x() + direction.dx * length, tile.y() + direction.dy * length);
            if (length == 0) {
                site.pipe(tile);
            } else {
                site.undergroundPipe(tile, end);
            }
            tile = end.next(direction);
            left -= length + 1;
        }
    }

    private Belt beltOf(String item) {
        return factoryNets.stream().filter(n -> n.item.equals(item) && n.belt != null).map(n -> n.belt)
                .max(Comparator.comparingDouble(Belt::itemsPerSecond)).orElse(null);
    }

    private static boolean isFree(BuildingSite site, int column, int from, int to) {
        return IntStream.rangeClosed(from, to).allMatch(y -> site.isFree(new Tile(column, y)));
    }

    /** The common belt of some lines, up to the given row. */
    static void rise(BuildingSite site, Bundle bundle, int column, int top) {
        Belt belt = bundle.want().belt();
        List<SmeltingLine> lines = bundle.lines();
        Set<Integer> splitters = new HashSet<>();
        for (int i = 0; i < lines.size(); i++) {
            Tile exit = lines.get(i).exit();
            int end = i == 0 ? column : column - 1;
            if (lines.get(i).changesSides) {
                changeSides(site, belt, exit, end - 1);
            } else {
                SmeltingLine.straight(site, belt, exit.next(Direction.EAST), new Tile(end - 1, exit.y()), Direction.EAST);
            }
            if (i > 0) {
                site.beltTile(belt, new Tile(end, exit.y()), Direction.NORTH);
                site.splitter(belt, new Tile(end, exit.y() - 1), Direction.NORTH, null);
                splitters.add(exit.y() - 1);
            }
        }
        for (int y = lines.getFirst().exit().y(); y >= top; y--) {
            if (!splitters.contains(y)) {
                site.beltTile(belt, new Tile(column, y), Direction.NORTH);
            }
        }
    }

    /** The belt runs into the side of a short one that goes south, which puts everything on the other side, and comes back up beside it. */
    private static void changeSides(BuildingSite site, Belt belt, Tile exit, int column) {
        SmeltingLine.straight(site, belt, exit.next(Direction.EAST), new Tile(column - 1, exit.y()), Direction.EAST);
        // Without a belt behind it, this would be a corner that keeps the sides.
        SmeltingLine.straight(site, belt, new Tile(column, exit.y() - 1), new Tile(column, exit.y()), Direction.SOUTH);
        site.beltTile(belt, new Tile(column, exit.y() + 1), Direction.EAST);
        site.beltTile(belt, new Tile(column + 1, exit.y() + 1), Direction.NORTH);
    }

    /** From the top of a rising belt to the port of the factory, below everything that comes down on the way. */
    private static boolean lead(BuildingSite site, Belt belt, Tile corner, Port port) {
        if (!isFree(site, port.x(), corner.y(), port.y() - 1)) {
            return false;
        }
        // For every column that the belt reaches on the ground: the one from which it came there.
        int length = port.x() - corner.x();
        int[] cameFrom = new int[length + 1];
        Arrays.fill(cameFrom, -1);
        cameFrom[0] = 0;
        Deque<Integer> open = new ArrayDeque<>(List.of(0));
        while (!open.isEmpty() && cameFrom[length] < 0) {
            int at = open.poll();
            for (int step : IntStream.concat(IntStream.of(1), IntStream.rangeClosed(3, belt.undergroundDistance() + 1)).toArray()) {
                int to = at + step;
                boolean dives = step > 1;
                if (to > length || cameFrom[to] >= 0 || dives && to == length || !site.isFree(new Tile(corner.x() + to, corner.y()))
                        || dives && !site.isFree(new Tile(corner.x() + at + 1, corner.y()))) {
                    continue;
                }
                cameFrom[to] = at;
                open.add(to);
            }
        }
        if (cameFrom[length] < 0) {
            return false;
        }
        List<Integer> way = new ArrayList<>();
        for (int at = length; at > 0; at = cameFrom[at]) {
            way.add(at);
        }
        Collections.reverse(way);
        site.beltTile(belt, corner, Direction.EAST);
        int at = 0;
        for (int to : way) {
            if (to - at > 1) {
                site.undergroundBelt(belt, new Tile(corner.x() + at + 1, corner.y()), new Tile(corner.x() + to, corner.y()));
            } else if (to < length) {
                site.beltTile(belt, new Tile(corner.x() + to, corner.y()), Direction.EAST);
            }
            at = to;
        }
        SmeltingLine.straight(site, belt, new Tile(port.x(), corner.y()), new Tile(port.x(), port.y() - 1), Direction.SOUTH);
        return true;
    }

    /** The furnaces packed like a factory of their own, for the player to connect. */
    private Attached besides(Result factory, Edge side) {
        Result packed = new CompactBuilder(designer, furnaces.tasks().values(), furnaces.nets(), pole, pipeReach, CompactBuilder.NARROWEST,
                Compactness.NORMAL, null).build();
        if (packed == null) {
            return null;
        }
        BuildingSite site = factory.site().copy();
        int before = site.entities().size();
        Area area = Area.around(site.entities());
        Area centre = Area.around(packed.site().entities());
        // Above the factory there has to be room for the belts that the player adds.
        int room = GAP + (int) factory.ports().stream().filter(p -> p.edge() == Edge.NORTH).count();
        int byX = area.x() - (side == Edge.NORTH ? centre.x() : GAP + centre.right());
        int byY = area.y() - (side == Edge.NORTH ? room + centre.bottom() : centre.y());
        packed.site().entities().forEach(e -> site.add(e.moved(byX, byY)));
        List<Port> own = packed.ports().stream().map(p -> p.moved(byX, byY)).toList();
        return result(factory, site, before, Stream.concat(factory.ports().stream(), own.stream()).toList(), own, packed.stations(), false);
    }
}
