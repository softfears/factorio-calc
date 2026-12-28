package com.factorioplanner.construction;

import com.factorioplanner.construction.BeltLine.Pin;
import com.factorioplanner.construction.PathFinder.Goal;
import com.factorioplanner.construction.PathFinder.Path;
import com.factorioplanner.construction.PathFinder.Start;
import com.factorioplanner.construction.PathFinder.Step;
import com.factorioplanner.construction.RoutingGrid.Kind;
import com.factorioplanner.construction.RoutingGrid.Piece;
import com.factorioplanner.construction.RoutingGrid.Route;
import com.factorioplanner.logistics.Belt;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Connects placed blocks with belts and pipes. A route may push others away; they look for a new way, and tiles that
 * many routes want become dearer until everyone has found a place.
 */
final class BlockRouter {

    private static final double NEEDED_BY_PIN = 5;
    private static final double PRICE_RISE = 1.5;
    /** Joining early leaves room on the belt for its users. */
    private static final double LATE_JOIN = 0.4;

    /** Belts of one item that pass items on to each other, or all pipes of a fluid. */
    private static final class Job {
        final int number;
        final List<BeltLine> lines;
        final ItemNet fluid;
        final List<Leg> legs = new ArrayList<>();
        Route pipes;
        /** Routes laid so far; a new one gets a new number. */
        int count;

        Job(int number, List<BeltLine> lines, ItemNet fluid) {
            this.number = number;
            this.lines = lines;
            this.fluid = fluid;
        }

        ItemNet net() {
            return fluid != null ? fluid : lines.getFirst().net;
        }

        Stream<Route> routes() {
            return fluid != null ? Stream.of(pipes) : legs.stream().map(l -> l.route);
        }

        Leg main(int line) {
            return legs.stream().filter(l -> l.line == line && l.isMain).findFirst().orElse(null);
        }

        boolean isSplit(int tile) {
            return legs.stream().anyMatch(l -> l.start != null && l.start.step().tile() == tile || l.end != null && l.end.step().tile() == tile);
        }
    }

    /** One way of a belt: from a block, from the edge or from another belt to a block, to the edge or to another belt. */
    private static final class Leg {
        final Route route;
        final int line;
        final boolean isMain;
        final Section section;
        /** Splitters that connect it to other belts, {@code null} without one. */
        final Joint start;
        final Joint end;
        /** Whether it gets only what the belt before it does not need. */
        final boolean isLeftover;
        final Pin source;
        final Pin user;
        final boolean isSupply;

        Leg(Route route, int line, boolean isMain, Path path, boolean isLeftover) {
            this.route = route;
            this.line = line;
            this.isMain = isMain;
            this.section = new Section(path);
            this.start = path.start().origin() instanceof Joint joint ? joint : null;
            this.end = path.goal().target() instanceof Joint joint ? joint : null;
            this.isLeftover = isLeftover && start != null;
            this.source = path.start().origin() instanceof Pin pin ? pin : null;
            this.user = path.goal().target() instanceof Pin pin ? pin : null;
            this.isSupply = path.start().origin() == null;
        }

        boolean isConnectedTo(Section other) {
            return start != null && start.section() == other || end != null && end.section() == other;
        }

        boolean isDelivery() {
            return user == null && end == null;
        }
    }

    /** A belt that can be tapped or joined on its straight parts. */
    private static final class Section {
        final List<Step> steps;

        /** The player connects belts to the first and last tile, so there cannot be a splitter. */
        final int first;
        final int last;

        Section(Path path) {
            this.steps = path.steps();
            this.first = path.start().origin() == null ? 1 : 0;
            this.last = path.steps().size() - (path.goal().target() == null ? 1 : 0);
        }
    }

    /** Place for a splitter: the tile of the belt and the one beside it. */
    private record Joint(Section section, int index, int beside, boolean isBesideLeft) {

        Step step() {
            return section.steps.get(index);
        }
    }

