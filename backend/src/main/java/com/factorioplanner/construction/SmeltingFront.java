package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.SmeltingCentre.Bundle;
import com.factorioplanner.logistics.Belt;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * A smelting centre above the inputs of a factory. Its lines stand upright side by side: ore comes in at the top and plates
 * leave at the bottom, right where the factory takes them. Other inputs pass between the lines. Everything keeps the order
 * of the inputs, so nothing ever has to cross.
 */
final class SmeltingFront {

    /**
     * One belt or pipe on its way to the factory.
     *
     * @param port   of the factory; {@code null} when the plates leave the blueprint
     * @param bundle furnaces for it; {@code null} for what only passes by
     * @param belt   {@code null} for a pipe
     */
    private record Strand(Port port, Bundle bundle, Belt belt) {

        boolean isPipe() {
            return belt == null;
        }
    }

    /** A pipe stops working when it spreads over more than 320 tiles. This leaves room for the way into the factory. */
    private static final int LONGEST_PIPE = 280;
    /** Tiles before the end of a pipe in which a pump can stand. */
    private static final int PUMP_RANGE = 40;

    private final BuildingSite site;
    private final Area factory;
    private final int pipeReach;
    private final Pole pole;
    private final Function<String, Belt> beltOf;
    private final List<Port> ports = new ArrayList<>();
    private final List<Port> own = new ArrayList<>();
    private final List<BuildWarnings.Station> stations = new ArrayList<>();

    /**
     * @param site   with the factory
     * @param beltOf belt of an input, {@code null} for fluids
     */
    SmeltingFront(BuildingSite site, Area factory, int pipeReach, Pole pole, Function<String, Belt> beltOf) {
        this.site = site;
        this.factory = factory;
        this.pipeReach = pipeReach;
        this.pole = pole;
        this.beltOf = beltOf;
    }

    /** Of the factory with its centre. */
    List<Port> ports() {
        return ports;
    }

    /** Of the centre alone. */
    List<Port> own() {
        return own;
    }

    List<BuildWarnings.Station> stations() {
        return stations;
    }

    /** @return whether the way to all inputs is free; if not, the site is of no use any more */
    boolean build(List<Port> connections, SmeltingStack.Arrangement arrangement) {
        List<Strand> strands = strands(connections, arrangement.bundles());
        if (!strands.stream().filter(s -> s.port() != null).allMatch(s -> IntStream.range(factory.y(), s.port().y()).allMatch(y -> site.isFree(new Tile(s.port().x(), y))))) {
            return false;
        }
        connections.stream().filter(p -> p.edge() != Edge.NORTH).forEach(ports::add);

        // Lying on its side it is a stack of lines, the first one at the bottom, with ore coming from the west.
        SmeltingStack stack = new SmeltingStack(arrangement);
        BuildingSite lying = stack.site();
        int[] rows = stack.rows();
        int out = SmeltingStack.COLUMN + 1;
        Set<Integer> passed = IntStream.range(0, rows.length).filter(i -> strands.get(i).bundle() == null).mapToObj(i -> rows[i]).collect(Collectors.toSet());
        List<Port> entries = new ArrayList<>(stack.entries());
        stations.addAll(stack.stations());
        for (int i = 0; i < rows.length; i++) {
            Strand strand = strands.get(i);
            if (strand.bundle() == null) {
                pass(lying, strand, new Tile(stack.left(), rows[i]), new Tile(out, rows[i]), passed);
                entries.add(new Port(strand.port().itemId(), strand.port().isInput(), strand.port().perSecond(), stack.left(), rows[i], Edge.WEST));
            }
        }
        entries.sort(Comparator.comparingInt(Port::y).reversed());

        // Upright, what was in row y is in column -1 - y. Most belts go straight down when the middle one does.
        List<Integer> shifts = IntStream.range(0, rows.length).filter(i -> strands.get(i).port() != null)
                .mapToObj(i -> strands.get(i).port().x() + 1 + rows[i]).sorted().toList();
        int shift = shifts.isEmpty() ? factory.x() : shifts.get(shifts.size() / 2);
        int[] from = IntStream.of(rows).map(y -> shift - 1 - y).toArray();
        int beyond = Math.max(factory.right(), shift - stack.top());
        int[] to = strands.stream().mapToInt(s -> s.port() == null ? beyond : s.port().x()).toArray();
        int[] heights = heights(strands, from, to);
        if (endsInBelt(connections)) {
            heights = IntStream.of(heights).map(h -> h == 0 ? 0 : h + 1).toArray();
        }
        int top = factory.y() - Math.max(1, IntStream.of(heights).max().orElseThrow());
        int down = top - 1 - out;
        lying.entities().forEach(e -> site.add(e.turned().turned().turned().moved(shift, down)));
        entries.stream().map(p -> p.turned().turned().turned().moved(shift, down)).forEach(p -> {
            ports.add(p);
            own.add(p);
        });
        for (int i = 0; i < from.length; i++) {
            lead(strands.get(i), from[i], top, factory.y() - heights[i], to[i]);
        }
        return true;
    }

