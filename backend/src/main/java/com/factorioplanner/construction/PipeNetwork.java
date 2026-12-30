package com.factorioplanner.construction;

import com.factorioplanner.machine.FluidPort;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/** The pipes of a finished factory, and the places where a pump can still get into them. */
final class PipeNetwork {

    private static final int PUMP_LENGTH = 2;
    /** Tiles around a pump in which a pole may stand. */
    private static final int POLE_RANGE = 8;

    /**
     * A place for a pump.
     *
     * @param removed pipes that it replaces
     * @param added   the pump, and the end of the underground pipe that it shortens
     * @param before  tile of the pipe that it takes from
     * @param behind  tile of the pipe that it fills
     */
    record Place(List<PlacedEntity> removed, List<PlacedEntity> added, PlacedEntity pump, Tile before, Tile behind) {
    }

    private final BuildingSite site;
    private final Pole pole;
    private final int pipeReach;
    private final Map<Tile, Set<Tile>> joined = new LinkedHashMap<>();
    /** Pipes at which something begins or ends. They have to stay where they are. */
    private final Set<Tile> ends = new HashSet<>();

    PipeNetwork(BuildingSite site, Pole pole, int pipeReach) {
        this.site = site;
        this.pole = pole;
        this.pipeReach = pipeReach;
        read();
    }

    /** The pipe that leads to a connection of a machine. */
    static Tile end(PlacedEntity machine, FluidPort connection) {
        FluidPort port = connection.turned(machine.direction().ordinal(), machine.width());
        return switch (port.side()) {
            case NORTH -> new Tile(machine.left() + port.offset(), machine.top() - 1);
            case SOUTH -> new Tile(machine.left() + port.offset(), machine.top() + machine.height());
            case WEST -> new Tile(machine.left() - 1, machine.top() + port.offset());
            case EAST -> new Tile(machine.left() + machine.width(), machine.top() + port.offset());
        };
    }

    void keep(Collection<Tile> tiles) {
        ends.addAll(tiles);
    }

    Set<Tile> tiles() {
        return joined.keySet();
    }

    private void read() {
        joined.clear();
        site.entities().stream().filter(PipeNetwork::isPipe).forEach(this::join);
    }

    /** All places for a pump that pushes from one of these tiles to a neighbour. Whether it gets power is not known yet. */
    Stream<Place> places(Set<Tile> network) {
        return network.stream().flatMap(tile -> joined.get(tile).stream().map(next -> place(tile, next))).filter(p -> p != null);
    }

    // --- pumps -----------------------------------------------------------------------------------

    /** A pump on the way from the first tile to the next one, or {@code null}. */
    private Place place(Tile from, Tile to) {
        PlacedEntity first = site.at(from).orElseThrow();
        PlacedEntity second = site.at(to).orElseThrow();
        Direction way = from.towards(to);
        if (!from.next(way).equals(to)) {
            return shortened(first, second, from, to, way);
        }
        Tile before = from.next(way.opposite());
        Tile behind = to.next(way);
        return isStraight(first, from) && isStraight(second, to) && leads(from, before) && leads(to, behind)
                ? new Place(List.of(first, second), List.of(pump(from, to, way)), pump(from, to, way), before, behind) : null;
    }

    private boolean isStraight(PlacedEntity pipe, Tile tile) {
        return pipe.name().equals(BuildingSite.PIPE) && joined.get(tile).size() == 2 && !ends.contains(tile);
    }

    private boolean leads(Tile tile, Tile next) {
        return joined.get(tile).contains(next);
    }

    /** The end of an underground pipe moves back by two tiles, and the pump stands where it was. */
    private Place shortened(PlacedEntity first, PlacedEntity second, Tile from, Tile to, Direction way) {
        Tile behind = to.next(way);
        Tile beside = to.next(way.opposite());
        Tile end = beside.next(way.opposite());
        if (joined.get(to).size() == 2 && leads(to, behind) && !ends.contains(to) && distance(from, end) > 0
                && site.isFree(beside) && site.isFree(end)) {
            PlacedEntity pump = pump(beside, to, way);
            return new Place(List.of(second), List.of(second.moved(end.x() - to.x(), end.y() - to.y()), pump), pump, end, behind);
        }
        Tile before = from.next(way.opposite());
        beside = from.next(way);
        end = beside.next(way);
        if (joined.get(from).size() == 2 && leads(from, before) && !ends.contains(from) && distance(end, to) > 0
                && site.isFree(beside) && site.isFree(end)) {
            PlacedEntity pump = pump(from, beside, way);
            return new Place(List.of(first), List.of(pump, first.moved(end.x() - from.x(), end.y() - from.y())), pump, before, end);
        }
        return surfacing(first, second, from, to, way);
    }

    /** In the middle of an underground pipe that comes up for the pump. */
    private Place surfacing(PlacedEntity first, PlacedEntity second, Tile from, Tile to, Direction way) {
        Tile end = from.next(way);
        while (distance(end, to) > PUMP_LENGTH + 1) {
            List<Tile> tiles = List.of(end, end.next(way), end.next(way).next(way), end.next(way).next(way).next(way));
            if (tiles.stream().allMatch(site::isFree)) {
                PlacedEntity pump = pump(tiles.get(1), tiles.get(2), way);
                return new Place(List.of(), List.of(second.moved(end.x() - to.x(), end.y() - to.y()), pump,
                        first.moved(tiles.getLast().x() - from.x(), tiles.getLast().y() - from.y())), pump, from, to);
            }
            end = end.next(way);
        }
        return null;
    }