    private final RoutingGrid grid;
    private final PathFinder finder;
    private final List<Block> blocks;
    private final Tile offset;
    private final int pipeReach;
    private final List<Job> jobs = new ArrayList<>();
    private final int searchesPerEnd;
    /** Searches left before giving up. */
    private int searches;
    private final Set<Job> waiting = new LinkedHashSet<>();
    /** Columns in which belts and pipes have to enter, by {@link BeltLine} or {@link ItemNet}. Without one any column will do. */
    private final Map<Object, Integer> entrances;

    BlockRouter(RoutingGrid grid, List<Block> blocks, Tile offset, List<BeltLine> lines, List<ItemNet> fluids, int pipeReach, int searchesPerEnd) {
        this(grid, blocks, offset, lines, fluids, pipeReach, searchesPerEnd, Map.of());
    }

    BlockRouter(RoutingGrid grid, List<Block> blocks, Tile offset, List<BeltLine> lines, List<ItemNet> fluids, int pipeReach, int searchesPerEnd,
                Map<Object, Integer> entrances) {
        this.entrances = entrances;
        this.searchesPerEnd = searchesPerEnd;
        this.grid = grid;
        this.finder = new PathFinder(grid);
        this.blocks = blocks;
        this.offset = offset;
        this.pipeReach = pipeReach;
        blocks.forEach(b -> grid.add(b, offset));
        for (ItemNet fluid : fluids) {
            jobs.add(new Job(jobs.size() + 1, List.of(), fluid));
        }
        Set<BeltLine> followers = new HashSet<>();
        lines.stream().filter(l -> l.overflow != null).forEach(l -> followers.add(l.overflow));
        for (BeltLine line : lines) {
            if (!followers.contains(line)) {
                List<BeltLine> chain = new ArrayList<>();
                for (BeltLine l = line; l != null; l = l.overflow) {
                    chain.add(l);
                }
                jobs.add(new Job(jobs.size() + 1, chain, null));
            }
        }
        for (BeltLine line : lines) {
            line.sources.forEach(p -> need(at(p.lane().end().next(p.lane().direction()))));
            line.users.forEach(p -> need(at(p.lane().start().next(p.lane().direction().opposite()))));
            line.users.stream().filter(p -> p.lane().line.isShared()).forEach(p -> {
                need(at(p.lane().start().next(Direction.NORTH)));
                need(at(p.lane().start().next(Direction.SOUTH)));
            });
        }
        jobs.stream().filter(j -> j.fluid != null)
                .forEach(j -> trunks(j.fluid).forEach(trunk -> tiles(trunk).forEach(t -> grid.addTrunk(t, j.number))));
    }

    private void need(int tile) {
        if (tile >= 0) {
            grid.price[tile] = NEEDED_BY_PIN;
        }
    }

    private int at(Tile tile) {
        int x = tile.x() + offset.x();
        int y = tile.y() + offset.y();
        return x < 0 || y < 0 || x >= grid.width || y >= grid.height ? -1 : grid.tile(x, y);
    }

    /** @param isUseless whether nobody needs the result any more
     *  @return whether everything is connected */
    boolean route(BooleanSupplier isUseless) {
        waiting.addAll(jobs);
        int ends = lines().mapToInt(l -> l.sources.size() + l.users.size() + 1).sum() + 3 * fluids();
        searches = ends * searchesPerEnd;
        double conflict = 4;
        while (!waiting.isEmpty()) {
            if (searches <= 0 || isUseless.getAsBoolean()) {
                return false;
            }
            Job job = waiting.iterator().next();
            waiting.remove(job);
            finder.setConflictCost(conflict);
            if (!(job.fluid != null ? connectPipes(job) : connectBelts(job))) {
                // Without room for the last branches the whole job has to run elsewhere.
                removeAll(job);
                waiting.add(job);
            }
            conflict = Math.min(60, conflict * 1.03);
        }
        return true;
    }

    private void removeAll(Job job) {
        List<Route> routes = job.routes().toList();
        routes.forEach(route -> {
            route.pieces.forEach(p -> grid.price[p.tile()] += PRICE_RISE);
            grid.remove(route);
        });
        job.legs.clear();
        job.pipes = null;
    }

