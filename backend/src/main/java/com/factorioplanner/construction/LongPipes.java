package com.factorioplanner.construction;

import com.factorioplanner.construction.BuildWarnings.Station;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.PipeNetwork.Place;
import com.factorioplanner.construction.PlacedEntity.MachineWork;
import com.factorioplanner.machine.FluidPort;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IntSummaryStatistics;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Pumps for pipes that spread too far. Since version 2.0 nothing flows any more in pipes that are joined without a pump and
 * take more than 320 tiles from one end to the other. Only a finished factory shows how far a pipe goes, because the way in from
 * the edge, the furnaces beside the factory and the defence around it all make it longer.
 */
final class LongPipes {

    /** Tiles in a row or a column that joined pipes may spread over. Checked in the game. */
    static final int LONGEST = 320;
    /** One pump moves this much per second, about as much as an offshore pump gives. */
    private static final double PUMP_PER_SECOND = 1200;
    private static final double NOTHING = 1e-6;
    /** Tiles that a pump has to take off a pipe that needs further pumps anyway. */
    private static final int LEAST_GAIN = 30;
    /** Tiles between places that are tried one after another. */
    private static final int APART = 6;
    private static final int MOST_TRIES = 25;
    /** The player's belts and pipes come through free land this far out. */
    private static final int WAY_OUT = 12;

    /**
     * @param longest   the longer one of the two pipes that a pump leaves
     * @param perSecond what flows through the pump
     * @param isBranch  whether the pipe behind the pump is short enough and reaches where the whole one ends
     */
    private record Cut(Place place, int longest, double perSecond, boolean isBranch) {

        boolean isTooMuch() {
            return perSecond > PUMP_PER_SECOND;
        }
    }

    private final BuildingSite site;
    private final List<Port> ports;
    private final PipeNetwork pipes;
    /** What machines and the player's pipes put into a pipe per second. */
    private final Map<Tile, Double> given = new HashMap<>();
    /** What they take out of it. */
    private final Map<Tile, Double> taken = new HashMap<>();
    /** The tile before each pump and the one that it fills. */
    private final Map<Tile, Tile> pumped = new HashMap<>();
    private boolean isSlowed;

    LongPipes(BuildingSite site, Collection<Station> stations, List<Port> ports, Pole pole, int pipeReach) {
        this.site = site;
        this.ports = ports;
        this.pipes = new PipeNetwork(site, pole, pipeReach);
        Map<String, RowTask> tasks = new HashMap<>();
        stations.forEach(s -> tasks.merge(key(s.task().process().recipe().id(), s.task().machine().id()), s.task(),
                (one, other) -> one.utilization() < other.utilization() ? other : one));
        site.entities().forEach(e -> readMachine(e, tasks));
        ports.forEach(p -> (p.isInput() ? given : taken).merge(new Tile(p.x(), p.y()), p.perSecond(), Double::sum));
        site.entities().stream().filter(e -> e.name().equals(BuildingSite.PUMP)).forEach(this::readPump);
        pipes.keep(given.keySet());
        pipes.keep(taken.keySet());
        pumped.forEach((before, behind) -> pipes.keep(List.of(before, behind)));
    }

    private static String key(String recipeId, String machineId) {
        return recipeId + " " + machineId;
    }

    private void readMachine(PlacedEntity entity, Map<String, RowTask> tasks) {
        if (!(entity.details() instanceof MachineWork work) || entity.width() != entity.height()) {
            return;
        }
        RowTask task = tasks.get(key(work.recipeId(), entity.name()));
        if (task == null) {
            return;
        }
        double crafts = task.process().performance().craftsPerSecond() * task.utilization();
        for (RowTask.Fluid fluid : task.fluids()) {
            List<FluidPort> connections = fluid.isOutput() ? task.machine().fluidOutputs() : task.machine().fluidInputs();
            Map<String, Double> perCraft = fluid.isOutput() ? task.process().production() : task.process().consumption();
            (fluid.isOutput() ? given : taken).merge(PipeNetwork.end(entity, connections.get(fluid.port())), perCraft.getOrDefault(fluid.item(), 0.0) * crafts, Double::sum);
        }
    }

    private void readPump(PlacedEntity pump) {
        Tile first = new Tile(pump.left(), pump.top());
        Tile last = new Tile(pump.left() + pump.width() - 1, pump.top() + pump.height() - 1);
        boolean isAhead = pump.direction() == Direction.EAST || pump.direction() == Direction.SOUTH;
        pumped.put((isAhead ? first : last).next(pump.direction().opposite()), (isAhead ? last : first).next(pump.direction()));
    }

