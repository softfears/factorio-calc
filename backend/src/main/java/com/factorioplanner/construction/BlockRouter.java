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
import java.util.IdentityHashMap;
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
    private static final double CONFLICT = 4;
    /** Belts that a seam has torn apart should fit in without moving many others, or there is no end to it. */
    private static final double CONFLICT_AFTER_SEAM = 12;
    /** How often to look for new ways after a seam, and how often more for each belt that it has torn apart. */
    private static final int SEARCHES_AFTER_SEAM = 10;
    private static final int SEARCHES_PER_TORN = 2;

    /** Belts of one item that pass items on to each other, or all pipes of a fluid. */
    private static final class Job {
        final int number;
        final List<BeltLine> lines;
        final ItemNet fluid;
        final List<Leg> legs = new ArrayList<>();
        Route pipes;
        final List<Path> pipePaths = new ArrayList<>();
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

        /** What a belt from outside has to bring for its users and for the lines that take what these leave. */
        double needed(Route route) {
            int line = legs.stream().filter(l -> l.route == route).findFirst().orElseThrow().line;
            return missing(lines.get(line)) / legs.stream().filter(l -> l.line == line && !l.route.inputs.isEmpty()).count();
        }

        private static double missing(BeltLine line) {
            double made = line.sources.stream().mapToDouble(Pin::rate).sum();
            double passedOn = line.overflow == null ? 0 : Math.max(0, missing(line.overflow) - (line.overflow.isSupplied ? line.net.belt.itemsPerSecond() * TrackPlanner.USABLE_SHARE : 0));
            return Math.max(0, Math.min(line.net.belt.itemsPerSecond() * TrackPlanner.USABLE_SHARE, line.demand + passedOn) - made);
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
    private List<Block> blocks;
    private final Tile offset;
    private final List<BeltLine> lines;
    private final List<ItemNet> fluids;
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
        this.lines = lines;
        this.fluids = fluids;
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
        return settle(isUseless, CONFLICT);
    }

    /**
     * Goes on until nothing waits for a way or there are no searches left.
     *
     * @param conflict price of a tile that belongs to another route; it rises with time
     */
    private boolean settle(BooleanSupplier isUseless, double conflict) {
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

    // --- squeezing -------------------------------------------------------------------------------

    RoutingGrid grid() {
        return grid;
    }

    List<Block> blocks() {
        return blocks;
    }

    /** Adds blocks that need no belts, on tiles that are free. */
    void add(List<Block> empty) {
        empty.forEach(b -> grid.add(b, offset));
        blocks = Stream.concat(blocks.stream(), empty.stream()).toList();
    }

    /** What lies on each tile. */
    SeamFinder.Use[] uses() {
        SeamFinder.Use[] uses = new SeamFinder.Use[grid.width * grid.height];
        for (int tile = 0; tile < uses.length; tile++) {
            uses[tile] = grid.owner[tile] == RoutingGrid.FREE ? SeamFinder.Use.EMPTY : SeamFinder.Use.OTHER;
        }
        for (Job job : jobs) {
            Stream<Step> steps = job.fluid != null ? job.pipePaths.stream().flatMap(p -> p.steps().stream())
                    : job.legs.stream().flatMap(l -> l.section.steps.stream()).filter(s -> !job.isSplit(s.tile()));
            steps.filter(s -> !s.isUnderground() && s.entering() == s.leaving())
                    .forEach(s -> uses[s.tile()] = s.leaving().dx == 0 ? SeamFinder.Use.UPRIGHT : SeamFinder.Use.LEVEL);
        }
        return uses;
    }

    /**
     * The same factory without the tiles of a seam. Everything that the seam has not torn apart stays as it is.
     *
     * @return {@code null} if the rest could not be connected again; then nothing has changed
     */
    BlockRouter without(Seam seam) {
        int[] lefts = blocks.stream().mapToInt(b -> b.left).toArray();
        int[] tops = blocks.stream().mapToInt(b -> b.top).toArray();
        for (Block block : blocks) {
            Tile moved = seam.move(block.left + offset.x(), block.top + offset.y());
            block.left = moved.x() - offset.x();
            block.top = moved.y() - offset.y();
        }
        RoutingGrid smaller = new RoutingGrid(grid.width - (seam.isUpright() ? 1 : 0), grid.height - (seam.isUpright() ? 0 : 1));
        if (blocksFit(smaller)) {
            BlockRouter router = new BlockRouter(smaller, blocks, offset, lines, fluids, pipeReach, searchesPerEnd);
            int torn = 0;
            for (int i = 0; i < jobs.size(); i++) {
                torn += router.takeOver(jobs.get(i), router.jobs.get(i), new Move(grid, smaller, seam));
            }
            int most = waitingAtMost(router.waiting.size());
            router.searches = SEARCHES_AFTER_SEAM + SEARCHES_PER_TORN * torn;
            if (router.settle(() -> router.waiting.size() > most, CONFLICT_AFTER_SEAM)) {
                return router;
            }
        }
        for (int i = 0; i < lefts.length; i++) {
            blocks.get(i).left = lefts[i];
            blocks.get(i).top = tops[i];
        }
        return null;
    }

    /** More than that means that each new way tears others apart. */
    private static int waitingAtMost(int torn) {
        return torn + torn / 2 + 2;
    }

    /** Whether there is a free tile around every block. */
    private boolean blocksFit(RoutingGrid smaller) {
        List<Area> areas = blocks.stream().map(b -> b.ground().moved(offset.x(), offset.y())).toList();
        for (int i = 0; i < areas.size(); i++) {
            Area a = areas.get(i);
            if (a.x() < 1 || a.y() < 1 || a.right() >= smaller.width || a.bottom() >= smaller.height) {
                return false;
            }
            for (Area b : areas.subList(i + 1, areas.size())) {
                if (a.isWithinOneTileOf(b)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Where tiles come to lie when a seam goes. */
    private record Move(RoutingGrid from, RoutingGrid to, Seam seam) {

        /** @return -1 for a tile of the seam */
        int apply(int tile) {
            int x = tile % from.width;
            int y = tile / from.width;
            if (seam.removes(x, y)) {
                return -1;
            }
            Tile moved = seam.move(x, y);
            return to.tile(moved.x(), moved.y());
        }

        /**
         * @param numbers gets the new number of each step, or -1 for one that has gone
         * @return the steps that are left, or {@code null} if they do not follow each other any more
         */
        List<Step> apply(List<Step> steps, int[] numbers) {
            List<Step> moved = new ArrayList<>();
            for (int i = 0; i < steps.size(); i++) {
                Step step = steps.get(i);
                int tile = apply(step.tile());
                int exit = apply(step.exit());
                boolean isAcross = step.entering() == step.leaving() && (step.leaving().dx != 0) == seam.isUpright();
                numbers[i] = tile < 0 ? -1 : moved.size();
                if (tile < 0 && !step.isUnderground() && isAcross) {
                    continue;
                }
                if (tile < 0 || exit < 0 || step.isUnderground() && !isInLine(tile, exit)
                        || !moved.isEmpty() && to.next(moved.getLast().exit(), moved.getLast().leaving()) != tile) {
                    return null;
                }
                moved.add(new Step(tile, exit, step.entering(), step.leaving()));
            }
            return moved.isEmpty() ? null : moved;
        }

        private boolean isInLine(int tile, int exit) {
            return tile % to.width == exit % to.width || tile / to.width == exit / to.width;
        }
    }

    /** Lays everything that is still possible after a move. @return number of ways that have to be found again */
    private int takeOver(Job old, Job job, Move move) {
        int torn = 0;
        if (old.fluid != null) {
            if (!takeOverPipes(old, job, move)) {
                if (job.pipes != null) {
                    grid.remove(job.pipes);
                }
                forgetPipes(job);
                torn = old.pipePaths.size();
            }
        } else {
            Map<Section, Section> sections = new IdentityHashMap<>();
            Map<Section, int[]> numbers = new IdentityHashMap<>();
            for (Leg leg : old.legs) {
                int[] steps = new int[leg.section.steps.size()];
                Path path = moved(leg, job, move, sections, numbers, steps);
                if (path == null) {
                    torn++;
                    continue;
                }
                lay(job, leg.line, leg.isMain, path, leg.isLeftover);
                sections.put(leg.section, job.legs.getLast().section);
                numbers.put(leg.section, steps);
            }
        }
        if (torn > 0) {
            waiting.add(job);
        }
        return torn;
    }

    /** @return {@code null} if the belt cannot stay */
    private Path moved(Leg leg, Job job, Move move, Map<Section, Section> sections, Map<Section, int[]> numbers, int[] steps) {
        List<Step> way = move.apply(leg.section.steps, steps);
        if (way == null) {
            return null;
        }
        Joint start = leg.start == null ? null : moved(leg.start, job, move, sections, numbers);
        Joint end = leg.end == null ? null : moved(leg.end, job, move, sections, numbers);
        if (leg.start != null && start == null || leg.end != null && (end == null || !isOpenBehind(end)) || !isFree(way, job.number, false)) {
            return null;
        }
        Step first = way.getFirst();
        Step last = way.getLast();
        int beyond = grid.next(last.exit(), last.leaving());
        boolean isJoinedAtStart = leg.source != null ? first.tile() == at(leg.source.lane().end().next(leg.source.lane().direction()))
                : start != null ? first.tile() == grid.next(start.beside(), start.step().leaving()) : first.tile() < grid.width;
        boolean isJoinedAtEnd = leg.user != null ? beyond == at(leg.user.lane().start())
                : end != null ? beyond == end.beside() : beyond < 0;
        if (!isJoinedAtStart || !isJoinedAtEnd) {
            return null;
        }
        Path path = new Path(new Start(first.tile(), first.entering(), 0, leg.source != null ? leg.source : start),
                new Goal(beyond, last.leaving(), 0, leg.user != null ? leg.user : end), way);
        // Closer together, the splitter at the end may push items back into the way itself.
        return isBesideItself(path) || crossing(path) >= 0 ? null : path;
    }

    private Joint moved(Joint joint, Job job, Move move, Map<Section, Section> sections, Map<Section, int[]> numbers) {
        Section section = sections.get(joint.section());
        if (section == null) {
            return null;
        }
        int index = numbers.get(joint.section())[joint.index()];
        int beside = move.apply(joint.beside());
        if (index < section.first || index >= section.last || beside < 0) {
            return null;
        }
        Step step = section.steps.get(index);
        boolean isBeside = beside == grid.next(step.tile(), step.leaving().turned(joint.isBesideLeft() ? -1 : 1));
        return isBeside && !step.isUnderground() && !job.isSplit(step.tile()) && isFree(beside, false) ? new Joint(section, index, beside, joint.isBesideLeft()) : null;
    }

    private boolean isFree(int tile, boolean isPipe) {
        return grid.owner[tile] == RoutingGrid.FREE && (isPipe || grid.closedToBelts[tile] == RoutingGrid.FREE);
    }

    private boolean isFree(List<Step> way, int number, boolean isPipe) {
        for (Step step : way) {
            if (!isFree(step.tile(), isPipe) || !isFree(step.exit(), isPipe) || isPipe && !step.isUnderground() && grid.touchingPipe(number, step.tile()) != RoutingGrid.FREE) {
                return false;
            }
            for (int tile = step.tile(); step.isUnderground(); tile = grid.next(tile, step.leaving())) {
                if (grid.ownerBelow(isPipe, step.leaving(), tile) != RoutingGrid.FREE) {
                    return false;
                }
                if (tile == step.exit()) {
                    break;
                }
            }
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
        forgetPipes(job);
    }

    private static void forgetPipes(Job job) {
        job.pipes = null;
        job.pipePaths.clear();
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
        List<Goal> open = new ArrayList<>(goals);
        while (searches-- > 0) {
            Path path = finder.find(job.number, false, belt.undergroundDistance(), starts, open);
            if (path != null && isBesideItself(path)) {
                open.remove(path.goal());
                continue;
            }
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

    /** Whether the splitter at the end of a way would lead into the one at its start, or take the same place. */
    private boolean isBesideItself(Path path) {
        return path.start().origin() instanceof Joint start && path.goal().target() instanceof Joint end
                && (start.beside() == end.beside() || start.beside() == grid.next(end.beside(), end.step().leaving()));
    }

    /** @return a tile that the way needs twice, or -1 */
    int crossing(Path path) {
        Set<Integer> used = new HashSet<>();
        if (path.start().origin() instanceof Joint joint) {
            used.add(joint.beside());
        }
        if (path.goal().target() instanceof Joint joint) {
            used.add(joint.beside());
            used.add(grid.next(joint.beside(), joint.step().leaving()));
        }
        Set<Integer> belowRow = new HashSet<>();
        Set<Integer> belowColumn = new HashSet<>();
        for (Step step : path.steps()) {
            if (!used.add(step.tile())) {
                return step.tile();
            }
            if (step.isUnderground() && !used.add(step.exit())) {
                return step.exit();
            }
            // Two underground belts in one line that overlap would not find their ends, not even when one runs back.
            Set<Integer> below = step.leaving().dx != 0 ? belowRow : belowColumn;
            for (int tile = step.tile(); step.isUnderground(); tile = grid.next(tile, step.leaving())) {
                if (!below.add(tile)) {
                    return step.tile();
                }
                if (tile == step.exit()) {
                    break;
                }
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
            if (isOpenBehind(joint)) {
                goals.add(new Goal(joint.beside(), joint.step().leaving(), finder.cost(job.number, false, joint.beside()) + LATE_JOIN * joint.index(), joint));
            }
        }
        return goals;
    }

    /** Whether the splitter of a joint would not push items onto another belt. */
    private boolean isOpenBehind(Joint joint) {
        int behind = grid.next(joint.beside(), joint.step().leaving());
        return behind < 0 || grid.closedToBelts[behind] != RoutingGrid.BLOCK && grid.owner[behind] <= RoutingGrid.FREE;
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
            // Another splitter may lead here, which would then feed this one with its items.
            pushAwayBelts(job.number, joint.beside());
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
        for (int other = grid.closedToBelts[tile]; other > 0 && RoutingGrid.job(other) != number; other = grid.closedToBelts[tile]) {
            push(number, tile, other);
        }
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
                forgetPipes(job);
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
        forgetPipes(job);
        job.pipes = route;
        ItemNet net = job.fluid;
        List<List<Integer>> open = new ArrayList<>();
        trunks(net).forEach(t -> open.add(tiles(t)));
        if (open.isEmpty()) {
            return passThrough(job);
        }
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
            job.pipePaths.add(path);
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

    /** Leads a fluid that no machine here uses from one edge to the other. */
    private boolean passThrough(Job job) {
        searches--;
        Path path = finder.find(job.number, true, pipeReach, edgeStarts(job.fluid), edgeGoals());
        if (path == null || !isClear(job.pipes, path)) {
            return false;
        }
        layPipe(job.number, job.pipes, path, new ArrayList<>());
        job.pipePaths.add(path);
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

    /** @return whether all pipes of the job still belong together */
    private boolean takeOverPipes(Job old, Job job, Move move) {
        job.pipes = new Route(job.number, 0);
        Set<Integer> joined = new HashSet<>();
        trunks(job.fluid).forEach(t -> joined.addAll(tiles(t)));
        List<Integer> laid = new ArrayList<>();
        for (Path path : old.pipePaths) {
            List<Step> way = move.apply(path.steps(), new int[path.steps().size()]);
            if (way == null || !isFree(way, job.number, true)) {
                return false;
            }
            Step first = way.getFirst();
            Step last = way.getLast();
            int before = grid.next(first.tile(), first.entering().opposite());
            int beyond = grid.next(last.exit(), last.leaving());
            boolean isSupply = path.start().origin() == null;
            boolean isDelivery = path.goal().target() == null;
            if (!(isSupply ? first.tile() < grid.width : joined.contains(before)) || !(isDelivery ? beyond < 0 : joined.contains(beyond))) {
                return false;
            }
            Path moved = new Path(new Start(first.tile(), first.entering(), 0, path.start().origin()), new Goal(beyond, last.leaving(), 0, path.goal().target()), way);
            layPipe(job.number, job.pipes, moved, laid);
            joined.addAll(laid);
            job.pipePaths.add(moved);
        }
        return true;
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
        return build(site, false);
    }

    /**
     * @param site      where the blocks already stand
     * @param isPrecise whether each input tells what its own belt has to bring, instead of an equal share for all
     */
    List<ConstructedFactory.Port> build(BuildingSite site, boolean isPrecise) {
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
                route.inputs.forEach(t -> ports.add(new ConstructedFactory.Port(net.item, true, isPrecise && net.belt != null ? job.needed(route)
                        : net.supply / edges(net, r -> r.inputs), place(t).x(), place(t).y())));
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
