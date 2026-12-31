package com.factorioplanner.construction;

import com.factorioplanner.construction.BeltLine.Pin;
import com.factorioplanner.construction.PathFinder.Goal;
import com.factorioplanner.construction.PathFinder.Path;
import com.factorioplanner.construction.PathFinder.Start;
import com.factorioplanner.construction.PathFinder.Step;
import com.factorioplanner.construction.RouteJob.Joint;
import com.factorioplanner.construction.RouteJob.Leg;
import com.factorioplanner.construction.RouteJob.Section;
import com.factorioplanner.construction.RoutingGrid.Kind;
import com.factorioplanner.construction.RoutingGrid.Piece;
import com.factorioplanner.construction.RoutingGrid.Route;
import com.factorioplanner.logistics.Belt;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

/** Lays the belts of one item: from its sources and the edge to a first belt, and from there a branch to each user. */
final class BeltRouter {

    /** Joining early leaves room on the belt for its users. */
    private static final double LATE_JOIN = 0.4;

    private final RouteBoard board;
    private final RoutingGrid grid;

    BeltRouter(RouteBoard board) {
        this.board = board;
        this.grid = board.grid;
    }

    /** Lays all belts of the job that are missing. */
    boolean connect(RouteJob job) {
        for (int i = 0; i < job.lines.size(); i++) {
            if (!connectMain(job, i) || !joinMain(job, i)) {
                return false;
            }
        }
        return deliver(job) && serve(job);
    }

    /** The first belt of a line, from its farthest source to its farthest user. */
    private boolean connectMain(RouteJob job, int i) {
        if (job.main(i) != null) {
            return true;
        }
        BeltLine line = job.lines.get(i);
        List<Start> starts;
        if (!line.sources.isEmpty()) {
            starts = List.of(start(line.sources.stream().max(Comparator.comparing(Pin::isRecoveredUranium)
                    .thenComparingInt(s -> distance(s, line.users))).orElseThrow()));
        } else if (line.isSupplied) {
            starts = board.edgeStarts(line);
        } else if (i > 0) {
            starts = leavingLeftover(job, job.main(i - 1).section);
        } else {
            return false;
        }
        if (starts.isEmpty()) {
            return false;
        }
        Tile from = board.place(starts.getFirst().tile());
        Pin last = line.users.stream().max(Comparator.comparingInt((Pin u) -> distance(from, u))).orElse(null);
        return lay(job, i, true, findBelt(job, line.net.belt, starts, last == null ? board.edgeGoals() : goals(last)), true);
    }

