package com.factorioplanner.construction;

import com.factorioplanner.construction.InserterChooser.Choice;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.logistics.Inserter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Laboratories below a finished factory. Each pair of packs has a belt that runs east above the laboratories and sends a
 * branch down between their columns. A laboratory stands between two such bundles and reaches one belt of a bundle with an
 * ordinary inserter and the other one with a long-handed inserter.
 */
final class LaboratoryField {

    /** A line above the laboratories: the belt, the other half of its splitters, and a free row for belts that dive. */
    private static final int HEADER = 3;
    private static final int BUNDLE = 2;
    /** Free columns between the belts that come from the factory and the first branch. */
    private static final int MARGIN = 4;

    /** Neighbouring belts from north to south, from west to east. The first line, which runs above the others, is the eastern one. */
    private record Bundle(List<Integer> lines, int left) {

        int column(int line) {
            return left + lines.size() - 1 - lines.indexOf(line);
        }

        int right() {
            return left + lines.size() - 1;
        }
    }

    /** @param west bundle on that side, or {@code null} */
    private record Column(RowTask task, int count, int left, Bundle west, Bundle east) {
    }

    private record Plan(List<Bundle> bundles, List<Column> columns, int right, int height) {
    }

    private final InserterChooser inserters;
    private final Pole pole;
    private final int pipeReach;
    private final Laboratories laboratories;
    private final List<PackLine> lines;
    private final List<BuildWarnings.Station> stations = new ArrayList<>();

    private BuildingSite site;

    LaboratoryField(InserterChooser inserters, Pole pole, int pipeReach, Laboratories laboratories) {
        this.inserters = inserters;
        this.pole = pole;
        this.pipeReach = pipeReach;
        this.laboratories = laboratories;
        this.lines = laboratories.lines();
    }

    /**
     * @param beltOf belt of an item that leaves the factory, {@code null} for fluids
     * @return the factory with its laboratories, or {@code null} when these poles cannot power them
     */
    CompactBuilder.Result attach(CompactBuilder.Result factory, Function<String, Belt> beltOf) {
        site = factory.site();
        PackChannel channel = new PackChannel(site, pipeReach);
        int top = channel.build(factory, laboratories, beltOf) + 1;
        // The easternmost belt turns first, so the ones west of it pass below.
        List<PackLine> order = lines.stream().sorted(Comparator.comparingInt((PackLine l) -> -channel.column(l))).toList();
        int start = channel.column(order.getFirst()) + MARGIN;
        int width = site.entities().stream().mapToInt(e -> e.left() + e.width()).max().orElse(start) - start;
        Plan plan = plan(start, width);
        for (int i = 0; i < order.size(); i++) {
            layLine(order, i, channel, plan, top);
        }
        List<PlacedEntity> consumers = new ArrayList<>();
        int bodies = top + HEADER * lines.size();
        plan.columns().forEach(c -> build(c, order, bodies, consumers));
        if (!new FieldPoles(site, pole).cover(consumers) || !new PowerGrid(site, pole).connect()) {
            return null;
        }
        return new CompactBuilder.Result(site, channel.ports(), Stream.concat(factory.stations().stream(), stations.stream()).toList(), factory.scarce());
    }

    /** Packs of which more arrive than the belts can bring. */
    List<PackLine> overloaded(Function<String, Double> perSecond) {
        return lines.stream().filter(l -> Stream.of(l.west(), l.east()).anyMatch(p -> p != null && perSecond.apply(p) > l.capacity() * 1.0001)).toList();
    }

    // --- arrangement -----------------------------------------------------------------------------

    /** About as wide as high, and not wider than the factory unless it has to be. */
    private Plan plan(int start, int width) {
        int highest = laboratories.tasks().stream().mapToInt(t -> height(t, t.machines())).max().orElseThrow();
        int lowest = laboratories.tasks().stream().mapToInt(t -> height(t, 1)).max().orElseThrow();
        Plan best = null;
        long least = Long.MAX_VALUE;
        for (int height = lowest; height <= highest; height++) {
            Plan plan = plan(start, columnsFor(height));
            int right = plan.right() - start;
            long cost = Math.max(right, plan.height()) + 2L * Math.max(0, right - width);
            if (cost < least) {
                least = cost;
                best = plan;
            }
        }
        return best;
    }