    /** Removes a belt with everything that branches off it or runs into it. */
    private void remove(Job job, Leg leg) {
        if (!job.legs.remove(leg)) {
            return;
        }
        grid.remove(leg.route);
        job.legs.stream().filter(l -> l.isConnectedTo(leg.section)).toList().forEach(l -> remove(job, l));
    }

    // --- belts -----------------------------------------------------------------------------------

    /** Lays all belts of the job that are missing. */
    private boolean connectBelts(Job job) {
        for (int i = 0; i < job.lines.size(); i++) {
            if (!connectMain(job, i) || !joinMain(job, i)) {
                return false;
            }
        }
        return deliver(job) && serve(job);
    }

    /** The first belt of a line, from its farthest source to its farthest user. */
    private boolean connectMain(Job job, int i) {
        if (job.main(i) != null) {
            return true;
        }
        BeltLine line = job.lines.get(i);
        List<Start> starts;
        if (!line.sources.isEmpty()) {
            starts = List.of(start(line.sources.stream().max(Comparator.comparingInt((Pin s) -> distance(s, line.users))).orElseThrow()));
        } else if (line.isSupplied) {
            starts = edgeStarts(line);
        } else if (i > 0) {
            starts = leavingLeftover(job, job.main(i - 1).section);
        } else {
            return false;
        }
        if (starts.isEmpty()) {
            return false;
        }
        Tile from = grid.place(starts.getFirst().tile());
        Pin last = line.users.stream().max(Comparator.comparingInt((Pin u) -> distance(from, u))).orElse(null);
        return lay(job, i, true, findBelt(job, line.net.belt, starts, last == null ? edgeGoals() : goals(last)), true);
    }

    /** Other sources, belts from outside and what the line before leaves run into the first belt. */
    private boolean joinMain(Job job, int i) {
        BeltLine line = job.lines.get(i);
        Section main = job.main(i).section;
        while (true) {
            List<Leg> laid = job.legs.stream().filter(l -> l.line == i).toList();
            List<Start> starts = new ArrayList<>();
            line.sources.stream().filter(s -> laid.stream().noneMatch(l -> s.equals(l.source))).forEach(s -> starts.add(start(s)));
            if (starts.isEmpty()) {
                if (line.isSupplied && laid.stream().noneMatch(l -> l.isSupply)) {
                    starts.addAll(edgeStarts(line));
                } else if (i > 0 && laid.stream().noneMatch(l -> l.start != null && l.start.section() == job.main(i - 1).section)) {
                    starts.addAll(leavingLeftover(job, job.main(i - 1).section));
                } else {
                    return true;
                }
            }
            if (!lay(job, i, false, findBelt(job, line.net.belt, starts, joining(job, main)), true)) {
                return false;
            }
        }
    }

    /** What leaves the blueprint is what the machines have not taken, so it turns off before them. */
    private boolean deliver(Job job) {
        for (int i = 0; i < job.lines.size(); i++) {
            BeltLine line = job.lines.get(i);
            int number = i;
            if (line.isDelivered && job.legs.stream().noneMatch(l -> l.line == number && l.isDelivery())
                    && !lay(job, i, false, findBelt(job, line.net.belt, leavingLeftover(job, job.main(i).section), edgeGoals()), true)) {
                return false;
            }
        }
        return true;
    }

    /** Every user gets a branch from the nearest belt of its line. */
    private boolean serve(Job job) {
        for (int i = 0; i < job.lines.size(); i++) {
            BeltLine line = job.lines.get(i);
            int number = i;
            while (true) {
                List<Leg> laid = job.legs.stream().filter(l -> l.line == number).toList();
                List<Section> sections = laid.stream().filter(l -> l.user != null).map(l -> l.section).toList();
                Pin next = line.users.stream().filter(u -> laid.stream().noneMatch(l -> u.equals(l.user)))
                        .min(Comparator.comparingInt(u -> distance(sections, u))).orElse(null);
                if (next == null) {
                    break;
                }
                List<Start> starts = sections.stream().flatMap(s -> leaving(job, s, lastJoin(job, s) + 1, s.steps.size()).stream()).toList();
                if (!lay(job, i, false, findBelt(job, line.net.belt, starts, goals(next)), false)) {
                    return false;
                }
            }
        }
        return true;
    }

