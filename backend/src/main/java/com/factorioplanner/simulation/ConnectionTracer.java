package com.factorioplanner.simulation;

import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.recipe.Recipe;
import com.factorioplanner.simulation.ConnectionFault.Kind;
import com.factorioplanner.simulation.GameSimulation.LadenSide;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiPredicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * What can lie on each side of each belt tile and get into each machine. Items are followed from the supplies and the
 * machines along belts, inserters and pipes, without counting how much there is of them.
 */
final class ConnectionTracer {

    /** One side of a belt tile. */
    private record Side(BeltTile tile, int side) {
    }

    private final GameDataset dataset;
    private final Collection<Works> works;
    /** By tile, what lies on the left and on the right side. */
    private final Map<BeltTile, List<Set<String>>> carried = new LinkedHashMap<>();
    private final Map<Works, Set<String>> received = new HashMap<>();
    private final Map<BeltTile, List<Arm>> takers = new HashMap<>();
    private final Map<Works, List<Arm>> emptiers = new HashMap<>();
    private final Map<Chest, List<Arm>> unloaders = new HashMap<>();
    private final Map<Chest, Collection<Chest>> outlets = new HashMap<>();
    private final Map<Works, Set<Recipe>> recipes = new HashMap<>();
    private final Set<PipeNetwork> filled = new HashSet<>();
    private final Map<Chest, Set<String>> stored = new HashMap<>();
    private final Set<Works> ready = new HashSet<>();

    ConnectionTracer(GameDataset dataset, BeltNetwork belts, Plumbing plumbing, Storage storage, Collection<Works> works, List<Arm> arms) {
        this.dataset = dataset;
        this.works = works;
        for (Arm arm : arms) {
            if (arm.from.chest() != null) {
                unloaders.computeIfAbsent(arm.from.chest(), c -> new ArrayList<>()).add(arm);
            } else if (arm.from.belt() != null) {
                takers.computeIfAbsent(arm.from.belt(), t -> new ArrayList<>()).add(arm);
            } else {
                emptiers.computeIfAbsent(arm.from.works(), w -> new ArrayList<>()).add(arm);
            }
        }
        storage.pools().forEach(p -> outlets.put(p.chest(), p.outlets()));
        works.stream().filter(w -> w.process() != null).forEach(w -> recipes.put(w, Set.of(w.process().recipe())));
        plumbing.networks().stream().filter(n -> n.isEndless).forEach(filled::add);
        belts.tiles().stream().filter(t -> t.endlessItem != null).forEach(t -> {
            put(t, BeltTile.LEFT, t.endlessItem);
            if (!t.isHalfSupplied) {
                put(t, BeltTile.RIGHT, t.endlessItem);
            }
        });
        for (int before = -1; before != ready.size(); ) {
            before = ready.size();
            works.stream().filter(w -> !ready.contains(w) && canStart(w)).toList().forEach(this::makes);
        }
    }

    /** The player puts the first items into a machine that makes its own ingredients. */
    private boolean canStart(Works machine) {
        Set<String> made = recipesOf(machine).stream().flatMap(r -> r.products().stream()).map(p -> p.item()).collect(Collectors.toSet());
        return !made.isEmpty() && made.containsAll(missing(machine));
    }

    private Set<Recipe> recipesOf(Works machine) {
        return recipes.getOrDefault(machine, Set.of());
    }

    private void put(BeltTile start, int startSide, String item) {
        follow(new Side(start, startSide), item, (at, i) -> {
            if (!carried.computeIfAbsent(at.tile, t -> List.of(new HashSet<>(), new HashSet<>())).get(at.side).add(item)) {
                return false;
            }
            takers.getOrDefault(at.tile, List.of()).stream().filter(a -> takes(a, item)).forEach(a -> hand(a, item));
            return true;
        });
    }

    /** @param visit whether to go on from that side of a tile */
    private static void follow(Side start, String item, BiPredicate<Side, String> visit) {
        Deque<Side> open = new ArrayDeque<>(List.of(start));
        while (!open.isEmpty()) {
            Side at = open.pop();
            if (!visit.test(at, item)) {
                continue;
            }
            for (BeltTile exit : at.tile.splitter == null ? List.of(at.tile) : at.tile.splitter.exits(item)) {
                if (exit.next != null) {
                    open.push(new Side(exit.nextOnMap(), exit.isSideLoading ? exit.sideLane : at.side));
                }
            }
        }
    }

    private boolean takes(Arm arm, String item) {
        if (!arm.lets(item)) {
            return false;
        }
        Works target = arm.to.works();
        if (target == null) {
            return true;
        }
        return target.process() != null ? target.process().recipe().consumes(item)
                : dataset.recipes().stream().anyMatch(r -> target.machine.canRun(r) && r.consumes(item));
    }

    private void hand(Arm arm, String item) {
        if (arm.to.belt() != null) {
            put(arm.to.belt(), arm.dropLane, item);
        } else if (arm.to.chest() != null) {
            store(arm.to.chest(), item);
        } else if (received.computeIfAbsent(arm.to.works(), w -> new HashSet<>()).add(item)) {
            Works target = arm.to.works();
            if (target.process() == null) {
                dataset.recipes().stream().filter(r -> target.machine.canRun(r) && r.consumes(item)).findFirst()
                        .ifPresent(r -> recipes.computeIfAbsent(target, w -> new HashSet<>()).add(r));
            }
            if (target.isLaboratory()) {
                emptiers.getOrDefault(target, List.of()).stream().filter(a -> a.joinsLaboratories() && takes(a, item)).forEach(a -> hand(a, item));
            }
        }
    }