    /**
     * Whether a belt just stops at the edge of the factory, like the last one between laboratories. One that goes sideways
     * right above would take its items.
     */
    private boolean endsInBelt(List<Port> connections) {
        return site.entities().stream().anyMatch(e -> e.top() == factory.y() && e.direction() == Direction.NORTH && e.name().endsWith("-belt")
                && connections.stream().noneMatch(p -> p.edge() == Edge.NORTH && p.x() == e.left()));
    }

    /** From west to east. Plates that leave the blueprint go out to the east. */
    private List<Strand> strands(List<Port> connections, List<Bundle> bundles) {
        Stream<Strand> passing = connections.stream().filter(p -> p.edge() == Edge.NORTH && bundles.stream().noneMatch(b -> b.want().port() == p))
                .map(p -> new Strand(p, null, beltOf.apply(p.itemId())));
        return Stream.concat(passing, bundles.stream().map(b -> new Strand(b.want().port(), b, b.want().belt())))
                .sorted(Comparator.comparingInt(s -> s.port() == null ? Integer.MAX_VALUE : s.port().x())).toList();
    }

    /**
     * @param out    where it leaves towards the factory
     * @param passed rows of all that passes by
     */
    private void pass(BuildingSite lying, Strand strand, Tile in, Tile out, Set<Integer> passed) {
        if (strand.isPipe()) {
            boolean isLong = out.x() - in.x() + factory.height() > LONGEST_PIPE;
            if (!isLong || !passWithPump(lying, strand.port().isInput(), in, out, passed)) {
                SmeltingCentre.pipe(lying, in, out, pipeReach);
            }
        } else if (strand.port().isInput()) {
            lying.belt(strand.belt(), in, out);
        } else {
            lying.belt(strand.belt(), out, in);
        }
    }

    /** The pump divides the pipe into two shorter ones. It stands close to the factory, where there is room for its pole. */
    private boolean passWithPump(BuildingSite lying, boolean isInput, Tile in, Tile out, Set<Integer> passed) {
        for (int x = out.x() - 2; x > Math.max(in.x(), out.x() - PUMP_RANGE); x--) {
            PlacedEntity pump = new PlacedEntity(BuildingSite.PUMP, x, in.y(), 2, 1, isInput ? Direction.EAST : Direction.WEST, PlacedEntity.PLAIN);
            int reach = (int) Math.ceil(pole.supplyDistance()) + pole.size();
            Tile supply = new Area(x - reach, in.y() - reach, 2 * reach + 2, 2 * reach + 1).tiles()
                    .filter(t -> pole.powers(t, pump) && pole.at(t).tiles().stream().allMatch(tile -> tile.x() < out.x() && !passed.contains(tile.y()) && lying.isFree(tile)))
                    .findFirst().orElse(null);
            if (supply != null) {
                SmeltingCentre.pipe(lying, in, new Tile(x - 1, in.y()), pipeReach);
                lying.add(pump);
                SmeltingCentre.pipe(lying, new Tile(x + 2, in.y()), out, pipeReach);
                lying.add(pole.at(supply));
                return true;
            }
        }
        return false;
    }

