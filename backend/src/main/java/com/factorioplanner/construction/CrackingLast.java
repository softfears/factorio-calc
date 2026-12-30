package com.factorioplanner.construction;

import com.factorioplanner.construction.BuildWarnings.Station;
import com.factorioplanner.construction.PlacedEntity.MachineWork;
import com.factorioplanner.machine.FluidPort;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Gives oil to the machines that need it before the rest gets cracked. In a common pipe everyone gets a share. As soon as
 * refineries have to wait, because some product is not taken as fast as planned, cracking uses up the heavy oil and too little is
 * left for lubricant. Then flying robot frames stop, utility science packs with them, laboratories take less of all
 * other packs, and refineries wait even more. A pump keeps the pipe behind it full whatever the level before it, so a pump on
 * the way to those machines gives them the first turn, without any wires.
 */
final class CrackingLast {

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
    private record Place(List<PlacedEntity> removed, List<PlacedEntity> added, PlacedEntity pump, Tile before, Tile behind) {
    }

    private record Choice(Place place, Set<Tile> served, int pipes) {
    }

    private final BuildingSite site;
    private final Pole pole;
    private final int pipeReach;
    private final Collection<String> cracking;
    private final Map<String, RowTask> tasks = new HashMap<>();
    /** What machines here make. Water comes from outside, as much as anyone wants. */
    private final Set<String> made = new HashSet<>();
    private final Map<Tile, Set<Tile>> joined = new LinkedHashMap<>();
    /** Tiles at which pipes give a fluid to crackers, to other machines, or get it from anywhere. */
    private final Set<Tile> crackers = new HashSet<>();
    private final Set<Tile> users = new LinkedHashSet<>();
    private final Set<Tile> others = new HashSet<>();

    /** @param cracking recipes that only use up what nobody else needs */
    CrackingLast(CompactBuilder.Result factory, Pole pole, int pipeReach, Collection<String> cracking) {
        this.site = factory.site();
        this.pole = pole;
        this.pipeReach = pipeReach;
        this.cracking = cracking;
        for (Station station : factory.stations()) {
            tasks.put(station.task().process().recipe().id() + station.task().machine().id(), station.task());
            station.task().fluids().stream().filter(RowTask.Fluid::isOutput).forEach(f -> made.add(f.item()));
        }
        site.entities().stream().filter(CrackingLast::isPipe).forEach(this::join);
        site.entities().forEach(this::readMachine);
        factory.ports().stream().map(p -> new Tile(p.x(), p.y())).forEach(others::add);
    }

    /** @return whether every machine that shares oil with crackers now comes first */
    boolean build() {
        site.reserveRooms();
        boolean isDone = true;
        Set<Tile> seen = new HashSet<>();
        for (Tile start : List.copyOf(users)) {
            Set<Tile> network = reachable(start, null);
            if (!seen.add(start) || network.stream().noneMatch(crackers::contains)) {
                continue;
            }
            Choice best = choose(network);
            while (best != null) {
                place(best.place());
                seen.addAll(best.served());
                best = choose(reachable(network.stream().filter(crackers::contains).findFirst().orElseThrow(), null));
            }
            isDone &= reachable(start, null).stream().noneMatch(crackers::contains);
        }
        site.releaseReserved();
        return isDone;
    }

    /** The pump that serves most machines, and the shortest pipe of those. */
    private Choice choose(Set<Tile> network) {
        if (network.stream().noneMatch(users::contains) || network.stream().noneMatch(crackers::contains)) {
            return null;
        }
        return network.stream().flatMap(tile -> joined.get(tile).stream().map(next -> place(tile, next))).filter(p -> p != null)
                .map(place -> {
                    Set<Tile> behind = reachable(place.behind(), place);
                    boolean isApart = behind.stream().noneMatch(t -> crackers.contains(t) || others.contains(t)) && !behind.contains(place.before());
                    return new Choice(place, isApart ? behind.stream().filter(users::contains).collect(HashSet::new, Set::add, Set::addAll) : Set.of(), behind.size());
                })
                .filter(c -> !c.served().isEmpty())
                .sorted(Comparator.comparingInt((Choice c) -> -c.served().size()).thenComparingInt(Choice::pipes)
                        .thenComparingInt(c -> c.place().pump().top()).thenComparingInt(c -> c.place().pump().left()))
                .filter(c -> supply(c.place()) != null).findFirst().orElse(null);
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
        return pipe.name().equals(BuildingSite.PIPE) && joined.get(tile).size() == 2 && !crackers.contains(tile) && !users.contains(tile) && !others.contains(tile);
    }