    /** @return whether no pipe is too long any more */
    boolean build() {
        site.reserveRooms();
        site.reserve(ports.stream().flatMap(p -> p.wayOut(WAY_OUT)).toList());
        boolean isDone = true;
        Set<Tile> seen = new HashSet<>();
        for (Tile start : List.copyOf(pipes.tiles())) {
            if (seen.contains(start) || !pipes.tiles().contains(start)) {
                continue;
            }
            Set<Tile> network = pipes.reachable(start, null);
            while (length(network) > LONGEST) {
                Cut cut = divide(network);
                if (cut == null) {
                    isDone = false;
                    break;
                }
                pumped.put(cut.place().before(), cut.place().behind());
                pipes.keep(List.of(cut.place().before(), cut.place().behind()));
                Set<Tile> before = pipes.reachable(cut.place().before(), null);
                Set<Tile> behind = pipes.reachable(cut.place().behind(), null);
                network = length(before) > length(behind) ? before : behind;
            }
            seen.addAll(network);
        }
        site.releaseReserved();
        return isDone;
    }

    static int length(Collection<Tile> tiles) {
        IntSummaryStatistics columns = tiles.stream().mapToInt(Tile::x).summaryStatistics();
        IntSummaryStatistics rows = tiles.stream().mapToInt(Tile::y).summaryStatistics();
        return tiles.isEmpty() ? 0 : Math.max(columns.getMax() - columns.getMin(), rows.getMax() - rows.getMin()) + 1;
    }

    /** Tiles so far from the other end that they make the pipe too long. */
    private static Set<Tile> outermost(Collection<Tile> tiles) {
        IntSummaryStatistics columns = tiles.stream().mapToInt(Tile::x).summaryStatistics();
        IntSummaryStatistics rows = tiles.stream().mapToInt(Tile::y).summaryStatistics();
        return tiles.stream().filter(t -> t.x() - columns.getMin() >= LONGEST || columns.getMax() - t.x() >= LONGEST
                || t.y() - rows.getMin() >= LONGEST || rows.getMax() - t.y() >= LONGEST).collect(Collectors.toSet());
    }

    /** Builds the pump that leaves the shortest pipes, if possible one through which everything fits. */
    private Cut divide(Set<Tile> network) {
        int now = length(network);
        Set<Tile> outermost = outermost(network);
        List<Cut> cuts = pipes.places(network).map(place -> cut(network, outermost, place)).filter(Objects::nonNull)
                .sorted(Comparator.comparingInt(Cut::longest).thenComparingInt(c -> c.place().pump().top()).thenComparingInt(c -> c.place().pump().left())).toList();
        List<Cut> useful = cuts.stream().filter(c -> c.longest() <= LONGEST || c.longest() <= now - LEAST_GAIN).toList();
        Cut near = useful.stream().filter(c -> c.longest() <= LONGEST && !c.isTooMuch() && pipes.hasPower(c.place())).findFirst().orElse(null);
        if (near != null) {
            pipes.build(near.place());
            return near;
        }
        // Poles from further away take room and time, so they come second.
        return first(useful.stream().filter(c -> !c.isTooMuch()))
                // Too much for one pump flows before the branches, so each long branch gets its own.
                .or(() -> first(cuts.stream().filter(c -> c.isBranch() && !c.isTooMuch()).sorted(Comparator.comparingDouble(c -> -c.perSecond()))))
                .or(() -> first(useful.stream().filter(Cut::isTooMuch))).orElse(null);
    }

    /** Builds the first one that can get power. Places close to one that cannot are not tried. */
    private Optional<Cut> first(Stream<Cut> cuts) {
        List<PlacedEntity> tried = new ArrayList<>();
        for (Cut cut : (Iterable<Cut>) cuts::iterator) {
            PlacedEntity pump = cut.place().pump();
            if (tried.stream().anyMatch(p -> Math.abs(p.left() - pump.left()) + Math.abs(p.top() - pump.top()) < APART)) {
                continue;
            }
            if (pipes.buildWithPoles(cut.place())) {
                isSlowed |= cut.isTooMuch();
                return Optional.of(cut);
            }
            tried.add(pump);
            if (tried.size() == MOST_TRIES) {
                break;
            }
        }
        return Optional.empty();
    }

    /** Whether some pump has to move more than it can. */
    boolean isSlowed() {
        return isSlowed;
    }

    /** @return {@code null} when the pump would push the wrong way or something flows around it */
    private Cut cut(Set<Tile> network, Set<Tile> outermost, Place place) {
        Set<Tile> behind = pipes.reachable(place.behind(), place);
        if (behind.contains(place.before())) {
            return null;
        }
        Set<Tile> before = new HashSet<>(network);
        before.removeAll(behind);
        double needed = needed(behind, new HashSet<>());
        boolean isFed = before.stream().anyMatch(t -> given.containsKey(t) || pumped.containsValue(t));
        if (!isFed || needed < NOTHING) {
            return null;
        }
        boolean isBranch = length(behind) <= LONGEST && behind.stream().anyMatch(outermost::contains);
        return new Cut(place, Math.max(length(before), length(behind)), needed, isBranch);
    }

    /** What these pipes take more than they get themselves, with everything that further pumps take from them. */
    private double needed(Set<Tile> network, Set<Tile> seen) {
        double sum = 0;
        for (Tile tile : network) {
            sum += taken.getOrDefault(tile, 0.0) - given.getOrDefault(tile, 0.0);
            Tile next = pumped.get(tile);
            if (next != null && seen.add(next)) {
                sum += needed(pipes.reachable(next, null), seen);
            }
        }
        return Math.max(0, sum);
    }
}