    /** Other sources, belts from outside and what the line before leaves run into the first belt. */
    private boolean joinMain(RouteJob job, int i) {
        BeltLine line = job.lines.get(i);
        Section main = job.main(i).section;
        while (true) {
            List<Leg> laid = job.legs.stream().filter(l -> l.line == i).toList();
            List<Start> starts = new ArrayList<>();
            line.sources.stream().filter(s -> laid.stream().noneMatch(l -> s.equals(l.source))).forEach(s -> starts.add(start(s)));
            if (starts.isEmpty()) {
                if (line.isSupplied && laid.stream().noneMatch(l -> l.isSupply)) {
                    starts.addAll(board.edgeStarts(line));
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
    private boolean deliver(RouteJob job) {
        for (int i = 0; i < job.lines.size(); i++) {
            BeltLine line = job.lines.get(i);
            int number = i;
            if (line.isDelivered && job.legs.stream().noneMatch(l -> l.line == number && l.isDelivery())
                    && !lay(job, i, false, findBelt(job, line.net.belt, leavingLeftover(job, job.main(i).section), board.edgeGoals()), true)) {
                return false;
            }
        }
        return true;
    }

    /** Every user gets a branch from the nearest belt of its line. */
    private boolean serve(RouteJob job) {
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
        return sections.stream().flatMap(s -> s.steps.stream()).mapToInt(s -> distance(board.place(s.exit()), user)).min().orElse(0);
    }

    /** Belts may leave after this step: before it others still run in, or the rest turns off that machines do not need. */
    private static int lastJoin(RouteJob job, Section section) {
        return job.legs.stream().mapToInt(l -> Math.max(l.end != null && l.end.section() == section ? l.end.index() : -1,
                l.isLeftover && l.start.section() == section ? l.start.index() : -1)).max().orElse(-1);
    }

    /** @param isLeftoverIncluded whether belts count that take only what others do not need */
    private static int firstLeave(RouteJob job, Section section, boolean isLeftoverIncluded) {
        return job.legs.stream().filter(l -> l.start != null && l.start.section() == section && (isLeftoverIncluded || !l.isLeftover))
                .mapToInt(l -> l.start.index()).min().orElse(Integer.MAX_VALUE);
    }

    /** The search does not remember its own way, which must not cross itself or the splitters at its ends. */
    private Path findBelt(RouteJob job, Belt belt, List<Start> starts, List<Goal> goals) {
        board.finder.allowAll();
        List<Goal> open = new ArrayList<>(goals);
        while (board.searches-- > 0) {
            Path path = board.finder.find(job.number, false, belt.undergroundDistance(), starts, open);
            if (path != null && isBesideItself(path)) {
                open.remove(path.goal());
                continue;
            }
            int crossing = path == null ? -1 : crossing(path);
            if (crossing < 0) {
                board.finder.allowAll();
                return path;
            }
            board.finder.forbid(crossing);
        }
        board.finder.allowAll();
        return null;
    }

    /** Whether the splitter at the end of a way would lead into the one at its start, or take the same place. */
    boolean isBesideItself(Path path) {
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

    private static int distance(Pin source, List<Pin> users) {
        return users.stream().mapToInt(u -> distance(source.lane().end(), u.lane().start())).max().orElse(0);
    }

    private int distance(Tile from, Pin user) {
        return distance(from, user.lane().start());
    }

    private static int distance(Tile a, Tile b) {
        return Math.abs(a.x() - b.x()) + Math.abs(a.y() - b.y());
    }

    private Start start(Pin source) {
        Direction direction = source.lane().direction();
        return new Start(board.at(source.lane().end().next(direction)), direction, 0, source);
    }

    private List<Goal> goals(Pin user) {
        int tile = board.at(user.lane().start());
        Direction direction = user.lane().direction();
        List<Goal> goals = new ArrayList<>(List.of(new Goal(tile, direction.turned(1), 0, user), new Goal(tile, direction.turned(-1), 0, user)));
        if (!user.lane().line.isShared()) {
            goals.add(new Goal(tile, direction, 0, user));
        }
        return goals;
    }

    /** Straight parts of a belt where a splitter fits, with the tile it needs beside the belt. */
    private List<Joint> joints(RouteJob job, Section section, int from, int to) {
        List<Joint> joints = new ArrayList<>();
        for (int i = Math.max(section.first, from); i < Math.min(section.last, to); i++) {
            Step step = section.steps.get(i);
            if (step.isUnderground() || step.entering() != step.leaving() || job.isSplit(step.tile())) {
                continue;
            }
            for (int turn : new int[]{-1, 1}) {
                int beside = grid.next(step.tile(), step.leaving().turned(turn));
                if (beside >= 0 && board.finder.cost(job.number, false, beside) < Double.POSITIVE_INFINITY) {
                    joints.add(new Joint(section, i, beside, turn == -1));
                }
            }
        }
        return joints;
    }

    private List<Start> leaving(RouteJob job, Section section, int from, int to) {
        List<Start> starts = new ArrayList<>();
        for (Joint joint : joints(job, section, from, to)) {
            int first = grid.next(joint.beside(), joint.step().leaving());
            if (first >= 0) {
                starts.add(new Start(first, joint.step().leaving(), board.finder.cost(job.number, false, joint.beside()) + 1, joint));
            }
        }
        return starts;
    }

    private List<Start> leavingLeftover(RouteJob job, Section section) {
        return leaving(job, section, lastJoin(job, section) + 1, firstLeave(job, section, false));
    }

    private List<Goal> joining(RouteJob job, Section section) {
        List<Goal> goals = new ArrayList<>();
        for (Joint joint : joints(job, section, 0, firstLeave(job, section, true))) {
            if (isOpenBehind(joint)) {
                goals.add(new Goal(joint.beside(), joint.step().leaving(), board.finder.cost(job.number, false, joint.beside()) + LATE_JOIN * joint.index(), joint));
            }
        }
        return goals;
    }

    /** Whether the splitter of a joint would not push items onto another belt. */
    boolean isOpenBehind(Joint joint) {
        int behind = grid.next(joint.beside(), joint.step().leaving());
        return behind < 0 || grid.closedToBelts[behind] != RoutingGrid.BLOCK && grid.owner[behind] <= RoutingGrid.FREE;
    }

    /** @return whether there was a way */
    boolean lay(RouteJob job, int line, boolean isMain, Path path, boolean isLeftover) {
        if (path == null) {
            return false;
        }
        Belt belt = job.lines.get(line).net.belt;
        Leg leg = new Leg(new Route(job.number, ++job.count), line, isMain, path, isLeftover);
        for (Joint joint : Stream.of(leg.start, leg.end).filter(Objects::nonNull).toList()) {
            board.pushAway(job.number, joint.beside());
            // Another splitter may lead here, which would then feed this one with its items.
            board.pushAwayBelts(job.number, joint.beside());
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
            board.pushAway(number, step.tile());
            board.pushAwayBelts(number, step.tile());
            if (step.isUnderground()) {
                board.pushAway(number, step.exit());
                board.pushAwayBelts(number, step.exit());
                board.pushAwayBelow(number, false, step);
                grid.put(route, new Piece(step.tile(), Kind.BELT_ENTRANCE, step.leaving(), belt));
                grid.put(route, new Piece(step.exit(), Kind.BELT_EXIT, step.leaving(), belt));
                grid.dig(route, false, step.leaving(), step.tile(), step.exit());
            } else {
                grid.put(route, new Piece(step.tile(), Kind.BELT, step.leaving(), belt));
            }
        }
        board.markEdges(route, path);
    }
}
