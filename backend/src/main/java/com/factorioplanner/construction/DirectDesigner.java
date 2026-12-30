package com.factorioplanner.construction;

import com.factorioplanner.construction.BlockDesign.Arm;
import com.factorioplanner.construction.BlockDesign.Line;
import com.factorioplanner.construction.InserterChooser.Choice;
import com.factorioplanner.construction.RowDesigner.Load;
import com.factorioplanner.construction.RowDesigner.SideLoads;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Blocks in which inserters hand an item straight from the machine that makes it to the one that uses it, such as
 * cables to electronic circuits. The item then needs no belt at all.
 */
final class DirectDesigner {

    /** Free columns spread along a row to make room for poles. */
    private static final int MOST_SPARE_COLUMNS = 8;
    /** Part of the item that may be missing because machines do not divide evenly among rows. */
    private static final double ACCEPTED_SHORTAGE = 0.01;

    /** Belts and inserters on one side of a row. */
    private record Side(SideLoads loads, Choice choice) {

        int belts() {
            return loads.near() == null ? 0 : loads.far() == null ? 1 : 2;
        }
    }

    /** @param arms inserters that pass the item on, by maker */
    private record Handover(List<Integer> userColumns, List<List<Arm>> arms) {
    }

    private final RowDesigner designer;
    private final InserterChooser inserters;
    private final Pole pole;
    private final RowTask maker;
    private final RowTask user;
    private final String item;
    private final List<Side> makerSides;
    private final List<Side> userSides;

    DirectDesigner(RowDesigner designer, Pole pole, RowTask maker, RowTask user, String item) {
        this.designer = designer;
        this.inserters = designer.inserters();
        this.pole = pole;
        this.maker = maker;
        this.user = user;
        this.item = item;
        this.makerSides = sides(maker);
        this.userSides = sides(user);
    }

    /** Ways to serve everything but the item handed over from one side, those with the fewest belts first. */
    private List<Side> sides(RowTask task) {
        List<Side> sides = new ArrayList<>();
        for (int pairs = 0; pairs <= task.inputs().keySet().stream().filter(i -> !i.equals(item)).count() / 2; pairs++) {
            List<Load> loads = RowDesigner.loads(task, pairs, item);
            if (loads.size() > 2) {
                continue;
            }
            Load first = loads.isEmpty() ? null : loads.getFirst();
            Load second = loads.size() < 2 ? null : loads.get(1);
            Stream.of(new SideLoads(first, second), new SideLoads(second, first)).filter(s -> s.near() != null)
                    .forEach(s -> designer.choose(task, s).filter(c -> c.share() >= task.utilization() - 1e-9).ifPresent(c -> sides.add(new Side(s, c))));
        }
        sides.sort(Comparator.comparingInt(Side::belts).thenComparingInt(s -> s.choice().farCount()));
        return sides;
    }

    /** Makers in one of the rows, in proportion to its users. */
    private int makers(int rows, int index) {
        int makers = 0;
        int placed = 0;
        for (int row = 0; row <= index; row++) {
            placed += part(user.machines(), rows, row);
            int until = (int) Math.floor((double) placed * maker.machines() / user.machines() + 0.5);
            if (row == index) {
                return until - makers;
            }
            makers = until;
        }
        return 0;
    }

    /** @return the smallest number of blocks that hold all machines of both tasks */
    OptionalInt fewestBlocks(int widest) {
        return IntStream.rangeClosed(1, Math.min(maker.machines(), user.machines())).filter(c -> blocks(c, widest).isPresent()).findFirst();
    }