    private static int distance(Tile from, Tile to) {
        return Math.abs(from.x() - to.x()) + Math.abs(from.y() - to.y());
    }

    private static PlacedEntity pump(Tile first, Tile second, Direction way) {
        return new PlacedEntity(BuildingSite.PUMP, Math.min(first.x(), second.x()), Math.min(first.y(), second.y()), way.dx == 0 ? 1 : 2, way.dx == 0 ? 2 : 1, way,
                PlacedEntity.PLAIN);
    }

    boolean hasPower(Place place) {
        return supply(place) != null;
    }

    /**
     * Puts the pump there and brings power to it from as far as needed.
     *
     * @return whether it worked; if not, nothing has changed
     */
    boolean buildWithPoles(Place place) {
        int standing = site.entities().size() - place.removed().size() + place.added().size();
        place.removed().forEach(site::remove);
        place.added().forEach(site::add);
        boolean isPowered = new PowerGrid(site, pole).supply(List.of(place.pump()));
        if (!isPowered) {
            List.copyOf(site.entities().subList(standing, site.entities().size())).forEach(site::remove);
            place.added().forEach(site::remove);
            place.removed().forEach(site::add);
        }
        read();
        return isPowered;
    }

    /** @return a new pole for the pump, nothing if one is near, or {@code null} if there is no room for any */
    private List<PlacedEntity> supply(Place place) {
        PlacedEntity pump = place.pump();
        List<PlacedEntity> poles = site.entities().stream().filter(e -> e.name().equals(pole.id())).toList();
        if (poles.stream().anyMatch(e -> pole.powers(new Tile(e.left(), e.top()), pump))) {
            return List.of();
        }
        Set<Tile> taken = new HashSet<>();
        place.added().forEach(e -> taken.addAll(e.tiles()));
        return new Area(pump.left() - POLE_RANGE, pump.top() - POLE_RANGE, 2 * POLE_RANGE, 2 * POLE_RANGE).tiles().map(pole::at)
                .filter(p -> pole.powers(new Tile(p.left(), p.top()), pump) && p.tiles().stream().allMatch(t -> site.isFree(t) && !taken.contains(t))
                        && poles.stream().anyMatch(q -> Math.hypot(p.centreX() - q.centreX(), p.centreY() - q.centreY()) <= pole.wireReach()))
                .findFirst().map(List::of).orElse(null);
    }

    void build(Place place) {
        List<PlacedEntity> poles = supply(place);
        place.removed().forEach(site::remove);
        place.added().forEach(site::add);
        poles.forEach(site::add);
        read();
    }

    // --- pipes -----------------------------------------------------------------------------------

    private static boolean isPipe(PlacedEntity entity) {
        return entity.name().equals(BuildingSite.PIPE) || entity.name().equals(BuildingSite.UNDERGROUND_PIPE);
    }

    private void join(PlacedEntity pipe) {
        Tile tile = new Tile(pipe.left(), pipe.top());
        Set<Tile> next = joined.computeIfAbsent(tile, t -> new LinkedHashSet<>());
        for (Direction direction : Direction.values()) {
            if (opens(tile, direction) && opens(tile.next(direction), direction.opposite())) {
                next.add(tile.next(direction));
            }
        }
        if (pipe.name().equals(BuildingSite.UNDERGROUND_PIPE)) {
            Direction down = pipe.direction().opposite();
            Tile other = tile;
            for (int i = 0; i < pipeReach; i++) {
                other = other.next(down);
                PlacedEntity found = site.at(other).orElse(null);
                if (found != null && found.name().equals(BuildingSite.UNDERGROUND_PIPE) && found.direction() == down) {
                    next.add(other);
                    return;
                }
            }
        }
    }

    private boolean opens(Tile tile, Direction direction) {
        return site.at(tile).filter(e -> e.name().equals(BuildingSite.PIPE) || e.name().equals(BuildingSite.UNDERGROUND_PIPE) && e.direction() == direction).isPresent();
    }

    /** @param without a place whose pump does not let anything through */
    Set<Tile> reachable(Tile start, Place without) {
        Set<Tile> closed = new HashSet<>();
        if (without != null) {
            without.removed().forEach(e -> closed.addAll(e.tiles()));
        }
        boolean isCut = without != null && without.removed().isEmpty();
        Set<Tile> reached = new LinkedHashSet<>();
        Deque<Tile> open = new ArrayDeque<>();
        // Where the pump stands beside the new end of an underground pipe, the pipe goes on from its other end.
        for (Tile first : joined.containsKey(start) ? List.of(start) : beyond(without)) {
            reached.add(first);
            open.add(first);
        }
        while (!open.isEmpty()) {
            Tile tile = open.poll();
            joined.get(tile).stream().filter(t -> !closed.contains(t) && !(isCut && tile.equals(without.behind()) && t.equals(without.before())) && reached.add(t)).forEach(open::add);
        }
        return reached;
    }

    private List<Tile> beyond(Place place) {
        PlacedEntity moved = place.removed().getFirst();
        Tile tile = new Tile(moved.left(), moved.top());
        return joined.get(tile).stream().filter(t -> distance(t, tile) > 1).toList();
    }
}