    /** Laboratories in every column when none may be higher. */
    private List<Column> columnsFor(int height) {
        List<Column> columns = new ArrayList<>();
        for (RowTask task : laboratories.tasks()) {
            int most = 1;
            while (most < task.machines() && height(task, most + 1) <= height) {
                most++;
            }
            int left = task.machines();
            for (int open = Math.ceilDiv(task.machines(), most); open > 0; open--) {
                int count = Math.ceilDiv(left, open);
                columns.add(new Column(task, count, 0, null, null));
                left -= count;
            }
        }
        return columns;
    }

    private Plan plan(int start, List<Column> kinds) {
        List<Bundle> bundles = new ArrayList<>();
        List<Column> columns = new ArrayList<>();
        int height = kinds.stream().mapToInt(c -> height(c.task(), c.count())).max().orElseThrow();
        boolean hasTwoBundles = lines.size() > BUNDLE;
        int x = start;
        if (hasTwoBundles) {
            bundles.add(bundle(0, x));
            x = bundles.getLast().right() + 1;
            for (Column kind : kinds) {
                Bundle west = bundles.getLast();
                Bundle east = bundle(bundles.size() % 2, x + kind.task().width() + 2);
                columns.add(new Column(kind.task(), kind.count(), x + 1, west, east));
                bundles.add(east);
                x = east.right() + 1;
            }
            return new Plan(bundles, columns, x, height);
        }
        for (int i = 0; i < kinds.size(); i += 2) {
            Column first = kinds.get(i);
            Bundle bundle = bundle(0, x + first.task().width() + 1);
            bundles.add(bundle);
            columns.add(new Column(first.task(), first.count(), x, null, bundle));
            x = bundle.right() + 1;
            if (i + 1 < kinds.size()) {
                Column second = kinds.get(i + 1);
                columns.add(new Column(second.task(), second.count(), x + 1, bundle, null));
                x += 1 + second.task().width();
            }
            // A column for the poles of the next pair of columns.
            x += pole.size() == 1 ? 0 : 1;
        }
        return new Plan(bundles, columns, x, height);
    }

    /** @param number 0 for the bundle with the first two lines, 1 for the rest */
    private Bundle bundle(int number, int left) {
        List<Integer> members = new ArrayList<>();
        for (int i = number * BUNDLE; i < Math.min(lines.size(), (number + 1) * BUNDLE); i++) {
            members.add(i);
        }
        return new Bundle(members, left);
    }

    // --- rows with room for poles ----------------------------------------------------------------

    /** Laboratories that stand together. Poles that take more than one tile need free rows between them. */
    private int together(RowTask task) {
        return pole.size() == 1 ? Integer.MAX_VALUE : Math.max(1, (int) (2 * pole.supplyDistance() - pole.size()) / task.height());
    }

    /** Row of a laboratory, counted from the first one; the first and the last group are half as high. */
    private int offset(RowTask task, int number) {
        int group = together(task);
        int gaps = group == Integer.MAX_VALUE ? 0 : (number + group - Math.max(1, group / 2)) / group;
        return number * task.height() + gaps * pole.size();
    }

    private int height(RowTask task, int count) {
        return offset(task, count - 1) + task.height();
    }

    // --- building --------------------------------------------------------------------------------

