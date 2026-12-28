package com.factorioplanner.construction;

import com.factorioplanner.construction.InserterChooser.Choice;
import com.factorioplanner.construction.PlacedEntity.InserterFilter;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.production.BeaconPattern;
import com.factorioplanner.production.LaboratoryScheme;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Laboratories in rows between bundles of at most two belts.
 *
 * <p>Each pair of packs has a belt that runs east above the laboratories and sends a branch down into the bundles. The
 * laboratory beside a bundle reaches the nearer belt with an ordinary inserter and the other one with a long-handed
 * inserter. In a chain of several laboratories the inserters between them pass on what the next ones need.
 */
final class LaboratoryRows extends LaboratoryLayout {

    private static final int BUNDLE = BeaconPattern.BUNDLE;
    /** The splitter for the first branch stands before it. */
    private static final int MARGIN = 1;

    /** Neighbouring belts from north to south, from west to east. The first line, which runs above the others, is the eastern one. */
    private record Bundle(List<Integer> lines, int left, int width) {

        int column(int line) {
            return right() - lines.indexOf(line);
        }

        int right() {
            return left + width - 1;
        }
    }

    /**
     * Rows of laboratories below each other.
     *
     * @param count laboratories in all of them; only the last row may have fewer than the chain is long
     * @param west  bundle on that side, or {@code null}
     */
    private record Column(RowTask task, int count, int rows, int left, Bundle west, Bundle east) {
    }

    private record Plan(List<Bundle> bundles, List<Column> columns, int right, int height) {
    }

    private final int chain;
    /** Tiles between the laboratories of a chain. */
    private final int gap;
    /** Rows of laboratories between two rows of beacons. */
    private final int rowsBetweenBeacons;
    private final Plan plan;

    LaboratoryRows(Laboratories laboratories, InserterChooser inserters, Pole pole, Beacons beacons, int width) {
        super(laboratories, inserters, pole, beacons);
        LaboratoryScheme scheme = laboratories.scheme();
        this.chain = scheme.chain();
        this.gap = beacons == null ? 1 : beacons.pattern().gap();
        this.rowsBetweenBeacons = scheme.rowsBetweenBeacons();
        this.plan = plan(width);
    }

    @Override
    int width() {
        return plan.right();
    }

    @Override
    int height() {
        return bodies() + plan.height();
    }

    @Override
    void build(List<PackLine> order) {
        for (int i = 0; i < order.size(); i++) {
            layLine(order, i);
        }
        plan.columns().forEach(c -> build(c, order));
        if (beacons != null) {
            addBeacons();
        }
    }

    private int lines() {
        return laboratories.lines().size();
    }

    /** First row below the lines. */
    private int bodies() {
        return LaboratoryField.HEADER * lines();
    }

    /** With more belts than one bundle holds, each end of a chain brings other packs. */
    private boolean hasTwoKinds() {
        return lines() > BUNDLE;
    }

    /** Whether chains stand between two bundles, or else on both sides of one. */
    private boolean isBetweenBundles() {
        return hasTwoKinds() || beacons != null;
    }

    // --- arrangement -----------------------------------------------------------------------------

    /** About as wide as high, and not wider than the factory unless it has to be. */
    private Plan plan(int width) {
        int highest = laboratories.tasks().stream().mapToInt(t -> height(t, Math.ceilDiv(t.machines(), chain))).max().orElseThrow();
        int lowest = laboratories.tasks().stream().mapToInt(t -> height(t, 1)).max().orElseThrow();
        Plan best = null;
        long least = Long.MAX_VALUE;
        for (int height = lowest; height <= highest; height++) {
            Plan plan = plan(columnsFor(height));
            long cost = Math.max(plan.right(), plan.height()) + 2L * Math.max(0, plan.right() - width);
            if (cost < least) {
                least = cost;
                best = plan;
            }
        }
        return beacons == null ? best : withBeacons(best);
    }

    private Plan withBeacons(Plan bare) {
        List<Tile> tiles = beaconTiles(bare);
        return new Plan(bare.bundles(), bare.columns(),
                Math.max(bare.right(), tiles.stream().mapToInt(Tile::x).max().orElseThrow() + beacons.size()),
                Math.max(bare.height(), tiles.stream().mapToInt(Tile::y).max().orElseThrow() + beacons.size() - bodies()));
    }