    /** Trains carry on what lies in a chest at a station. A local overflow chest can also feed a belt. */
    private void store(Chest chest, String item) {
        if (!chest.isAtStation() && !unloaders.containsKey(chest)) return;
        Set<String> items = stored.computeIfAbsent(chest, c -> new HashSet<>());
        if (items.add(item)) {
            if (!chest.isAtStation() && items.size() > 1) {
                throw new UnverifiedBlueprintException("Bufor z różnymi przedmiotami wymaga sprawdzenia w grze.");
            }
            Stream.concat(Stream.of(chest), outlets.getOrDefault(chest, List.of()).stream())
                    .flatMap(c -> unloaders.getOrDefault(c, List.of()).stream()).toList().forEach(a -> hand(a, item));
        }
    }

    private void makes(Works machine) {
        ready.add(machine);
        filled.addAll(machine.pipesOut.values());
        for (Recipe recipe : recipesOf(machine)) {
            if (machine.ejection != null) {
                recipe.products().forEach(p -> put(machine.ejection, BeltTile.LEFT, p.item()));
            }
            recipe.products().stream().map(p -> p.item()).filter(i -> !machine.pipesOut.containsKey(i))
                    .forEach(item -> emptiers.getOrDefault(machine, List.of()).stream().filter(a -> !a.joinsLaboratories() && takes(a, item))
                            .forEach(a -> hand(a, item)));
        }
    }

    private List<String> missing(Works machine) {
        return recipesOf(machine).stream().flatMap(r -> r.ingredients().stream()).map(i -> i.item())
                .filter(i -> machine.pipesIn.containsKey(i) ? !filled.contains(machine.pipesIn.get(i))
                        : !received.getOrDefault(machine, Set.of()).contains(i)).distinct().sorted().toList();
    }

    /** Machines that lack something, stations with the wrong cargo, and items that block a belt. */
    List<ConnectionFault> faults(Ammunition ammunition, Storage storage) {
        List<ConnectionFault> faults = new ArrayList<>();
        works.stream().filter(w -> !ammunition.isServedByRobots(w)).forEach(w -> addFault(w, faults));
        storage.pools().forEach(pool -> {
            TrainStations.Station station = pool.chest().station();
            Set<String> found = stored.getOrDefault(pool.chest(), Set.of());
            if (found.size() != 1 || station.item() != null && !found.contains(station.item())) {
                faults.add(new ConnectionFault(Kind.WRONG_CARGO, null, null,
                        Stream.concat(Stream.ofNullable(station.item()), found.stream().sorted()).toList(), station.left(), station.top()));
            }
        });
        carried.forEach((tile, sides) -> {
            for (int side : new int[]{BeltTile.LEFT, BeltTile.RIGHT}) {
                Set<String> items = sides.get(side);
                if (items.size() > 1) {
                    new TreeSet<>(items).stream().filter(item -> !isTakenFurtherOn(new Side(tile, side), item))
                            .forEach(item -> faults.add(new ConnectionFault(Kind.BLOCKS_THE_BELT, null, null,
                                    Stream.concat(Stream.of(item), items.stream().filter(i -> !i.equals(item)).sorted()).toList(), tile.at.x(), tile.at.y())));
                }
            }
        });
        return faults;
    }

    private void addFault(Works machine, List<ConnectionFault> faults) {
        Set<Recipe> own = recipesOf(machine);
        List<String> missing = missing(machine);
        Kind kind;
        if (own.size() > 1) {
            kind = Kind.GETS_A_MIXTURE;
        } else if (own.isEmpty()) {
            kind = Kind.GETS_NOTHING;
        } else if (missing.isEmpty()) {
            return;
        } else {
            kind = Kind.LACKS_INGREDIENTS;
        }
        faults.add(new ConnectionFault(kind, own.size() == 1 ? own.iterator().next().id() : null, machine.machine.id(), missing,
                machine.building.left(), machine.building.top()));
    }

    private boolean isTakenFurtherOn(Side start, String item) {
        Set<Side> seen = new HashSet<>();
        boolean[] isTaken = {false};
        follow(start, item, (at, i) -> {
            isTaken[0] |= at.tile.isDrain || takers.getOrDefault(at.tile, List.of()).stream().anyMatch(a -> takes(a, item));
            return !isTaken[0] && seen.add(at);
        });
        return isTaken[0];
    }

    /** Belts behind a gap in the layout stay out, as nothing gets there, and so do splitters and sides on which several items travel. */
    List<LadenSide> ladenBelts() {
        List<LadenSide> result = new ArrayList<>();
        carried.forEach((tile, sides) -> {
            for (int side : new int[]{BeltTile.LEFT, BeltTile.RIGHT}) {
                if (tile.splitter == null && sides.get(side).size() == 1) {
                    result.add(new LadenSide(tile.at.x(), tile.at.y(), side, sides.get(side).iterator().next()));
                }
            }
        });
        return result;
    }
}
