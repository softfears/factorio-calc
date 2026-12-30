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
import java.util.stream.DoubleStream;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/** Finds the best cross-section for a row: which item goes on which of the four belts beside the machines. */
final class RowDesigner {

    private static final int LARGEST_NUMBER_OF_BELTS = 4;
    /** Tiles beside a wide machine that a pole at its middle can power, to each side of the pole. */
    private static final int POWERED_BESIDE_POLE = 3;

    /** Items that share a belt. */
    record Load(List<String> items, boolean isOutput) {

        double rate(RowTask task) {
            return items.stream().mapToDouble(i -> task.fullRate(i, isOutput)).sum();
        }
    }

    record SideLoads(Load near, Load far) {
    }

    private record Candidate(int turns, Map<RowSide, SideLoads> sides, Map<RowSide, Choice> choices, double cost) {
    }

    /** Lets inserters catch up after a break, for example while belts fill up. */
    private static final double INSERTER_MARGIN = 1.25;

    private final InserterChooser inserters;
    private final List<String> cracking;

    RowDesigner(GameDataset dataset, LogisticsCalculator logistics) {
        this.inserters = new InserterChooser(dataset, logistics);
        this.cracking = dataset.content().defaults().conversionRecipes();
    }

    /** Whether the machines only use up what nobody else needs. */
    boolean isCracking(RowTask task) {
        return cracking.contains(task.process().recipe().id());
    }

    InserterChooser inserters() {
        return inserters;
    }

    /** Every cross-section that can keep up, from the one that needs the fewest tiles. Never empty. */
    List<BlockDesign> compactDesigns(RowTask task) {
        List<Candidate> candidates = new ArrayList<>();
        int fewestPairs = Math.max(0, task.inputs().size() + task.outputs().size() - LARGEST_NUMBER_OF_BELTS);
        List<BlockDesign> designs = new ArrayList<>();
        for (int pairs = fewestPairs; pairs <= task.inputs().size() / 2; pairs++) {
            List<Load> loads = loads(task, pairs);
            for (int turns = 0; turns < (task.fluids().isEmpty() ? 1 : 4); turns++) {
                arrange(task, turns, RowSide.BOTTOM, loads, new Load[LARGEST_NUMBER_OF_BELTS], 0, candidates);
            }
            if (task.fluids().isEmpty()) {
                arrangeDouble(task, loads, new Load[LARGEST_NUMBER_OF_BELTS], 0, designs);
            }
        }
        List<BlockDesign> singles = candidates.stream().map(c -> single(create(task, c))).toList();
        // Pipes that leave a machine sideways get in each other's way.
        int fewestSideways = singles.stream().mapToInt(RowDesigner::sidewaysPipes).min().orElse(0);
        singles.stream().filter(d -> sidewaysPipes(d) == fewestSideways).forEach(designs::add);
        double best = designs.stream().mapToDouble(d -> Math.min(d.share(), task.utilization())).max().orElseThrow();
        return designs.stream().filter(d -> d.share() >= Math.min(best, task.utilization()) - 1e-9)
                .sorted(Comparator.comparingDouble(BlockDesign::tilesPerMachine).thenComparingInt(d -> d.lines().size())).toList();
    }

    /** @return part of its full speed at which inserters and belts can keep a machine busy at best */
    double largestShare(RowTask task) {
        return compactDesigns(task).stream().mapToDouble(BlockDesign::share).max().orElseThrow();
    }

    /** The same for belts that serve nothing but one machine in every row. */
    private static double beltShare(RowTask task, List<BlockDesign.Line> lines) {
        return lines.stream().flatMapToDouble(l -> l.items().stream()
                .mapToDouble(i -> l.itemLimit() * TrackPlanner.USABLE_SHARE / (task.fullRate(i, l.isOutput()) * l.served()))).reduce(1, Math::min);
    }

    private static int sidewaysPipes(BlockDesign design) {
        return (int) design.fluids().stream().filter(p -> p.fluid().isBeside()).count();
    }

