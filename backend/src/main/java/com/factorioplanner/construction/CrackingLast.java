package com.factorioplanner.construction;

import com.factorioplanner.construction.BuildWarnings.Station;
import com.factorioplanner.construction.PlacedEntity.MachineWork;
import com.factorioplanner.machine.FluidPort;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Gives oil to the machines that need it before the rest gets cracked. In a common pipe everyone gets a share. As soon as
 * refineries have to wait, because some product is not taken as fast as planned, cracking uses up the heavy oil and too little is
 * left for lubricant. Then flying robot frames stop, utility science packs with them, laboratories take less of all
 * other packs, and refineries wait even more. A pump keeps the pipe behind it full whatever the level before it, so a pump on
 * the way to those machines gives them the first turn, without any wires.
 */
final class CrackingLast {

    private record Choice(PipeNetwork.Place place, Set<Tile> served, int pipes) {
    }

    private final BuildingSite site;
    private final List<ConstructedFactory.Port> ports;
    private final PipeNetwork pipes;
    private final Collection<String> cracking;
    private final Map<String, RowTask> tasks = new HashMap<>();
    /** What machines here make. Water comes from outside, as much as anyone wants. */
    private final Set<String> made = new HashSet<>();
    /** Tiles at which pipes give a fluid to crackers, to other machines, or get it from anywhere. */
    private final Set<Tile> crackers = new HashSet<>();
    private final Set<Tile> users = new LinkedHashSet<>();
    private final Set<Tile> others = new HashSet<>();

    /** @param cracking recipes that only use up what nobody else needs */
    CrackingLast(CompactBuilder.Result factory, Pole pole, int pipeReach, Collection<String> cracking) {
        this.site = factory.site();
        this.ports = factory.ports();
        this.cracking = cracking;
        for (Station station : factory.stations()) {
            tasks.put(station.task().process().recipe().id() + station.task().machine().id(), station.task());
            station.task().fluids().stream().filter(RowTask.Fluid::isOutput).forEach(f -> made.add(f.item()));
        }
        site.entities().forEach(this::readMachine);
        factory.ports().stream().map(p -> new Tile(p.x(), p.y())).forEach(others::add);
        this.pipes = new PipeNetwork(site, pole, pipeReach);
        Stream.of(crackers, users, others).forEach(pipes::keep);
    }

    /** @return whether every machine that shares oil with crackers now comes first */
    boolean build() {
        site.reserveRooms();
        site.reserve(ports.stream().flatMap(p -> Stream.of(p.ahead(1), p.ahead(2), p.ahead(3))).toList());
        boolean isDone = true;
        Set<Tile> seen = new HashSet<>();
        for (Tile start : List.copyOf(users)) {
            Set<Tile> network = pipes.reachable(start, null);
            if (!seen.add(start) || network.stream().noneMatch(crackers::contains)) {
                continue;
            }
            Choice best = choose(network);
            while (best != null) {
                pipes.build(best.place());
                seen.addAll(best.served());
                best = choose(pipes.reachable(network.stream().filter(crackers::contains).findFirst().orElseThrow(), null));
            }
            isDone &= pipes.reachable(start, null).stream().noneMatch(crackers::contains);
        }
        site.releaseReserved();
        return isDone;
    }

    /** The pump that serves most machines, and the shortest pipe of those. */
    private Choice choose(Set<Tile> network) {
        if (network.stream().noneMatch(users::contains) || network.stream().noneMatch(crackers::contains)) {
            return null;
        }
        return pipes.places(network)
                .map(place -> {
                    Set<Tile> behind = pipes.reachable(place.behind(), place);
                    boolean isApart = behind.stream().noneMatch(t -> crackers.contains(t) || others.contains(t)) && !behind.contains(place.before());
                    return new Choice(place, isApart ? behind.stream().filter(users::contains).collect(HashSet::new, Set::add, Set::addAll) : Set.of(), behind.size());
                })
                .filter(c -> !c.served().isEmpty())
                .sorted(Comparator.comparingInt((Choice c) -> -c.served().size()).thenComparingInt(Choice::pipes)
                        .thenComparingInt(c -> c.place().pump().top()).thenComparingInt(c -> c.place().pump().left()))
                .filter(c -> pipes.hasPower(c.place())).findFirst().orElse(null);
    }

    // --- machines --------------------------------------------------------------------------------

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
            Tile tile = PipeNetwork.end(entity, ports.get(fluid.port()));
            (fluid.isOutput() ? others : cracking.contains(work.recipeId()) ? crackers : users).add(tile);
        }
    }
}
