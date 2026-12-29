package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.SmeltingCentre.Bundle;
import com.factorioplanner.logistics.Belt;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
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

    private final BuildingSite site;
    private final Area factory;
    private final int pipeReach;
    private final Function<String, Belt> beltOf;
    private final List<Port> ports = new ArrayList<>();
    private final List<Port> own = new ArrayList<>();
    private final List<BuildWarnings.Station> stations = new ArrayList<>();

    /**
     * @param site   with the factory
     * @param beltOf belt of an input, {@code null} for fluids
     */
    SmeltingFront(BuildingSite site, Area factory, int pipeReach, Function<String, Belt> beltOf) {
        this.site = site;
        this.factory = factory;
        this.pipeReach = pipeReach;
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
    boolean build(List<Port> connections, List<Bundle> bundles) {
        List<Strand> strands = strands(connections, bundles);
        if (!strands.stream().filter(s -> s.port() != null).allMatch(s -> IntStream.range(factory.y(), s.port().y()).allMatch(y -> site.isFree(new Tile(s.port().x(), y))))) {
            return false;
        }
        connections.stream().filter(p -> p.edge() != Edge.NORTH).forEach(ports::add);

        // Lying on its side it is a stack of lines, the first one at the bottom, with ore coming from the west.
        BuildingSite lying = new BuildingSite();
        List<Port> entries = new ArrayList<>();
        int width = bundles.stream().flatMap(b -> b.lines().stream()).mapToInt(l -> l.width).max().orElseThrow();
        // One column stays free, so that the ends of the ore belts do not touch the splitters.
        int column = width + bundles.stream().mapToInt(Bundle::columns).max().orElseThrow();
        int[] rows = new int[strands.size()];
        int bottom = 0;
        for (int i = 0; i < rows.length; i++) {
            Strand strand = strands.get(i);
            if (strand.bundle() == null) {
                rows[i] = bottom - 1;
                pass(lying, strand, new Tile(-SmeltingCentre.ENTRY, rows[i]), new Tile(column + 1, rows[i]));
                entries.add(new Port(strand.port().itemId(), strand.port().isInput(), strand.port().perSecond(), -SmeltingCentre.ENTRY, rows[i], Edge.WEST));
                bottom = rows[i] - SmeltingCentre.LINE_GAP;
                continue;
            }
            for (SmeltingLine line : strand.bundle().lines()) {
                bottom -= line.height;
                line.moveTo(width - line.width, bottom);
                bottom -= SmeltingCentre.LINE_GAP;
                entries.addAll(line.build(lying, -SmeltingCentre.ENTRY));
                line.stations().forEach(stations::add);
            }
            rows[i] = collect(lying, strand.bundle(), column);
            bottom = Math.min(bottom, rows[i] - SmeltingCentre.LINE_GAP);
        }

        // Upright, what was in row y is in column -1 - y. Most belts go straight down when the middle one does.
        List<Integer> shifts = IntStream.range(0, rows.length).filter(i -> strands.get(i).port() != null)
                .mapToObj(i -> strands.get(i).port().x() + 1 + rows[i]).sorted().toList();
        int shift = shifts.isEmpty() ? factory.x() : shifts.get(shifts.size() / 2);
        int[] from = IntStream.of(rows).map(y -> shift - 1 - y).toArray();
        int beyond = Math.max(factory.right(), shift - bottom);
        int[] to = strands.stream().mapToInt(s -> s.port() == null ? beyond : s.port().x()).toArray();
        int[] heights = heights(strands, from, to);
        int top = factory.y() - Math.max(1, IntStream.of(heights).max().orElseThrow());
        int down = top - 1 - (column + 1);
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

    /** From west to east. Plates that leave the blueprint go out to the east. */
    private List<Strand> strands(List<Port> connections, List<Bundle> bundles) {
        Stream<Strand> passing = connections.stream().filter(p -> p.edge() == Edge.NORTH && bundles.stream().noneMatch(b -> b.want().port() == p))
                .map(p -> new Strand(p, null, beltOf.apply(p.itemId())));
        return Stream.concat(passing, bundles.stream().map(b -> new Strand(b.want().port(), b, b.want().belt())))
                .sorted(Comparator.comparingInt(s -> s.port() == null ? Integer.MAX_VALUE : s.port().x())).toList();
    }

    /** @param out where it leaves towards the factory */
    private void pass(BuildingSite lying, Strand strand, Tile in, Tile out) {
        if (strand.isPipe()) {
            SmeltingCentre.pipe(lying, in, out, pipeReach);
        } else if (strand.port().isInput()) {
            lying.belt(strand.belt(), in, out);
        } else {
            lying.belt(strand.belt(), out, in);
        }
    }

    /** Joins the lines and leads their belt out. @return the row in which it leaves */
    private static int collect(BuildingSite lying, Bundle bundle, int column) {
        Belt belt = bundle.want().belt();
        Tile last = bundle.lines().getLast().exit();
        if (bundle.lines().size() == 1) {
            SmeltingLine.straight(lying, belt, last.next(Direction.EAST), new Tile(column + 1, last.y()), Direction.EAST);
            return last.y();
        }
        int row = last.y() - 2;
        SmeltingCentre.rise(lying, bundle, column, row + 1);
        lying.belt(belt, new Tile(column, row), new Tile(column + 1, row));
        return row;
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