    /** Laboratories in every column when none may be higher. */
    private List<Column> columnsFor(int height) {
        List<Column> columns = new ArrayList<>();
        for (RowTask task : laboratories.tasks()) {
            int left = task.machines();
            int rows = Math.ceilDiv(left, chain);
            int most = 1;
            while (most < rows && height(task, most + 1) <= height) {
                most++;
            }
            for (int open = Math.ceilDiv(rows, most); open > 0; open--) {
                int own = Math.ceilDiv(rows, open);
                // Packs from both ends reach every laboratory only when the chain is whole.
                int count = hasTwoKinds() ? own * chain : Math.min(left, own * chain);
                columns.add(new Column(task, count, own, 0, null, null));
                rows -= own;
                left -= count;
            }
        }
        return columns;
    }

    private Plan plan(List<Column> kinds) {
        List<Bundle> bundles = new ArrayList<>();
        List<Column> columns = new ArrayList<>();
        int height = kinds.stream().mapToInt(c -> height(c.task(), c.rows())).max().orElseThrow();
        if (isBetweenBundles()) {
            // Beacons for the first chain stick out in the west.
            bundles.add(bundle(0, beacons == null ? MARGIN : beacons.size()));
            for (Column kind : kinds) {
                Bundle west = bundles.getLast();
                int left = west.right() + 2;
                Bundle east = bundle(hasTwoKinds() ? bundles.size() % 2 : 0, left + chainWidth(kind.task()) + 1);
                columns.add(new Column(kind.task(), kind.count(), kind.rows(), left, west, east));
                bundles.add(east);
            }
            return new Plan(bundles, columns, bundles.getLast().right() + 1, height);
        }
        int x = MARGIN;
        for (int i = 0; i < kinds.size(); i += 2) {
            Column first = kinds.get(i);
            Bundle bundle = bundle(0, x + chainWidth(first.task()) + 1);
            bundles.add(bundle);
            columns.add(new Column(first.task(), first.count(), first.rows(), x, null, bundle));
            x = bundle.right() + 1;
            if (i + 1 < kinds.size()) {
                Column second = kinds.get(i + 1);
                columns.add(new Column(second.task(), second.count(), second.rows(), x + 1, bundle, null));
                x += 1 + chainWidth(second.task());
            }
            // A column for the poles of the next pair of columns.
            x += pole.size() == 1 ? 0 : 1;
        }
        return new Plan(bundles, columns, x, height);
    }

    private int chainWidth(RowTask task) {
        return chain * task.width() + (chain - 1) * gap;
    }

    /** @param number 0 for the bundle with the first two lines, 1 for the rest */
    private Bundle bundle(int number, int left) {
        List<Integer> members = IntStream.range(number * BUNDLE, Math.min(lines(), (number + 1) * BUNDLE)).boxed().toList();
        // The distance between rows of beacons does not change with the number of belts.
        return new Bundle(members, left, beacons == null ? members.size() : BUNDLE);
    }

    // --- rows with room for poles and beacons ----------------------------------------------------

    /** Laboratories that stand together. Poles that take more than one tile need free rows between them. */
    private int together(RowTask task) {
        return pole.size() == 1 ? Integer.MAX_VALUE : Math.max(1, (int) (2 * pole.supplyDistance() - pole.size()) / task.height());
    }

    /** Free rows between beacons and laboratories, where belts dive and poles stand. */
    private int clearance() {
        return Math.min(pole.size(), (int) Math.ceil(beacons.kind().supplyDistance()) - 1);
    }

    /** From one row of beacons to the next. */
    private int beaconPitch(RowTask task) {
        return beacons.size() + 2 * clearance() + rowsBetweenBeacons * task.height();
    }

    /** Row of a laboratory, counted from the first one; the first and the last group are half as high. */
    private int offset(RowTask task, int number) {
        if (beacons != null) {
            return number / rowsBetweenBeacons * beaconPitch(task) + beacons.size() + clearance() + number % rowsBetweenBeacons * task.height();
        }
        int group = together(task);
        int gaps = group == Integer.MAX_VALUE ? 0 : (number + group - Math.max(1, group / 2)) / group;
        return number * task.height() + gaps * pole.size();
    }

