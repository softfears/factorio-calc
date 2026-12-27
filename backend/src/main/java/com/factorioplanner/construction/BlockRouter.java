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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Connects placed blocks with belts and pipes. A route may push others away; they look for a new way, and tiles that
 * many routes want become dearer until everyone has found a place.
 */
final class BlockRouter {

    private static final double NEEDED_BY_PIN = 5;
    private static final double PRICE_RISE = 1.5;
    /** Joining early leaves room on the belt for its users. */
    private static final double LATE_JOIN = 0.4;
    private static final int TRIES_PER_ROUTE = 5;

    /** Belts of one item that pass items on to each other, or all pipes of a fluid. */
    private record Job(List<BeltLine> lines, ItemNet fluid) {
    }

    /** A belt that can be tapped or joined on its straight parts. */
    private static final class Section {
        final List<Step> steps;
        /** Belts may join before this step, and leave after it. */
        int lastJoin = -1;
        int firstLeave = Integer.MAX_VALUE;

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
    private final Map<Integer, Route> routes = new HashMap<>();
    private final Deque<Integer> waiting = new ArrayDeque<>();

    BlockRouter(RoutingGrid grid, List<Block> blocks, Tile offset, List<BeltLine> lines, List<ItemNet> fluids, int pipeReach) {
        this.grid = grid;
        this.finder = new PathFinder(grid);
        this.blocks = blocks;
        this.offset = offset;
        this.pipeReach = pipeReach;
        blocks.forEach(b -> grid.add(b, offset));
        for (ItemNet fluid : fluids) {
            jobs.add(new Job(List.of(), fluid));
        }
        Set<BeltLine> followers = new HashSet<>();
        lines.stream().filter(l -> l.overflow != null).forEach(l -> followers.add(l.overflow));
        for (BeltLine line : lines) {
            if (!followers.contains(line)) {
                List<BeltLine> chain = new ArrayList<>();
                for (BeltLine l = line; l != null; l = l.overflow) {
                    chain.add(l);
                }
                jobs.add(new Job(chain, null));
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
        for (int i = 0; i < jobs.size(); i++) {
            if (jobs.get(i).fluid() != null) {
                int number = i + 1;
                trunks(jobs.get(i).fluid()).forEach(trunk -> tiles(trunk).forEach(t -> grid.addTrunk(t, number)));
            }
        }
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

    /** @return whether everything is connected */
    boolean route() {
        for (int i = 1; i <= jobs.size(); i++) {
            waiting.add(i);
        }
        int left = jobs.size() * TRIES_PER_ROUTE;
        double conflict = 4;
        while (!waiting.isEmpty()) {
            if (left-- == 0) {
                return false;
            }
            int number = waiting.poll();
            finder.setConflictCost(conflict);
            Route route = new Route();
            routes.put(number, route);
            Job job = jobs.get(number - 1);
            boolean isDone = job.fluid() != null ? connect(number, route, job.fluid()) : connect(number, route, job.lines());
            if (!isDone) {
                // Without room for the last branches the whole route has to run elsewhere.
                route.pieces.forEach(p -> grid.price[p.tile()] += PRICE_RISE);
                grid.remove(route);
                routes.remove(number);
                waiting.add(number);
            }
            conflict = Math.min(60, conflict * 1.03);
        }
        return true;
    }

    // --- belts -----------------------------------------------------------------------------------

    private boolean connect(int number, Route route, List<BeltLine> lines) {
        List<Section> mains = new ArrayList<>();
        Map<BeltLine, List<Pin>> open = new HashMap<>();
        for (int i = 0; i < lines.size(); i++) {
            BeltLine line = lines.get(i);
            List<Pin> sources = new ArrayList<>(line.sources);
            List<Pin> users = new ArrayList<>(line.users);
            boolean isSupplied = line.isSupplied;
            boolean isPassedOn = i > 0;
            List<Start> starts;
            if (!sources.isEmpty()) {
                Pin first = sources.stream().max(Comparator.comparingInt((Pin s) -> distance(s, users))).orElseThrow();
                sources.remove(first);
                starts = List.of(start(first));
            } else if (isSupplied) {
                starts = edgeStarts();
                isSupplied = false;
            } else if (isPassedOn) {
                starts = leaving(number, List.of(mains.get(i - 1)), line.net.belt);
                isPassedOn = false;
            } else {
                return false;
            }
            Tile from = grid.place(starts.getFirst().tile());
            Pin last = users.stream().max(Comparator.comparingInt((Pin u) -> distance(from, u))).orElse(null);
            Path path = findBelt(number, line.net.belt, starts, last == null ? edgeGoals() : goals(last));
            if (path == null) {
                return false;
            }
            users.remove(last);
            Section main = new Section(path);
            if (path.start().origin() instanceof Joint joint) {
                leave(number, route, joint, line.net.belt, true);
            }
            lay(number, route, line.net.belt, path);
            mains.add(main);
            while (!sources.isEmpty() || isSupplied || isPassedOn) {
                List<Start> more = new ArrayList<>();
                sources.forEach(s -> more.add(start(s)));
                if (more.isEmpty()) {
                    more.addAll(isSupplied ? edgeStarts() : leaving(number, List.of(mains.get(i - 1)), line.net.belt));
                }
                Path join = findBelt(number, line.net.belt, more, joining(number, main));
                if (join == null) {
                    return false;
                }
                if (join.start().origin() instanceof Pin pin) {
                    sources.remove(pin);
                } else if (join.start().origin() instanceof Joint joint) {
                    leave(number, route, joint, line.net.belt, true);
                    isPassedOn = false;
                } else {
                    isSupplied = false;
                }
                lay(number, route, line.net.belt, join);
                Joint at = (Joint) join.goal().target();
                split(number, route, at, line.net.belt, null);
                int behind = grid.next(at.beside(), at.step().leaving());
                if (behind >= 0) {
                    grid.close(number, route, behind);
                }
                main.lastJoin = Math.max(main.lastJoin, at.index());
            }
            if (last != null) {
                open.put(line, users);
            }
        }
        return deliver(number, route, lines, mains, open) && serve(number, route, lines, mains, open);
    }

    /** Splitters at both ends take tiles that the way itself must not use. */
    private Path findBelt(int number, Belt belt, List<Start> starts, List<Goal> goals) {
        List<Start> from = new ArrayList<>(starts);
        List<Goal> to = new ArrayList<>(goals);
        while (true) {
            Path path = finder.find(number, false, belt.undergroundDistance(), from, to);
            if (path == null) {
                return null;
            }
            Set<Integer> used = new HashSet<>();
            boolean isValid = true;
            if (path.start().origin() instanceof Joint joint) {
                used.add(joint.beside());
            }
            for (Step step : path.steps()) {
                isValid &= used.add(step.tile()) && (!step.isUnderground() || used.add(step.exit()));
            }
            if (path.goal().target() instanceof Joint joint) {
                isValid &= used.add(joint.beside()) && !used.contains(grid.next(joint.beside(), joint.step().leaving()));
            }
            if (isValid) {
                return path;
            }
            if (path.start().origin() instanceof Joint) {
                from.remove(path.start());
            } else {
                to.remove(path.goal());
            }
        }
    }

    /** What leaves the blueprint is what the machines have not taken, so it turns off before them. */
    private boolean deliver(int number, Route route, List<BeltLine> lines, List<Section> mains, Map<BeltLine, List<Pin>> open) {
        for (int i = 0; i < lines.size(); i++) {
            BeltLine line = lines.get(i);
            if (line.isDelivered && open.containsKey(line)) {
                Path path = findBelt(number, line.net.belt, leaving(number, List.of(mains.get(i)), line.net.belt), edgeGoals());
                if (path == null) {
                    return false;
                }
                leave(number, route, (Joint) path.start().origin(), line.net.belt, true);
                lay(number, route, line.net.belt, path);
            }
        }
        return true;
    }

    private boolean serve(int number, Route route, List<BeltLine> lines, List<Section> mains, Map<BeltLine, List<Pin>> open) {
        for (int i = 0; i < lines.size(); i++) {
            BeltLine line = lines.get(i);
            List<Pin> users = open.getOrDefault(line, List.of());
            List<Section> sections = new ArrayList<>(List.of(mains.get(i)));
            while (!users.isEmpty()) {
                List<Goal> goals = new ArrayList<>();
                users.forEach(u -> goals.addAll(goals(u)));
                Path path = findBelt(number, line.net.belt, leaving(number, sections, line.net.belt), goals);
                if (path == null) {
                    return false;
                }
                leave(number, route, (Joint) path.start().origin(), line.net.belt, false);
                lay(number, route, line.net.belt, path);
                sections.add(new Section(path));
                users.remove((Pin) path.goal().target());
            }
        }
        return true;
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

    private List<Start> edgeStarts() {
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
    private List<Joint> joints(int number, Section section, int from, int to) {
        List<Joint> joints = new ArrayList<>();
        for (int i = Math.max(section.first, from); i < Math.min(section.last, to); i++) {
            Step step = section.steps.get(i);
            if (step.isUnderground() || step.entering() != step.leaving() || isSplit(number, step.tile())) {
                continue;
            }
            for (int turn : new int[]{-1, 1}) {
                int beside = grid.next(step.tile(), step.leaving().turned(turn));
                if (beside >= 0 && finder.cost(number, false, beside) < Double.POSITIVE_INFINITY) {
                    joints.add(new Joint(section, i, beside, turn == -1));
                }
            }
        }
        return joints;
    }

    private boolean isSplit(int number, int tile) {
        return routes.get(number).pieces.stream().anyMatch(p -> p.tile() == tile && p.kind() == Kind.SPLITTER);
    }

    private List<Start> leaving(int number, List<Section> sections, Belt belt) {
        List<Start> starts = new ArrayList<>();
        for (Section section : sections) {
            for (Joint joint : joints(number, section, section.lastJoin + 1, section.steps.size())) {
                int first = grid.next(joint.beside(), joint.step().leaving());
                if (first >= 0) {
                    starts.add(new Start(first, joint.step().leaving(), finder.cost(number, false, joint.beside()) + 1, joint));
                }
            }
        }
        return starts;
    }

    private List<Goal> joining(int number, Section section) {
        List<Goal> goals = new ArrayList<>();
        for (Joint joint : joints(number, section, 0, section.firstLeave)) {
            int behind = grid.next(joint.beside(), joint.step().leaving());
            // The splitter would push items onto a belt there.
            boolean isOpen = behind < 0 || grid.closedToBelts[behind] != RoutingGrid.BLOCK && grid.owner[behind] <= RoutingGrid.FREE;
            if (isOpen) {
                goals.add(new Goal(joint.beside(), joint.step().leaving(), finder.cost(number, false, joint.beside()) + LATE_JOIN * joint.index(), joint));
            }
        }
        return goals;
    }

    /** @param isLeftover whether the new belt gets only what the old one does not take */
    private void leave(int number, Route route, Joint joint, Belt belt, boolean isLeftover) {
        split(number, route, joint, belt, !isLeftover ? null : joint.isBesideLeft() ? "right" : "left");
        joint.section().firstLeave = Math.min(joint.section().firstLeave, joint.index());
        if (isLeftover) {
            joint.section().lastJoin = Math.max(joint.section().lastJoin, joint.index());
        }
    }

    private void split(int number, Route route, Joint joint, Belt belt, String preferred) {
        pushAway(number, joint.beside());
        grid.split(number, route, joint.step().tile(), joint.beside(), belt, joint.step().leaving(), preferred);
    }

    private void lay(int number, Route route, Belt belt, Path path) {
        for (Step step : path.steps()) {
            pushAway(number, step.tile());
            pushAwayBelts(number, step.tile());
            if (step.isUnderground()) {
                pushAway(number, step.exit());
                pushAwayBelts(number, step.exit());
                pushAwayBelow(number, false, step);
                grid.put(number, route, new Piece(step.tile(), Kind.BELT_ENTRANCE, step.leaving(), belt, -1, null));
                grid.put(number, route, new Piece(step.exit(), Kind.BELT_EXIT, step.leaving(), belt, -1, null));
                grid.dig(number, route, false, step.leaving(), step.tile(), step.exit());
            } else {
                grid.put(number, route, new Piece(step.tile(), Kind.BELT, step.leaving(), belt, -1, null));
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
        if (other > 0 && other != number) {
            grid.price[tile] += PRICE_RISE;
            grid.remove(routes.remove(other));
            waiting.add(other);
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

    private boolean connect(int number, Route route, ItemNet net) {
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
            Path path = finder.find(number, true, pipeReach, isInput ? edgeStarts() : pipeStarts(joined), goals);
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
                grid.put(number, route, new Piece(step.tile(), Kind.UNDERGROUND_PIPE, step.leaving().opposite(), null, -1, null));
                grid.put(number, route, new Piece(step.exit(), Kind.UNDERGROUND_PIPE, step.leaving(), null, -1, null));
                grid.dig(number, route, true, step.leaving(), step.tile(), step.exit());
            } else {
                for (int other = grid.touchingPipe(number, step.tile()); other > 0; other = grid.touchingPipe(number, step.tile())) {
                    push(number, step.tile(), other);
                }
                grid.put(number, route, new Piece(step.tile(), Kind.PIPE, Direction.NORTH, null, -1, null));
                joined.add(step.tile());
            }
        }
        markEdges(route, path);
    }

    // --- result ----------------------------------------------------------------------------------

    /** @param site where the blocks already stand */
    List<ConstructedFactory.Port> build(BuildingSite site) {
        List<ConstructedFactory.Port> ports = new ArrayList<>();
        for (int number = 1; number <= jobs.size(); number++) {
            Route route = routes.get(number);
            Job job = jobs.get(number - 1);
            for (Piece piece : route.pieces) {
                Tile tile = place(piece.tile());
                switch (piece.kind()) {
                    case BELT -> site.beltTile(piece.belt(), tile, piece.direction());
                    case BELT_ENTRANCE, BELT_EXIT -> site.add(piece.belt().undergroundId(), tile, piece.direction(),
                            new PlacedEntity.UndergroundEnd(piece.kind() == Kind.BELT_ENTRANCE));
                    case SPLITTER -> site.splitter(piece.belt(), tile, place(piece.other()), piece.direction(), piece.preferred());
                    case PIPE -> site.pipe(tile);
                    case UNDERGROUND_PIPE -> site.add(BuildingSite.UNDERGROUND_PIPE, tile, piece.direction(), PlacedEntity.PLAIN);
                }
            }
            ItemNet net = job.fluid() != null ? job.fluid() : job.lines().getFirst().net;
            route.inputs.forEach(t -> ports.add(new ConstructedFactory.Port(net.item, true, net.supply, place(t).x(), place(t).y())));
            route.outputs.forEach(t -> ports.add(new ConstructedFactory.Port(net.item, false, net.delivery, place(t).x(), place(t).y())));
        }
        return ports.stream().map(p -> new ConstructedFactory.Port(p.itemId(), p.isInput(), p.perSecond()
                / ports.stream().filter(o -> o.itemId().equals(p.itemId()) && o.isInput() == p.isInput()).count(), p.x(), p.y())).toList();
    }

    private Tile place(int tile) {
        Tile place = grid.place(tile);
        return new Tile(place.x() - offset.x(), place.y() - offset.y());
    }
}
