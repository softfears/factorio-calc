package com.factorioplanner.construction;

import com.factorioplanner.construction.InserterChooser.Choice;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.logistics.LogisticsCalculator;
import com.factorioplanner.machine.FluidPort;
import com.factorioplanner.machine.Machine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/** Finds the best cross-section for a row: which item goes on which of the four belts beside the machines. */
final class RowDesigner {

    private static final int LARGEST_NUMBER_OF_BELTS = 4;
    /** Tiles beside a wide machine that a pole at its middle can power, to each side of the pole. */
    private static final int POWERED_BESIDE_POLE = 3;

    /** Items that share a belt. */
    private record Load(List<String> items, boolean isOutput) {

        double rate(RowTask task) {
            return items.stream().mapToDouble(i -> task.fullRate(i, isOutput)).sum();
        }
    }

    private record SideLoads(Load near, Load far) {
    }

    private record Candidate(int turns, Map<RowSide, SideLoads> sides, Map<RowSide, Choice> choices, double cost) {
    }

    private final InserterChooser inserters;

    RowDesigner(GameDataset dataset, LogisticsCalculator logistics) {
        this.inserters = new InserterChooser(dataset, logistics);
    }

    /** Whether four belts and the machine's pipe connections are enough for the recipe. */
    static boolean isPossible(RowTask task) {
        return task.outputs().size() + (task.inputs().size() + 1) / 2 <= LARGEST_NUMBER_OF_BELTS
                && task.fluids().stream().allMatch(f -> f.port() < ports(task.machine(), f).size());
    }

    private static List<FluidPort> ports(Machine machine, RowTask.Fluid fluid) {
        return fluid.isOutput() ? machine.fluidOutputs() : machine.fluidInputs();
    }

    /** Machines that the belts of one row can serve. */
    int largestRow(RowTask task, int widest) {
        RowDesign design = design(task, RowSide.BOTTOM);
        double most = task.machines();
        for (RowBelt belt : design.belts()) {
            for (String item : belt.items()) {
                double rate = task.plannedRate(item, belt.isOutput());
                if (rate > 0) {
                    most = Math.min(most, Math.floor(belt.itemLimit() * TrackPlanner.USABLE_SHARE / rate + 1e-9));
                }
            }
        }
        int machines = Math.max(1, (int) most);
        while (machines > 1 && design.width(machines) > widest) {
            machines--;
        }
        return machines;
    }

    /** @param outputSide side for the first product, which decides the lane it takes */
    RowDesign design(RowTask task, RowSide outputSide) {
        List<Candidate> candidates = new ArrayList<>();
        int fewestPairs = Math.max(0, task.inputs().size() + task.outputs().size() - LARGEST_NUMBER_OF_BELTS);
        for (int pairs = fewestPairs; pairs <= task.inputs().size() / 2; pairs++) {
            for (int turns = 0; turns < (task.fluids().isEmpty() ? 1 : 4); turns++) {
                arrange(task, turns, outputSide, loads(task, pairs), new Load[LARGEST_NUMBER_OF_BELTS], 0, candidates);
            }
            // Sharing a belt halves its capacity, so it only pays off when it brings more items within reach.
            if (candidates.stream().anyMatch(c -> c.choices().values().stream().allMatch(choice -> choice.share() >= 1))) {
                break;
            }
        }
        return create(task, candidates.stream().min(Comparator.comparingDouble(Candidate::cost)).orElseThrow());
    }

    /** @param pairs belts shared by two ingredients, the slowest ones first */
    private static List<Load> loads(RowTask task, int pairs) {
        List<Load> loads = new ArrayList<>();
        List<String> inputs = task.inputs().keySet().stream().sorted(Comparator.comparingDouble(task.inputs()::get)).toList();
        for (int i = 0; i < pairs; i++) {
            loads.add(new Load(List.of(inputs.get(2 * i), inputs.get(2 * i + 1)), false));
        }
        inputs.stream().skip(2L * pairs).forEach(i -> loads.add(new Load(List.of(i), false)));
        task.outputs().keySet().forEach(i -> loads.add(new Load(List.of(i), true)));
        return loads;
    }

    /** Tries every way to put the loads on the belts: top near, top far, bottom near, bottom far. */
    private void arrange(RowTask task, int turns, RowSide outputSide, List<Load> loads, Load[] places, int next, List<Candidate> found) {
        if (next == loads.size()) {
            evaluate(task, turns, outputSide, places).ifPresent(found::add);
            return;
        }
        for (int i = 0; i < places.length; i++) {
            if (places[i] == null) {
                places[i] = loads.get(next);
                arrange(task, turns, outputSide, loads, places, next + 1, found);
                places[i] = null;
            }
        }
    }