    private int distance(List<Section> sections, Pin user) {
        return sections.stream().flatMap(s -> s.steps.stream()).mapToInt(s -> distance(grid.place(s.exit()), user)).min().orElse(0);
    }

    /** Belts may leave after this step: before it others still run in, or the rest turns off that machines do not need. */
    private static int lastJoin(Job job, Section section) {
        return job.legs.stream().mapToInt(l -> Math.max(l.end != null && l.end.section() == section ? l.end.index() : -1,
                l.isLeftover && l.start.section() == section ? l.start.index() : -1)).max().orElse(-1);
    }

    /** @param isLeftoverIncluded whether belts count that take only what others do not need */
    private static int firstLeave(Job job, Section section, boolean isLeftoverIncluded) {
        return job.legs.stream().filter(l -> l.start != null && l.start.section() == section && (isLeftoverIncluded || !l.isLeftover))
                .mapToInt(l -> l.start.index()).min().orElse(Integer.MAX_VALUE);
    }

    /** The search does not remember its own way, which must not cross itself or the splitters at its ends. */
    private Path findBelt(Job job, Belt belt, List<Start> starts, List<Goal> goals) {
        finder.allowAll();
        while (searches-- > 0) {
            Path path = finder.find(job.number, false, belt.undergroundDistance(), starts, goals);
            int crossing = path == null ? -1 : crossing(path);
            if (crossing < 0) {
                finder.allowAll();
                return path;
            }
            finder.forbid(crossing);
        }
        finder.allowAll();
        return null;
    }

    /** @return a tile that the way needs twice, or -1 */
    private int crossing(Path path) {
        Set<Integer> used = new HashSet<>();
        if (path.start().origin() instanceof Joint joint) {
            used.add(joint.beside());
        }
        if (path.goal().target() instanceof Joint joint) {
            int behind = grid.next(joint.beside(), joint.step().leaving());
            if (!used.add(joint.beside())) {
                return joint.beside();
            }
            used.add(behind);
        }
        for (Step step : path.steps()) {
            if (!used.add(step.tile())) {
                return step.tile();
            }
            if (step.isUnderground() && !used.add(step.exit())) {
                return step.exit();
            }
        }
        return -1;
    }

    private Stream<BeltLine> lines() {
        return jobs.stream().flatMap(j -> j.lines.stream());
    }

    private int fluids() {
        return (int) jobs.stream().filter(j -> j.fluid != null).count();
    }

    private static int distance(Pin source, List<Pin> users) {
        return users.stream().mapToInt(u -> distance(source.lane().end(), u.lane().start())).max().orElse(0);
    }

    private int distance(Tile from, Pin user) {
        return distance(new Tile(from.x() - offset.x(), from.y() - offset.y()), user.lane().start());
    }

    private static int distance(Tile a, Tile b) {
        return Math.abs(a.x() - b.x()) + Math.abs(a.y() - b.y());
    }

    private Start start(Pin source) {
        Direction direction = source.lane().direction();
        return new Start(at(source.lane().end().next(direction)), direction, 0, source);
    }

    private List<Start> edgeStarts(Object entering) {
        if (entrances.containsKey(entering)) {
            return List.of(new Start(entrances.get(entering), Direction.SOUTH, 0, null));
        }
        List<Start> starts = new ArrayList<>();
        for (int x = 0; x < grid.width; x++) {
            starts.add(new Start(x, Direction.SOUTH, 0, null));
        }
        return starts;
    }

    private List<Goal> edgeGoals() {
        List<Goal> goals = new ArrayList<>();
        for (int x = 0; x < grid.width; x++) {
            goals.add(new Goal(-1 - x, Direction.SOUTH, 0, null));
        }
        return goals;
    }