    private boolean leads(Tile tile, Tile next) {
        return joined.get(tile).contains(next);
    }

    /** The end of an underground pipe moves back by two tiles, and the pump stands where it was. */
    private Place shortened(PlacedEntity first, PlacedEntity second, Tile from, Tile to, Direction way) {
        Tile behind = to.next(way);
        Tile beside = to.next(way.opposite());
        Tile end = beside.next(way.opposite());
        if (joined.get(to).size() == 2 && leads(to, behind) && !users.contains(to) && !others.contains(to) && distance(from, end) > 0
                && site.isFree(beside) && site.isFree(end)) {
            PlacedEntity pump = pump(beside, to, way);
            return new Place(List.of(second), List.of(second.moved(end.x() - to.x(), end.y() - to.y()), pump), pump, end, behind);
        }
        Tile before = from.next(way.opposite());
        beside = from.next(way);
        end = beside.next(way);
        if (joined.get(from).size() == 2 && leads(from, before) && !crackers.contains(from) && !others.contains(from) && distance(end, to) > 0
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

    private void place(Place place) {
        List<PlacedEntity> poles = supply(place);
        place.removed().forEach(site::remove);
        place.added().forEach(site::add);
        poles.forEach(site::add);
        joined.clear();
        site.entities().stream().filter(CrackingLast::isPipe).forEach(this::join);
    }

    // --- pipes -----------------------------------------------------------------------------------

    private static boolean isPipe(PlacedEntity entity) {
        return entity.name().equals(BuildingSite.PIPE) || entity.name().equals(BuildingSite.UNDERGROUND_PIPE);
    }

    private void join(PlacedEntity pipe) {
        Tile tile = new Tile(pipe.left(), pipe.top());
        Set<Tile> ends = joined.computeIfAbsent(tile, t -> new LinkedHashSet<>());
        for (Direction direction : Direction.values()) {
            if (opens(tile, direction) && opens(tile.next(direction), direction.opposite())) {
                ends.add(tile.next(direction));
            }
        }
        if (pipe.name().equals(BuildingSite.UNDERGROUND_PIPE)) {
            Direction down = pipe.direction().opposite();
            Tile other = tile;
            for (int i = 0; i < pipeReach; i++) {
                other = other.next(down);
                PlacedEntity found = site.at(other).orElse(null);
                if (found != null && found.name().equals(BuildingSite.UNDERGROUND_PIPE) && found.direction() == down) {
                    ends.add(other);
                    return;
                }
            }
        }
    }

    private boolean opens(Tile tile, Direction direction) {
        return site.at(tile).filter(e -> e.name().equals(BuildingSite.PIPE) || e.name().equals(BuildingSite.UNDERGROUND_PIPE) && e.direction() == direction).isPresent();
    }

    /** @param without a place whose pump does not let anything through */
    private Set<Tile> reachable(Tile start, Place without) {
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

    private void readMachine(PlacedEntity entity) {
        if (!(entity.details() instanceof MachineWork work) || entity.width() != entity.height()) {
            return;
        }
        RowTask task = tasks.get(work.recipeId() + entity.name());
        if (task == null) {
            return;
        }
        for (RowTask.Fluid fluid : task.fluids()) {
            if (!made.contains(fluid.item())) {
                continue;
            }
            List<FluidPort> ports = fluid.isOutput() ? task.machine().fluidOutputs() : task.machine().fluidInputs();
            FluidPort port = ports.get(fluid.port()).turned(entity.direction().ordinal(), entity.width());
            Tile tile = switch (port.side()) {
                case NORTH -> new Tile(entity.left() + port.offset(), entity.top() - 1);
                case SOUTH -> new Tile(entity.left() + port.offset(), entity.top() + entity.height());
                case WEST -> new Tile(entity.left() - 1, entity.top() + port.offset());
                case EAST -> new Tile(entity.left() + entity.width(), entity.top() + port.offset());
            };
            (fluid.isOutput() ? others : cracking.contains(work.recipeId()) ? crackers : users).add(tile);
        }
    }
}
