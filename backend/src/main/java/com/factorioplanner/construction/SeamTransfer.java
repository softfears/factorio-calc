package com.factorioplanner.construction;

import com.factorioplanner.construction.PathFinder.Goal;
import com.factorioplanner.construction.PathFinder.Path;
import com.factorioplanner.construction.PathFinder.Start;
import com.factorioplanner.construction.PathFinder.Step;
import com.factorioplanner.construction.RouteJob.Joint;
import com.factorioplanner.construction.RouteJob.Leg;
import com.factorioplanner.construction.RouteJob.Section;
import com.factorioplanner.construction.RoutingGrid.Route;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Lays the belts and pipes of a factory again on a grid from which a seam has gone, as far as the seam has not torn them apart. */
final class SeamTransfer {

    private final RouteBoard board;
    private final RoutingGrid grid;
    private final BeltRouter belts;
    private final PipeRouter pipes;
    private final Move move;

    SeamTransfer(RoutingGrid from, Seam seam, RouteBoard board, BeltRouter belts, PipeRouter pipes) {
        this.board = board;
        this.grid = board.grid;
        this.belts = belts;
        this.pipes = pipes;
        this.move = new Move(from, board.grid, seam);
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
    int takeOver(RouteJob old, RouteJob job) {
        int torn = 0;
        if (old.fluid != null) {
            if (!takeOverPipes(old, job)) {
                if (job.pipes != null) {
                    grid.remove(job.pipes);
                }
                job.forgetPipes();
                torn = old.pipePaths.size();
            }
        } else {
            Map<Section, Section> sections = new IdentityHashMap<>();
            Map<Section, int[]> numbers = new IdentityHashMap<>();
            for (Leg leg : old.legs) {
                int[] steps = new int[leg.section.steps.size()];
                Path path = moved(leg, job, sections, numbers, steps);
                if (path == null) {
                    torn++;
                    continue;
                }
                belts.lay(job, leg.line, leg.isMain, path, leg.isLeftover);
                sections.put(leg.section, job.legs.getLast().section);
                numbers.put(leg.section, steps);
            }
        }
        if (torn > 0) {
            board.waiting.add(job);
        }
        return torn;
    }

    /** @return {@code null} if the belt cannot stay */
    private Path moved(Leg leg, RouteJob job, Map<Section, Section> sections, Map<Section, int[]> numbers, int[] steps) {
        List<Step> way = move.apply(leg.section.steps, steps);
        if (way == null) {
            return null;
        }
        Joint start = leg.start == null ? null : moved(leg.start, job, sections, numbers);
        Joint end = leg.end == null ? null : moved(leg.end, job, sections, numbers);
        if (leg.start != null && start == null || leg.end != null && (end == null || !belts.isOpenBehind(end)) || !board.isFree(way, job.number, false)) {
            return null;
        }
        Step first = way.getFirst();
        Step last = way.getLast();
        int beyond = grid.next(last.exit(), last.leaving());
        boolean isJoinedAtStart = leg.source != null ? first.tile() == board.at(leg.source.lane().end().next(leg.source.lane().direction()))
                : start != null ? first.tile() == grid.next(start.beside(), start.step().leaving()) : first.tile() < grid.width;
        boolean isJoinedAtEnd = leg.user != null ? beyond == board.at(leg.user.lane().start())
                : end != null ? beyond == end.beside() : beyond < 0;
        if (!isJoinedAtStart || !isJoinedAtEnd) {
            return null;
        }
        Path path = new Path(new Start(first.tile(), first.entering(), 0, leg.source != null ? leg.source : start),
                new Goal(beyond, last.leaving(), 0, leg.user != null ? leg.user : end), way);
        // Closer together, the splitter at the end may push items back into the way itself.
        return belts.isBesideItself(path) || belts.crossing(path) >= 0 ? null : path;
    }

    private Joint moved(Joint joint, RouteJob job, Map<Section, Section> sections, Map<Section, int[]> numbers) {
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
        return isBeside && !step.isUnderground() && !job.isSplit(step.tile()) && board.isFree(beside, false) ? new Joint(section, index, beside, joint.isBesideLeft()) : null;
    }

    /** @return whether all pipes of the job still belong together */
    private boolean takeOverPipes(RouteJob old, RouteJob job) {
        job.pipes = new Route(job.number, 0);
        Set<Integer> joined = new HashSet<>();
        pipes.trunks(job.fluid).forEach(t -> joined.addAll(pipes.tiles(t)));
        List<Integer> laid = new ArrayList<>();
        for (Path path : old.pipePaths) {
            List<Step> way = move.apply(path.steps(), new int[path.steps().size()]);
            if (way == null || !board.isFree(way, job.number, true)) {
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
            pipes.lay(job.number, job.pipes, moved, laid);
            joined.addAll(laid);
            job.pipePaths.add(moved);
        }
        return true;
    }
}