    private static BlockDesign single(RowDesign design) {
        RowTask task = design.task();
        List<BlockDesign.Pipe> pipes = new ArrayList<>();
        int top = 0;
        for (RowFluid fluid : design.fluids()) {
            int start = fluid.side().row(1, task.height());
            boolean isAlone = design.fluids().stream().filter(f -> f.side() == fluid.side()).count() == 1
                    && design.belts().stream().noneMatch(b -> b.side() == fluid.side()) && design.fluids().stream().noneMatch(RowFluid::isBeside);
            pipes.add(new BlockDesign.Pipe(fluid, start, isAlone ? start : fluid.exitRow(), isAlone ? start : fluid.trunkRow()));
            top = Math.min(top, pipes.getLast().trunkRow());
        }
        for (RowBelt belt : design.belts()) {
            top = Math.min(top, belt.row());
        }
        int shift = -top;
        List<BlockDesign.Arm> arms = design.inserters().stream()
                .map(i -> new BlockDesign.Arm(i, shift + i.side().row(1, task.height()))).toList();
        // An inserter drops on the far half: the right lane of a belt that moves east below it.
        List<BlockDesign.Line> lines = design.belts().stream().map(b -> new BlockDesign.Line(shift + b.row(), b.items(), b.isOutput(), b.belt(),
                List.of(b.side() == RowSide.BOTTOM ? 1 : 0), 1)).toList();
        return new BlockDesign(task, design.quarterTurns(), List.of(new BlockDesign.Row(shift, arms)), lines, pipes.stream()
                .map(p -> new BlockDesign.Pipe(p.fluid(), shift + p.startRow(), shift + p.exitRow(), shift + p.trunkRow())).toList(),
                Math.min(design.inserterShare(), beltShare(task, lines)));
    }

    /** Places: first and second belt between the rows, near and far belt on the outer sides. */
    private void arrangeDouble(RowTask task, List<Load> loads, Load[] places, int next, List<BlockDesign> found) {
        if (next == loads.size()) {
            createDouble(task, places).ifPresent(found::add);
            return;
        }
        for (int i = 0; i < places.length; i++) {
            if (places[i] == null) {
                places[i] = loads.get(next);
                arrangeDouble(task, loads, places, next + 1, found);
                places[i] = null;
            }
        }
    }

    private Optional<BlockDesign> createDouble(RowTask task, Load[] places) {
        Load first = places[0];
        Load second = places[1];
        SideLoads outer = new SideLoads(places[2], places[3]);
        if (first == null || outer.near() == null && outer.far() != null) {
            return Optional.empty();
        }
        SideLoads upperInner = new SideLoads(first, second);
        SideLoads lowerInner = second == null ? upperInner : new SideLoads(second, first);
        Optional<Choice> outerChoice = choose(task, outer);
        Optional<Choice> upperChoice = choose(task, upperInner);
        Optional<Choice> lowerChoice = choose(task, lowerInner);
        if (outerChoice.isEmpty() || upperChoice.isEmpty() || lowerChoice.isEmpty()) {
            return Optional.empty();
        }
        int height = task.height();
        int outerBelts = outer.near() == null ? -1 : outer.far() == null ? 1 : 2;
        int upperTop = outerBelts + 1;
        int middle = upperTop + height + 1;
        int lowerTop = middle + (second == null ? 1 : 2) + 1;
        List<BlockDesign.Line> lines = new ArrayList<>();
        lines.add(line(task, first, middle, List.of(0, 1), 2));
        if (second != null) {
            lines.add(line(task, second, middle + 1, List.of(0, 1), 2));
        }
        if (outer.near() != null) {
            lines.add(line(task, outer.near(), upperTop - 2, List.of(0), 1));
            lines.add(line(task, outer.near(), lowerTop + height + 1, List.of(1), 1));
        }
        if (outer.far() != null) {
            lines.add(line(task, outer.far(), upperTop - 3, List.of(0), 1));
            lines.add(line(task, outer.far(), lowerTop + height + 2, List.of(1), 1));
        }
        List<BlockDesign.Arm> upper = new ArrayList<>(arms(task, RowSide.TOP, outer, outerChoice.get(), upperTop));
        upper.addAll(arms(task, RowSide.BOTTOM, upperInner, upperChoice.get(), upperTop));
        List<BlockDesign.Arm> lower = new ArrayList<>(arms(task, RowSide.TOP, lowerInner, lowerChoice.get(), lowerTop));
        lower.addAll(arms(task, RowSide.BOTTOM, outer, outerChoice.get(), lowerTop));
        double share = DoubleStream.of(outerChoice.get().share(), upperChoice.get().share(), lowerChoice.get().share(), beltShare(task, lines)).min().orElseThrow();
        return Optional.of(new BlockDesign(task, 0, List.of(new BlockDesign.Row(upperTop, upper), new BlockDesign.Row(lowerTop, lower)), lines,
                List.of(), share));
    }