    /**
     * Rows above the factory in which the strands go sideways; zero for those that go straight down. Of those that go east,
     * the ones further east stay higher, and the other way round. An eastward and a westward one never meet, so they can
     * share a row.
     */
    private static int[] heights(List<Strand> strands, int[] from, int[] to) {
        int[] heights = new int[from.length];
        List<Integer> eastward = new ArrayList<>(IntStream.range(0, from.length).filter(i -> from[i] < to[i]).boxed().toList());
        List<Integer> westward = new ArrayList<>(IntStream.range(0, from.length).filter(i -> from[i] > to[i]).boxed().toList());
        Collections.reverse(westward);
        for (List<Integer> group : List.of(eastward, westward)) {
            int height = 0;
            // Pipes join others that they touch, also those of the factory.
            boolean isBesidePipe = true;
            for (int i : group) {
                boolean isPipe = strands.get(i).isPipe();
                height += isPipe || isBesidePipe && height > 0 ? 2 : 1;
                isBesidePipe = isPipe;
                heights[i] = height;
            }
        }
        return heights;
    }

    /** From the centre down to the given row, along it and down into the factory. */
    private void lead(Strand strand, int from, int top, int row, int to) {
        Port port = strand.port();
        if (port == null) {
            site.belt(strand.belt(), Stream.of(new Tile(from, top), new Tile(from, row), new Tile(to, row)).distinct().toArray(Tile[]::new));
            Port leaving = new Port(strand.bundle().want().plan().made(), false, strand.bundle().want().perSecond(), to, row, Edge.EAST);
            ports.add(leaving);
            own.add(leaving);
            return;
        }
        Tile end = new Tile(to, port.y() - 1);
        own.add(new Port(port.itemId(), !port.isInput(), port.perSecond(), end.x(), end.y(), Edge.SOUTH));
        if (strand.isPipe()) {
            if (from == to) {
                SmeltingCentre.pipe(site, new Tile(from, top), end, pipeReach);
                return;
            }
            Direction side = from < to ? Direction.EAST : Direction.WEST;
            Tile first = new Tile(from, row);
            Tile second = new Tile(to, row);
            site.pipe(first);
            site.pipe(second);
            if (row > top) {
                SmeltingCentre.pipe(site, new Tile(from, top), first.next(Direction.NORTH), pipeReach);
            }
            if (Math.abs(to - from) > 1) {
                SmeltingCentre.pipe(site, first.next(side), second.next(side.opposite()), pipeReach);
            }
            if (row < end.y()) {
                SmeltingCentre.pipe(site, second.next(Direction.SOUTH), end, pipeReach);
            }
            return;
        }
        if (port.isInput()) {
            belt(strand.belt(), new Tile(from, top), row, end, Direction.SOUTH);
        } else {
            belt(strand.belt(), end, row, new Tile(from, top), Direction.NORTH);
        }
    }

    /** Changes the column in the given row. The last tile already points onwards. */
    private void belt(Belt belt, Tile start, int row, Tile end, Direction direction) {
        if (start.x() == end.x()) {
            SmeltingLine.straight(site, belt, start, end, direction);
            return;
        }
        Tile corner = new Tile(end.x(), row);
        Direction side = start.towards(new Tile(end.x(), start.y()));
        SmeltingLine.straight(site, belt, start, new Tile(start.x(), row).next(direction.opposite()), direction);
        SmeltingLine.straight(site, belt, new Tile(start.x(), row), corner.next(side.opposite()), side);
        SmeltingLine.straight(site, belt, corner, end, direction);
    }
}