    private int height(RowTask task, int rows) {
        return offset(task, rows - 1) + task.height();
    }

    /** All that reach a laboratory. */
    private List<Tile> beaconTiles(Plan plan) {
        List<Tile> tiles = new ArrayList<>();
        RowTask task = laboratories.tasks().getFirst();
        int most = plan.columns().stream().mapToInt(Column::rows).max().orElseThrow();
        int start = plan.bundles().getFirst().left() + beacons.pattern().first();
        int inRow = beacons.pattern().inRow();
        int pitch = beacons.pattern().pitch();
        for (int row = 0; row <= Math.ceilDiv(most, rowsBetweenBeacons); row++) {
            int y = bodies() + row * beaconPitch(task);
            for (int number = -inRow; start + number / inRow * pitch < plan.right() + pitch; number++) {
                int column = start + Math.floorDiv(number, inRow) * pitch + Math.floorMod(number, inRow) * beacons.size();
                if (plan.columns().stream().anyMatch(c -> IntStream.range(0, c.count()).anyMatch(i ->
                        beacons.reach(column, laboratoryX(c, i), task.width()) && beacons.reach(y, laboratoryY(c, i), task.height())))) {
                    tiles.add(new Tile(column, y));
                }
            }
        }
        return tiles;
    }

    private void addBeacons() {
        beaconTiles(plan).forEach(t -> addBeacon(t.x(), t.y()));
    }

    // --- belts -----------------------------------------------------------------------------------

    private void layLine(List<PackLine> order, int number) {
        Belt belt = order.get(number).belt();
        int row = LaboratoryField.HEADER * number;
        List<Bundle> own = plan.bundles().stream().filter(b -> b.lines().contains(number)).toList();
        int last = own.getLast().column(number);
        List<Integer> splitters = own.stream().filter(b -> b != own.getLast()).map(b -> b.column(number) - 1).toList();
        for (int x = 0; x < last; x++) {
            if (splitters.contains(x)) {
                site.splitter(belt, new Tile(x, row), new Tile(x, row + 1), Direction.EAST, null);
            } else {
                site.beltTile(belt, new Tile(x, row), Direction.EAST);
            }
        }
        site.beltTile(belt, new Tile(last, row), Direction.SOUTH);
        for (Bundle bundle : own) {
            int column = bundle.column(number);
            int bottom = bodies() + plan.columns().stream().filter(c -> c.west() == bundle || c.east() == bundle)
                    .mapToInt(c -> height(c.task(), c.rows())).max().orElseThrow();
            layBelt(belt, List.of(new Tile(column, row + 1), new Tile(column, bottom - 1)), t -> isTaken(number, column, t.y()));
        }
    }

    /** Whether a lower line or a row of beacons lies in the way. */
    private boolean isTaken(int number, int column, int y) {
        if (y >= bodies()) {
            return beacons != null && (y - bodies()) % beaconPitch(laboratories.tasks().getFirst()) < beacons.size();
        }
        int other = y / LaboratoryField.HEADER;
        return y % LaboratoryField.HEADER == 0 && other > number
                && plan.bundles().stream().anyMatch(b -> b.lines().contains(other) && b.column(other) >= column);
    }

    // --- laboratories and inserters --------------------------------------------------------------

    /** The first ones stand next to the bundle that feeds them. */
    private int laboratoryX(Column column, int number) {
        int position = column.west() == null ? chain - 1 - number % chain : number % chain;
        return column.left() + position * (column.task().width() + gap);
    }

    private int laboratoryY(Column column, int number) {
        return bodies() + offset(column.task(), number / chain);
    }

    private void build(Column column, List<PackLine> order) {
        RowTask task = column.task();
        // Between bundles with the same packs a pair does not need to share.
        boolean isPassing = chain > 1 && (hasTwoKinds() || beacons == null);
        List<Choice> choices = new ArrayList<>();
        for (Bundle bundle : Stream.of(column.west(), column.east()).filter(b -> b != null).toList()) {
            choices.add(takeFromBelts(column, bundle, order, isPassing ? chain : 1));
        }
        if (isPassing) {
            choices.addAll(passOn(column, order));
        }
        for (int i = 0; i < column.count(); i++) {
            addLaboratory(task, laboratoryX(column, i), laboratoryY(column, i));
        }
        stations.add(new BuildWarnings.Station(task, choices.stream().mapToDouble(Choice::share).min().orElse(1), beacons != null));
    }