    private Optional<Candidate> evaluate(RowTask task, int turns, RowSide outputSide, Load[] places) {
        Map<RowSide, SideLoads> sides = new EnumMap<>(RowSide.class);
        sides.put(RowSide.TOP, new SideLoads(places[0], places[1]));
        sides.put(RowSide.BOTTOM, new SideLoads(places[2], places[3]));
        Map<RowSide, Choice> choices = new EnumMap<>(RowSide.class);
        double cost = 0;
        for (RowSide side : RowSide.values()) {
            SideLoads loads = sides.get(side);
            boolean filters = task.outputs().size() > 1;
            if (loads.far() != null && (loads.near() == null || !inserters.hasLongHanded()
                    || filters && loads.far().isOutput() && !inserters.canFilterFar())) {
                return Optional.empty();
            }
            Choice choice = inserters.choose(loads.near() == null ? 0 : loads.near().rate(task),
                    loads.far() == null ? 0 : loads.far().rate(task), freeOffsets(task, turns, side).size(),
                    filters && loads.near() != null && loads.near().isOutput());
            choices.put(side, choice);
            cost += 1e6 * Math.max(0, task.utilization() - choice.share()) + 1e3 * (1 - choice.share()) + choice.upgrade()
                    + 0.1 * choice.farCount() + (loads.far() == null ? 0 : 0.01 * loads.far().rate(task));
        }
        if (!task.outputs().isEmpty()) {
            String first = task.outputs().keySet().iterator().next();
            boolean asWanted = Arrays.stream(new Load[]{sides.get(outputSide).near(), sides.get(outputSide).far()})
                    .anyMatch(l -> l != null && l.isOutput() && l.items().contains(first));
            cost += asWanted ? 0 : 1e5;
        }
        cost += 10 * turnedPorts(task, turns).stream().filter(p -> p.side() == FluidPort.Side.EAST || p.side() == FluidPort.Side.WEST).count();
        return Optional.of(new Candidate(turns, sides, choices, cost));
    }

    private static List<FluidPort> turnedPorts(RowTask task, int turns) {
        return task.fluids().stream().map(f -> turnedPort(task, f, turns)).toList();
    }

    private static FluidPort turnedPort(RowTask task, RowTask.Fluid fluid, int turns) {
        return ports(task.machine(), fluid).get(fluid.port()).turned(turns, task.width());
    }

    /** Tiles beside a machine where an inserter fits and has power. */
    private static List<Integer> freeOffsets(RowTask task, int turns, RowSide side) {
        List<FluidPort> ports = turnedPorts(task, turns);
        int middle = task.width() / 2;
        boolean isWide = task.width() > 2 * POWERED_BESIDE_POLE;
        return IntStream.range(0, task.width())
                .filter(o -> ports.stream().noneMatch(p -> side.faces(p.side()) && p.offset() == o))
                .filter(o -> !isWide || o != middle && Math.abs(o - middle) <= POWERED_BESIDE_POLE).boxed().toList();
    }

    private RowDesign create(RowTask task, Candidate candidate) {
        List<RowBelt> belts = new ArrayList<>();
        List<RowInserter> placed = new ArrayList<>();
        double share = 1;
        Map<RowSide, Integer> depths = new EnumMap<>(RowSide.class);
        for (RowSide side : RowSide.values()) {
            SideLoads loads = candidate.sides().get(side);
            Choice choice = candidate.choices().get(side);
            share = Math.min(share, choice.share());
            RowBelt near = loads.near() == null ? null : belt(task, side, null, loads.near());
            RowBelt far = loads.far() == null ? null : belt(task, side, near, loads.far());
            depths.put(side, far != null ? 3 : near != null ? 2 : 1);
            List<Integer> offsets = freeOffsets(task, candidate.turns(), side);
            for (int i = 0; i < choice.nearCount() + choice.farCount(); i++) {
                boolean isNear = i < choice.nearCount();
                RowBelt belt = isNear ? near : far;
                placed.add(new RowInserter(isNear ? choice.near() : inserters.longHanded(), side, offsets.get(i), belt.isOutput(),
                        belt.isOutput() && task.outputs().size() > 1 ? belt.items().getFirst() : null));
            }
            belts.addAll(Stream.of(near, far).filter(Objects::nonNull).toList());
        }
        return new RowDesign(task, candidate.turns(), belts, fluids(task, candidate.turns(), depths), placed, share);
    }

    private static RowBelt belt(RowTask task, RowSide side, RowBelt inner, Load load) {
        Belt belt = load.items().stream().map(i -> task.belts().get(i)).max(Comparator.comparingDouble(Belt::itemsPerSecond)).orElseThrow();
        return RowBelt.create(side, inner, load.isOutput(), belt, load.items(), task.height());
    }

    private static List<RowFluid> fluids(RowTask task, int turns, Map<RowSide, Integer> depths) {
        List<RowFluid> fluids = new ArrayList<>();
        for (RowTask.Fluid fluid : task.fluids()) {
            FluidPort port = turnedPort(task, fluid, turns);
            RowSide side = port.side() == FluidPort.Side.SOUTH ? RowSide.BOTTOM : RowSide.TOP;
            int depth = depths.get(side);
            fluids.add(new RowFluid(fluid.item(), fluid.isOutput(), port, side, side.row(depth + 1, task.height()),
                    side.row(depth + 2, task.height())));
            depths.put(side, depth + 2);
        }
        return fluids;
    }
}