    private void layLine(List<PackLine> order, int number, PackChannel channel, Plan plan, int top) {
        PackLine line = order.get(number);
        Belt belt = line.belt();
        int row = top + HEADER * number;
        int from = channel.column(line);
        for (int y = channel.firstRow(line); y < row; y++) {
            site.beltTile(belt, new Tile(from, y), Direction.SOUTH);
        }
        List<Bundle> own = plan.bundles().stream().filter(b -> b.lines().contains(number)).toList();
        int last = own.getLast().column(number);
        List<Integer> splitters = own.stream().filter(b -> b != own.getLast()).map(b -> b.column(number) - 1).toList();
        for (int x = from; x < last; x++) {
            if (splitters.contains(x)) {
                site.splitter(belt, new Tile(x, row), new Tile(x, row + 1), Direction.EAST, null);
            } else {
                site.beltTile(belt, new Tile(x, row), Direction.EAST);
            }
        }
        site.beltTile(belt, new Tile(last, row), Direction.SOUTH);
        int bodies = top + HEADER * order.size();
        for (Bundle bundle : own) {
            int column = bundle.column(number);
            int bottom = bodies + plan.columns().stream().filter(c -> c.west() == bundle || c.east() == bundle)
                    .mapToInt(c -> height(c.task(), c.count())).max().orElseThrow();
            for (int y = row + 1; y < bottom; y++) {
                if (crosses(plan, order.size(), number, column, y + 1, top)) {
                    site.undergroundBelt(belt, new Tile(column, y), new Tile(column, y + 2));
                    y += 2;
                } else {
                    site.beltTile(belt, new Tile(column, y), Direction.SOUTH);
                }
            }
        }
    }

    /** Whether a lower line runs through the tile. */
    private static boolean crosses(Plan plan, int count, int number, int column, int y, int top) {
        int other = (y - top) / HEADER;
        return (y - top) % HEADER == 0 && other > number && other < count
                && plan.bundles().stream().anyMatch(b -> b.lines().contains(other) && b.column(other) >= column);
    }

    private void build(Column column, List<PackLine> order, int bodies, List<PlacedEntity> consumers) {
        RowTask task = column.task();
        List<Choice> choices = new ArrayList<>();
        for (Bundle bundle : new Bundle[]{column.west(), column.east()}) {
            if (bundle == null) {
                continue;
            }
            boolean isWest = bundle == column.west();
            int near = bundle.lines().get(isWest ? 0 : bundle.lines().size() - 1);
            int far = bundle.lines().get(isWest ? bundle.lines().size() - 1 : 0);
            // One tile stays free for a pole.
            Choice choice = inserters.choose(rate(task, order.get(near)), far == near ? 0 : rate(task, order.get(far)), task.height() - 1, false);
            // Packs that the present research does not need still have to be within reach.
            Choice complete = new Choice(choice.near(), Math.max(1, Math.min(choice.nearCount(), task.height() - 2)), far == near ? 0 : Math.max(1, choice.farCount()),
                    choice.nearShare(), choice.farShare(), choice.upgrade());
            choices.add(complete);
            int x = isWest ? column.left() - 1 : column.left() + task.width();
            for (int i = 0; i < column.count(); i++) {
                int top = bodies + offset(task, i);
                for (int arm = 0; arm < complete.nearCount() + complete.farCount(); arm++) {
                    Inserter inserter = arm < complete.nearCount() ? complete.near() : inserters.longHanded();
                    PlacedEntity placed = PlacedEntity.small(inserter.id(), new Tile(x, top + armRow(arm, task.height())),
                            isWest ? Direction.WEST : Direction.EAST, PlacedEntity.PLAIN);
                    site.add(placed);
                    consumers.add(placed);
                }
            }
        }
        for (int i = 0; i < column.count(); i++) {
            PlacedEntity laboratory = new PlacedEntity(task.machine().id(), column.left(), bodies + offset(task, i), task.width(), task.height(),
                    Direction.NORTH, new PlacedEntity.MachineWork(null, task.process().performance().setup()));
            site.add(laboratory);
            consumers.add(laboratory);
        }
        stations.add(new BuildWarnings.Station(task, choices.stream().mapToDouble(Choice::share).min().orElse(1)));
    }

    /** First both ends of the laboratory, where poles between laboratories reach them, then the tiles after the first. */
    private static int armRow(int arm, int height) {
        return arm == 0 ? 0 : arm == 1 ? height - 1 : arm - 1;
    }

    private static double rate(RowTask task, PackLine line) {
        return task.fullRate(line.west(), false) + (line.east() == null ? 0 : task.fullRate(line.east(), false));
    }
}
