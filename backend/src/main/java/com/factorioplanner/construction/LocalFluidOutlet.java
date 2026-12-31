package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Port;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** An accessible short tap for excess fluid beside a finished laboratory channel. */
final class LocalFluidOutlet {
    private static final int MAX_EXTENSION = 12;
    private static final int CLEAR = 3;
    private final BuildingSite site;

    LocalFluidOutlet(BuildingSite site) {
        this.site = site;
    }

    private record Option(Port port, List<Tile> pipes) {}

    Port place(Port source, List<Port> otherPorts) {
        Set<Tile> reserved = otherPorts.stream().flatMap(p -> IntStream.rangeClosed(0, CLEAR).mapToObj(p::ahead))
                .collect(Collectors.toSet());
        Tile origin = source.ahead(0);
        List<Option> options = new ArrayList<>(List.of(new Option(source, List.of())));
        for (int down = 1; down <= MAX_EXTENSION; down++) {
            List<Tile> stem = IntStream.rangeClosed(1, down).mapToObj(source::ahead).toList();
            Tile corner = stem.getLast();
            options.add(new Option(source.moved(0, down), stem));
            for (Direction side : List.of(Direction.WEST, Direction.EAST)) {
                for (int across = 0; across + down <= MAX_EXTENSION; across++) {
                    int length = across;
                    List<Tile> path = new ArrayList<>(stem);
                    IntStream.rangeClosed(1, length).mapToObj(i -> new Tile(corner.x() + i * side.dx, corner.y())).forEach(path::add);
                    Tile end = path.getLast();
                    options.add(new Option(new Port(source.itemId(), false, source.perSecond(), end.x(), end.y(),
                            side == Direction.WEST ? Edge.WEST : Edge.EAST), path));
                }
            }
        }
        return options.stream().sorted(Comparator.comparingInt(o -> o.pipes().size()))
                .filter(o -> o.pipes().stream().allMatch(t -> safe(t, origin, reserved)))
                .filter(o -> IntStream.rangeClosed(1, CLEAR).mapToObj(o.port()::ahead)
                        .allMatch(t -> site.isFree(t) && !reserved.contains(t) && !o.pipes().contains(t)))
                .findFirst().map(o -> {
                    o.pipes().forEach(site::pipe);
                    return o.port();
                }).orElse(null);
    }

    /** Do not accidentally join a different fluid network when adding a surface pipe. */
    private boolean safe(Tile tile, Tile source, Set<Tile> reserved) {
        if (!site.isFree(tile) || reserved.contains(tile)) {
            return false;
        }
        for (Direction direction : Direction.values()) {
            Tile near = tile.next(direction);
            if (!near.equals(source) && site.at(near).map(e -> e.name().equals(BuildingSite.PIPE)
                    || e.name().equals(BuildingSite.UNDERGROUND_PIPE) || e.name().equals(BuildingSite.PUMP)).orElse(false)) {
                return false;
            }
        }
        return true;
    }
}
