package com.factorioplanner.construction;

import com.factorioplanner.construction.BeltLine.Pin;
import com.factorioplanner.construction.PathFinder.Path;
import com.factorioplanner.construction.PathFinder.Step;
import com.factorioplanner.construction.RoutingGrid.Route;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Belts of one item that pass items on to each other, or all pipes of a fluid. */
final class RouteJob {

    final int number;
    final List<BeltLine> lines;
    final ItemNet fluid;
    final List<Leg> legs = new ArrayList<>();
    Route pipes;
    final List<Path> pipePaths = new ArrayList<>();
    /** Routes laid so far; a new one gets a new number. */
    int count;

    RouteJob(int number, List<BeltLine> lines, ItemNet fluid) {
        this.number = number;
        this.lines = lines;
        this.fluid = fluid;
    }

    void forgetPipes() {
        pipes = null;
        pipePaths.clear();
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

    /** One way of a belt: from a block, from the edge or from another belt to a block, to the edge or to another belt. */
    static final class Leg {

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
    static final class Section {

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
    record Joint(Section section, int index, int beside, boolean isBesideLeft) {

        Step step() {
            return section.steps.get(index);
        }
    }
}