    private List<Goal> goals(Pin user) {
        int tile = at(user.lane().start());
        Direction direction = user.lane().direction();
        List<Goal> goals = new ArrayList<>(List.of(new Goal(tile, direction.turned(1), 0, user), new Goal(tile, direction.turned(-1), 0, user)));
        if (!user.lane().line.isShared()) {
            goals.add(new Goal(tile, direction, 0, user));
        }
        return goals;
    }

    /** Straight parts of a belt where a splitter fits, with the tile it needs beside the belt. */
    private List<Joint> joints(Job job, Section section, int from, int to) {
        List<Joint> joints = new ArrayList<>();
        for (int i = Math.max(section.first, from); i < Math.min(section.last, to); i++) {
            Step step = section.steps.get(i);
            if (step.isUnderground() || step.entering() != step.leaving() || job.isSplit(step.tile())) {
                continue;
            }
            for (int turn : new int[]{-1, 1}) {
                int beside = grid.next(step.tile(), step.leaving().turned(turn));
                if (beside >= 0 && finder.cost(job.number, false, beside) < Double.POSITIVE_INFINITY) {
                    joints.add(new Joint(section, i, beside, turn == -1));
                }
            }
        }
        return joints;
    }

    private List<Start> leaving(Job job, Section section, int from, int to) {
        List<Start> starts = new ArrayList<>();
        for (Joint joint : joints(job, section, from, to)) {
            int first = grid.next(joint.beside(), joint.step().leaving());
            if (first >= 0) {
                starts.add(new Start(first, joint.step().leaving(), finder.cost(job.number, false, joint.beside()) + 1, joint));
            }
        }
        return starts;
    }

    private List<Start> leavingLeftover(Job job, Section section) {
        return leaving(job, section, lastJoin(job, section) + 1, firstLeave(job, section, false));
    }

    private List<Goal> joining(Job job, Section section) {
        List<Goal> goals = new ArrayList<>();
        for (Joint joint : joints(job, section, 0, firstLeave(job, section, true))) {
            int behind = grid.next(joint.beside(), joint.step().leaving());
            // The splitter would push items onto a belt there.
            boolean isOpen = behind < 0 || grid.closedToBelts[behind] != RoutingGrid.BLOCK && grid.owner[behind] <= RoutingGrid.FREE;
            if (isOpen) {
                goals.add(new Goal(joint.beside(), joint.step().leaving(), finder.cost(job.number, false, joint.beside()) + LATE_JOIN * joint.index(), joint));
            }
        }
        return goals;
    }

    /** @return whether there was a way */
    private boolean lay(Job job, int line, boolean isMain, Path path, boolean isLeftover) {
        if (path == null) {
           
            return false;
        }
        Belt belt = job.lines.get(line).net.belt;
        Leg leg = new Leg(new Route(job.number, ++job.count), line, isMain, path, isLeftover);
        for (Joint joint : Stream.of(leg.start, leg.end).filter(Objects::nonNull).toList()) {
            pushAway(job.number, joint.beside());
            grid.split(leg.route, joint.beside());
        }
        lay(job.number, leg.route, belt, path);
        if (leg.end != null) {
            int behind = grid.next(leg.end.beside(), leg.end.step().leaving());
            if (behind >= 0) {
                grid.close(leg.route, behind);
            }
        }
        job.legs.add(leg);
        return true;
    }

    private void lay(int number, Route route, Belt belt, Path path) {
        for (Step step : path.steps()) {
            pushAway(number, step.tile());
            pushAwayBelts(number, step.tile());
            if (step.isUnderground()) {
                pushAway(number, step.exit());
                pushAwayBelts(number, step.exit());
                pushAwayBelow(number, false, step);
                grid.put(route, new Piece(step.tile(), Kind.BELT_ENTRANCE, step.leaving(), belt));
                grid.put(route, new Piece(step.exit(), Kind.BELT_EXIT, step.leaving(), belt));
                grid.dig(route, false, step.leaving(), step.tile(), step.exit());
            } else {
                grid.put(route, new Piece(step.tile(), Kind.BELT, step.leaving(), belt));
            }
        }
        markEdges(route, path);
    }