    /** Machines that mostly wait do not need inserters for their full speed. Faster and more inserters only cost the player more. */
    private static double wantedShare(RowTask task) {
        return Math.min(1, task.utilization() * INSERTER_MARGIN);
    }

    static BlockDesign.Line line(RowTask task, Load load, int row, List<Integer> lanes, int served) {
        return new BlockDesign.Line(row, load.items(), load.isOutput(), beltFor(task, load), lanes, served);
    }

    Optional<Choice> choose(RowTask task, SideLoads loads) {
        boolean filters = task.outputs().size() > 1;
        if (loads.far() != null && (!inserters.hasLongHanded() || filters && loads.far().isOutput() && !inserters.canFilterFar())) {
            return Optional.empty();
        }
        return Optional.of(inserters.choose(loads.near() == null ? 0 : loads.near().rate(task), loads.far() == null ? 0 : loads.far().rate(task),
                freeOffsets(task, 0, RowSide.TOP).size(), filters && loads.near() != null && loads.near().isOutput(), wantedShare(task)));
    }

    List<BlockDesign.Arm> arms(RowTask task, RowSide side, SideLoads loads, Choice choice, int top) {
        List<Integer> offsets = freeOffsets(task, 0, side);
        List<BlockDesign.Arm> arms = new ArrayList<>();
        for (int i = 0; i < choice.nearCount() + choice.farCount(); i++) {
            boolean isNear = i < choice.nearCount();
            Load load = isNear ? loads.near() : loads.far();
            arms.add(new BlockDesign.Arm(new RowInserter(isNear ? choice.near() : inserters.longHanded(), side, offsets.get(i), load.isOutput(),
                    load.isOutput() && task.outputs().size() > 1 ? load.items().getFirst() : null), top + side.row(1, task.height())));
        }
        return arms;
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

    private static List<Load> loads(RowTask task, int pairs) {
        return loads(task, pairs, null);
    }

    /**
     * @param pairs   belts shared by two ingredients, the slowest ones first
     * @param without item that needs no belt, or {@code null}
     */
    static List<Load> loads(RowTask task, int pairs, String without) {
        List<Load> loads = new ArrayList<>();
        List<String> inputs = task.inputs().keySet().stream().filter(i -> !i.equals(without)).sorted(Comparator.comparingDouble(task.inputs()::get)).toList();
        for (int i = 0; i < pairs; i++) {
            loads.add(new Load(List.of(inputs.get(2 * i), inputs.get(2 * i + 1)), false));
        }
        inputs.stream().skip(2L * pairs).forEach(i -> loads.add(new Load(List.of(i), false)));
        task.outputs().keySet().stream().filter(i -> !i.equals(without)).forEach(i -> loads.add(new Load(List.of(i), true)));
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
                    filters && loads.near() != null && loads.near().isOutput(), wantedShare(task));
            choices.put(side, choice);
            cost += 1e6 * Math.max(0, task.utilization() - choice.share()) + 1e3 * Math.max(0, wantedShare(task) - choice.share()) + choice.upgrade()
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
        return RowBelt.create(side, inner, load.isOutput(), beltFor(task, load), load.items(), task.height());
    }

    private static Belt beltFor(RowTask task, Load load) {
        return load.items().stream().map(i -> task.belts().get(i)).max(Comparator.comparingDouble(Belt::itemsPerSecond)).orElseThrow();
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