    /** @param served laboratories that get their packs through the one beside the bundle */
    private Choice takeFromBelts(Column column, Bundle bundle, List<PackLine> order, int served) {
        RowTask task = column.task();
        boolean isWest = bundle == column.west();
        int x = isWest ? column.left() - 1 : column.left() + chainWidth(task);
        Double near = null;
        Double far = null;
        for (int line : bundle.lines()) {
            double rate = served * rate(task, order.get(line));
            if (Math.abs(bundle.column(line) - x) == 1) {
                near = rate;
            } else {
                far = rate;
            }
        }
        // One tile stays free for a pole.
        Choice choice = inserters.choose(near == null ? 0 : near, far == null ? 0 : far, task.height() - 1, false);
        // Packs that the present research does not need still have to be within reach.
        int nearCount = near == null ? 0 : Math.max(1, Math.min(choice.nearCount(), task.height() - (far == null ? 1 : 2)));
        int farCount = far == null ? 0 : Math.max(1, choice.farCount());
        int beside = isWest ? 0 : chain - 1;
        for (int i = 0; i < column.count(); i++) {
            if (laboratoryX(column, i) != column.left() + beside * (task.width() + gap)) {
                continue;
            }
            for (int arm = 0; arm < nearCount + farCount; arm++) {
                String inserter = (arm < nearCount ? choice.near() : inserters.longHanded()).id();
                addConsumer(PlacedEntity.small(inserter, new Tile(x, laboratoryY(column, i) + armRow(arm, task.height())),
                        isWest ? Direction.WEST : Direction.EAST, PlacedEntity.PLAIN));
            }
        }
        return choice;
    }

    /** Inserters between the laboratories of each chain. What came from the west goes east, and the other way round. */
    private List<Choice> passOn(Column column, List<PackLine> order) {
        RowTask task = column.task();
        List<Choice> choices = new ArrayList<>();
        for (Bundle bundle : Stream.of(column.west(), column.east()).filter(b -> b != null).toList()) {
            boolean isEastward = bundle == column.west();
            List<PackLine> lines = bundle.lines().stream().map(order::get).toList();
            List<String> packs = lines.stream().flatMap(l -> Stream.of(l.west(), l.east())).filter(p -> p != null).toList();
            double each = lines.stream().mapToDouble(l -> rate(task, l)).sum();
            for (int step = 0; step + 1 < chain; step++) {
                // Counted from the bundle that these packs come from.
                double rate = each * (chain - 1 - step);
                int room = hasTwoKinds() ? (task.height() - 1) / 2 : task.height() - 1;
                Choice choice = gap == 1 ? inserters.choose(Math.max(rate, 1e-6), 0, room, hasTwoKinds())
                        : inserters.choose(0, Math.max(rate, 1e-6), room, false);
                choices.add(choice);
                int from = isEastward ? step : chain - 1 - step;
                // A long-handed inserter reaches across two tiles from either of them.
                int x = column.left() + (isEastward ? (from + 1) * task.width() + from * gap : from * (task.width() + gap) - 1);
                for (int row = 0; row < column.rows(); row++) {
                    int number = row * chain + step + 1;
                    if (number >= column.count()) {
                        continue;
                    }
                    for (int arm = 0; arm < choice.nearCount() + choice.farCount(); arm++) {
                        int side = hasTwoKinds() ? 2 * arm + (isEastward ? 0 : 1) : arm;
                        Tile tile = new Tile(x, laboratoryY(column, number) + armRow(side, task.height()));
                        boolean canFilter = gap == 1 || inserters.canFilterFar();
                        addConsumer(PlacedEntity.small((gap == 1 ? choice.near() : inserters.longHanded()).id(), tile, isEastward ? Direction.WEST : Direction.EAST,
                                hasTwoKinds() && canFilter ? new InserterFilter(packs) : PlacedEntity.PLAIN));
                    }
                }
            }
        }
        return choices;
    }

    /** First both ends of the laboratory, where poles between laboratories reach them, then the tiles after the first. */
    private static int armRow(int arm, int height) {
        return arm == 0 ? 0 : arm == 1 ? height - 1 : arm - 1;
    }
}