    private void markEdges(Route route, Path path) {
        if (path.start().origin() == null) {
            route.inputs.add(path.start().tile());
        }
        if (path.goal().target() == null) {
            route.outputs.add(path.steps().getLast().exit());
        }
    }

    // --- pushing ---------------------------------------------------------------------------------

    private void pushAway(int number, int tile) {
        push(number, tile, grid.owner[tile]);
    }

    private void pushAwayBelts(int number, int tile) {
        push(number, tile, grid.closedToBelts[tile]);
    }

    private void pushAwayBelow(int number, boolean isPipe, Step step) {
        for (int tile = step.tile(); ; tile = grid.next(tile, step.leaving())) {
            push(number, tile, grid.ownerBelow(isPipe, step.leaving(), tile));
            if (tile == step.exit()) {
                return;
            }
        }
    }

    private void push(int number, int tile, int other) {
        if (other > 0 && RoutingGrid.job(other) != number) {
            grid.price[tile] += PRICE_RISE;
            Job job = jobs.get(RoutingGrid.job(other) - 1);
            if (job.fluid != null) {
                grid.remove(job.pipes);
                job.pipes = null;
            } else {
                job.legs.stream().filter(l -> l.route.owner == other).findFirst().ifPresent(l -> remove(job, l));
            }
            waiting.add(job);
        }
    }

    // --- pipes -----------------------------------------------------------------------------------

    private List<Block.Trunk> trunks(ItemNet net) {
        return blocks.stream().flatMap(b -> b.trunks.stream()).filter(t -> BlockPlacer.belongs(net, t)).toList();
    }

    private List<Integer> tiles(Block.Trunk trunk) {
        List<Integer> tiles = new ArrayList<>();
        for (int column = trunk.west(); column <= trunk.east(); column++) {
            tiles.add(at(new Tile(trunk.block().left + column, trunk.block().top + trunk.row())));
        }
        return tiles;
    }

    private boolean connectPipes(Job job) {
        int number = job.number;
        Route route = new Route(number, 0);
        job.pipes = route;
        ItemNet net = job.fluid;
        List<List<Integer>> open = new ArrayList<>();
        trunks(net).forEach(t -> open.add(tiles(t)));
        List<Integer> joined = new ArrayList<>(open.removeFirst());
        boolean isSupplied = net.isSupplied;
        boolean isDelivered = net.isDelivered;
        while (!open.isEmpty() || isSupplied || isDelivered) {
            List<Goal> goals = new ArrayList<>();
            for (List<Integer> trunk : open) {
                for (int tile : trunk) {
                    for (Direction heading : Direction.values()) {
                        goals.add(new Goal(tile, heading, 0, trunk));
                    }
                }
            }
            boolean isInput = open.isEmpty() && isSupplied;
            if (open.isEmpty()) {
                if (isSupplied) {
                    for (int tile : joined) {
                        for (Direction heading : Direction.values()) {
                            goals.add(new Goal(tile, heading, 0, joined));
                        }
                    }
                } else {
                    goals.addAll(edgeGoals());
                }
            }
            searches--;
            Path path = finder.find(number, true, pipeReach, isInput ? edgeStarts(net) : pipeStarts(joined), goals);
            if (path == null || !isClear(route, path)) {
                return false;
            }
            layPipe(number, route, path, joined);
            if (path.goal().target() instanceof List<?> reached && reached != joined) {
                List<Integer> trunk = open.stream().filter(t -> t == reached).findFirst().orElseThrow();
                joined.addAll(trunk);
                open.removeIf(t -> t == reached);
            } else if (isInput) {
                isSupplied = false;
            } else {
                isDelivered = false;
            }
        }
        return true;
    }