    /** @return blocks that hold all machines of both tasks, or nothing when they do not fit together this way */
    Optional<List<Block>> blocks(int count, int widest) {
        for (int rows = user.machines() >= 2 * count && maker.machines() >= 2 * count ? 2 : 1; rows > 0; rows--) {
            if (maker.machines() < rows * count || user.machines() < rows * count || shortage(rows * count) > ACCEPTED_SHORTAGE) {
                continue;
            }
            List<Block> blocks = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                List<int[]> counts = new ArrayList<>();
                for (int row = 0; row < rows; row++) {
                    counts.add(new int[]{makers(rows * count, i * rows + row), part(user.machines(), rows * count, i * rows + row)});
                }
                blocks.add(block(counts, widest));
            }
            if (blocks.stream().allMatch(Objects::nonNull)) {
                return Optional.of(blocks);
            }
        }
        return Optional.empty();
    }

    private static int part(int total, int parts, int index) {
        return total / parts + (index < total % parts ? 1 : 0);
    }

    private double shortage(int rows) {
        double made = 0;
        for (int i = 0; i < rows; i++) {
            // Rounding can leave a short row of users without any maker, and what the other rows have to spare never gets there.
            if (makers(rows, i) == 0) {
                return 1;
            }
            made += Math.min(makers(rows, i) * maker.fullRate(item, true), part(user.machines(), rows, i) * user.fullRate(item, false));
        }
        return 1 - made / (user.machines() * user.plannedRate(item, false));
    }

    /** @param counts makers and users in each row */
    private Block block(List<int[]> counts, int widest) {
        for (Side outer : makerSides) {
            for (Side inner : userSides) {
                for (int spare = 0; spare <= MOST_SPARE_COLUMNS; spare++) {
                    for (boolean isEven : new boolean[]{true, false}) {
                        Block block = block(counts, widest, outer, inner, spare, isEven);
                        if (block != null) {
                            return block;
                        }
                    }
                }
            }
        }
        return null;
    }

    private Block block(List<int[]> counts, int widest, Side outer, Side inner, int spare, boolean isEven) {
        boolean isDouble = counts.size() == 2;
        SideLoads mirrored = inner.loads().far() == null ? inner.loads() : new SideLoads(inner.loads().far(), inner.loads().near());
        Choice mirroredChoice = isDouble ? designer.choose(user, mirrored).filter(c -> c.share() >= user.utilization() - 1e-9).orElse(null) : null;
        if (isDouble && mirroredChoice == null) {
            return null;
        }
        int makerTop = outer.belts() + 1;
        int userTop = makerTop + maker.height() + 1;
        int middle = userTop + user.height() + 1;
        int lowerUserTop = middle + inner.belts() + 1;
        int lowerMakerTop = lowerUserTop + user.height() + 1;
        List<Line> lines = new ArrayList<>();
        lines(lines, maker, outer, makerTop - 2, -1, List.of(0));
        lines(lines, user, inner, middle, 1, isDouble ? List.of(0, 1) : List.of(1));
        if (isDouble) {
            lines(lines, maker, outer, lowerMakerTop + maker.height() + 1, 1, List.of(1));
        }
        List<Shelf> shelves = new ArrayList<>();
        for (int row = 0; row < counts.size(); row++) {
            boolean isUpper = row == 0;
            int makers = counts.get(row)[0];
            int users = counts.get(row)[1];
            int width = Math.max(makers * maker.width(), users * user.width()) + spare;
            RowSide towardsUser = isUpper ? RowSide.BOTTOM : RowSide.TOP;
            int top = isUpper ? makerTop : lowerMakerTop;
            Handover handover = width > widest ? null : handover(makers, users, width, towardsUser, top, isEven);
            if (handover == null) {
                return null;
            }
            List<Arm> feeding = designer.arms(maker, towardsUser.other(), outer.loads(), outer.choice(), top);
            shelves.add(new Shelf(maker, 0, top, outer.choice().share(), IntStream.range(0, makers).mapToObj(i ->
                    new Shelf.Stand(column(i, makers, width), Stream.concat(feeding.stream(), handover.arms().get(i).stream()).toList())).toList()));
            int userRow = isUpper ? userTop : lowerUserTop;
            List<Arm> serving = designer.arms(user, towardsUser, isUpper ? inner.loads() : mirrored, isUpper ? inner.choice() : mirroredChoice, userRow);
            shelves.add(new Shelf(user, 0, userRow, Math.min(inner.choice().share(), isDouble ? mirroredChoice.share() : 1), handover.userColumns().stream().map(c -> new Shelf.Stand(c, serving)).toList()));
        }
        Block block = Block.of(shelves, lines, pole);
        return block != null && block.lanes.stream().allMatch(DirectDesigner::isWithinLimits) ? block : null;
    }

    private static void lines(List<Line> lines, RowTask task, Side side, int near, int step, List<Integer> lanes) {
        lines.add(RowDesigner.line(task, side.loads().near(), near, lanes, 1));
        if (side.loads().far() != null) {
            lines.add(RowDesigner.line(task, side.loads().far(), near + step, lanes, 1));
        }
    }

    private static boolean isWithinLimits(Block.Lane lane) {
        return lane.line.items().stream().allMatch(i -> lane.plannedRate(i) <= lane.line.itemLimit() * TrackPlanner.USABLE_SHARE * (1 + 1e-9));
    }

    /** Makers are spread evenly over the width of the row. */
    private int column(int index, int count, int width) {
        return index * maker.width() + (width - count * maker.width()) * index / Math.max(1, count - 1);
    }

    /** @param isEven whether to spread the users evenly, which leaves room for poles, or to shift them to the left where possible */
    private Handover handover(int makers, int users, int width, RowSide side, int top, boolean isEven) {
        double needed = user.plannedRate(item, false);
        double each = needed * users / makers;
        List<List<Arm>> arms = Stream.generate(() -> (List<Arm>) new ArrayList<Arm>()).limit(makers).toList();
        List<Integer> columns = new ArrayList<>();
        Set<Integer> taken = new HashSet<>();
        int first = 0;
        for (int i = 0; i < users; i++) {
            Map<Integer, Double> amounts = new TreeMap<>();
            for (int m = 0; m < makers; m++) {
                double amount = Math.min((m + 1) * each, (i + 1) * needed) - Math.max(m * each, i * needed);
                if (amount > 1e-6 * needed) {
                    amounts.put(m, amount);
                }
            }
            int preferred = isEven ? (int) Math.floor((i + 0.5) * width / users - user.width() / 2.0 + 0.5) : 0;
            Integer column = IntStream.rangeClosed(first, width - (users - i) * user.width()).boxed()
                    .sorted(Comparator.comparingInt(c -> Math.abs(c - preferred)))
                    .filter(c -> pass(amounts, c, makers, width, side, top, taken, arms)).findFirst().orElse(null);
            if (column == null) {
                return null;
            }
            columns.add(column);
            first = column + user.width();
        }
        return new Handover(columns, arms);
    }

    /** @return whether all the makers can reach a user that stands at this column; only then their inserters are added */
    private boolean pass(Map<Integer, Double> amounts, int userColumn, int makers, int width, RowSide side, int top, Set<Integer> taken,
                         List<List<Arm>> arms) {
        Map<Integer, List<Arm>> added = new TreeMap<>();
        Set<Integer> used = new HashSet<>(taken);
        for (Map.Entry<Integer, Double> amount : amounts.entrySet()) {
            int left = column(amount.getKey(), makers, width);
            List<Integer> free = IntStream.range(Math.max(left, userColumn), Math.min(left + maker.width(), userColumn + user.width()))
                    .filter(c -> !used.contains(c)).boxed().toList();
            Choice choice = free.isEmpty() ? null : inserters.choose(amount.getValue(), 0, free.size(), false);
            if (choice == null || choice.share() < 1) {
                return false;
            }
            for (int column : free.subList(0, choice.nearCount())) {
                used.add(column);
                added.computeIfAbsent(amount.getKey(), m -> new ArrayList<>())
                        .add(new Arm(new RowInserter(choice.near(), side, column - left, true, null), top + side.row(1, maker.height())));
            }
        }
        taken.addAll(used);
        added.forEach((m, list) -> arms.get(m).addAll(list));
        return true;
    }
}