    /** The search does not remember its own way, so a pipe can come back to a tile where it already goes underground. */
    private static boolean isClear(Route route, Path path) {
        Set<Integer> used = new HashSet<>();
        route.pieces.forEach(p -> used.add(p.tile()));
        return path.steps().stream().allMatch(s -> used.add(s.tile()) && (!s.isUnderground() || used.add(s.exit())));
    }

    private List<Start> pipeStarts(List<Integer> joined) {
        List<Start> starts = new ArrayList<>();
        for (int tile : joined) {
            for (Direction direction : Direction.values()) {
                int first = grid.next(tile, direction);
                if (first >= 0) {
                    starts.add(new Start(first, direction, 0, joined));
                }
            }
        }
        return starts;
    }

    private void layPipe(int number, Route route, Path path, List<Integer> joined) {
        for (Step step : path.steps()) {
            pushAway(number, step.tile());
            if (step.isUnderground()) {
                pushAway(number, step.exit());
                pushAwayBelow(number, true, step);
                grid.put(route, new Piece(step.tile(), Kind.UNDERGROUND_PIPE, step.leaving().opposite(), null));
                grid.put(route, new Piece(step.exit(), Kind.UNDERGROUND_PIPE, step.leaving(), null));
                grid.dig(route, true, step.leaving(), step.tile(), step.exit());
            } else {
                for (int other = grid.touchingPipe(number, step.tile()); other > 0; other = grid.touchingPipe(number, step.tile())) {
                    push(number, step.tile(), other);
                }
                grid.put(route, new Piece(step.tile(), Kind.PIPE, Direction.NORTH, null));
                joined.add(step.tile());
            }
        }
        markEdges(route, path);
    }

    // --- result ----------------------------------------------------------------------------------

    /** @param site where the blocks already stand */
    List<ConstructedFactory.Port> build(BuildingSite site) {
        List<ConstructedFactory.Port> ports = new ArrayList<>();
        for (Job job : jobs) {
            ItemNet net = job.net();
            Set<Integer> splitters = new HashSet<>();
            for (Leg leg : job.legs) {
                Stream.of(leg.start, leg.end).filter(Objects::nonNull).forEach(joint -> {
                    splitters.add(joint.step().tile());
                    String preferred = !leg.isLeftover || joint == leg.end ? null : joint.isBesideLeft() ? "right" : "left";
                    site.splitter(net.belt, place(joint.step().tile()), place(joint.beside()), joint.step().leaving(), preferred);
                });
            }
            for (Route route : job.routes().toList()) {
                route.pieces.stream().filter(p -> !splitters.contains(p.tile())).forEach(p -> build(site, p));
                route.inputs.forEach(t -> ports.add(new ConstructedFactory.Port(net.item, true, net.supply / edges(net, r -> r.inputs), place(t).x(), place(t).y())));
                route.outputs.forEach(t -> ports.add(new ConstructedFactory.Port(net.item, false, net.delivery / edges(net, r -> r.outputs), place(t).x(), place(t).y())));
            }
        }
        return ports;
    }

    /** @return how many belts or pipes bring the item of a net in or take it out */
    private long edges(ItemNet net, Function<Route, List<Integer>> ends) {
        return jobs.stream().filter(j -> j.net() == net)
                .flatMap(Job::routes).mapToLong(r -> ends.apply(r).size()).sum();
    }

    private void build(BuildingSite site, Piece piece) {
        Tile tile = place(piece.tile());
        switch (piece.kind()) {
            case BELT -> site.beltTile(piece.belt(), tile, piece.direction());
            case BELT_ENTRANCE, BELT_EXIT -> site.add(piece.belt().undergroundId(), tile, piece.direction(),
                    new PlacedEntity.UndergroundEnd(piece.kind() == Kind.BELT_ENTRANCE));
            case PIPE -> site.pipe(tile);
            case UNDERGROUND_PIPE -> site.add(BuildingSite.UNDERGROUND_PIPE, tile, piece.direction(), PlacedEntity.PLAIN);
        }
    }

    private Tile place(int tile) {
        Tile place = grid.place(tile);
        return new Tile(place.x() - offset.x(), place.y() - offset.y());
    }
}
