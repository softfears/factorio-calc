package com.factorioplanner.construction;

import com.factorioplanner.construction.CompactBuilder.Result;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.gamedata.GameDataset;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Puts small factories, each with its inputs in the north and its chests in the south, into one low block. They stand in two rows with a way between them, from which the player reaches the chests of both. The southern row
 * is turned round, so ore comes from outside to both. On a common intake frontage all sections
 * remain facing the same way; wide frontages can use multiple rows with their own approach corridors.
 */
final class SectionPacker {

    /** Free tiles between the rows. */
    private static final int WAY = 4;
    /** Free columns between neighbours. */
    private static final int GAP = 3;
    /** Times as wide as high. */
    private static final double LONGEST = 2;
    /** Divisions into rows that are really built, from the most promising one. */
    private static final int TRIED = 12;
    private static final int MOST_DIVIDED = 14;
    /** The player's belts come this far straight on. */
    private static final int WAY_OUT = 12;
    private static final int MAX_FRONTAGE_ROWS = 6;
    private static final int INLET_SPACING = 2;

    private final GameDataset dataset;
    private final Pole pole;

    SectionPacker(GameDataset dataset, Pole pole) {
        this.dataset = dataset;
        this.pole = pole;
    }

    /** Sections from west to east as they stand before the lower row is turned. */
    private record Rows(List<Result> upper, List<Result> lower) {

        /** Expected from the outlines alone, without the belts that bring ore. */
        double score() {
            List<Area> above = outlines(upper);
            int width = right(above);
            int height = above.stream().mapToInt(Area::bottom).max().orElseThrow();
            if (!lower.isEmpty()) {
                List<Area> below = outlines(lower);
                int right = right(below);
                int bottom = below.stream().mapToInt(b -> b.bottom() + WAY + above.stream()
                        .filter(a -> a.x() < right - b.x() + WAY && right - b.right() < a.right() + WAY).mapToInt(Area::bottom).max().orElse(0)).max().orElseThrow();
                width = Math.max(width, right);
                height = Math.max(height, bottom);
            }
            return SectionPacker.score(width, height);
        }

        private static List<Area> outlines(List<Result> row) {
            List<Area> outlines = new ArrayList<>();
            for (Result section : row) {
                outlines.add(ground(section).at(outlines.isEmpty() ? 0 : right(outlines) + GAP, 0));
            }
            return outlines;
        }

        private static int right(List<Area> outlines) {
            return outlines.getLast().right();
        }
    }

    /** Smaller is better. The block should take little land and be low, but not so long that the player has far to walk. */
    private static double score(double width, double height) {
        return width * height * Math.max(1, Math.max(width / (LONGEST * height), height / width));
    }

    /** @return {@code null} when the poles cannot be joined */
    Result pack(List<Result> sections, boolean oneSided, boolean wideFrontage) {
        if (sections.size() == 1) {
            return sections.getFirst();
        }
        // The turned row is reversed, so its low ends stand below the high ones of the other row.
        List<Result> sorted = sections.stream().sorted(Comparator.comparingInt((Result r) -> ground(r).height()).reversed()).toList();
        if (oneSided) {
            if (wideFrontage && sorted.stream().flatMap(s -> s.ports().stream())
                    .allMatch(p -> p.isInput() && p.edge() == Edge.NORTH)) {
                Result wide = wideFrontage(sorted);
                if (wide != null) {
                    return wide;
                }
            }
            Result row = row(sorted);
            return connectPoles(row) ? row : null;
        }
        return divisions(sorted).stream().sorted(Comparator.comparingDouble(Rows::score)).limit(TRIED)
                .flatMap(rows -> both(row(rows.upper()), row(rows.lower())))
                .sorted(Comparator.comparingDouble(r -> score(ground(r).width(), ground(r).height())))
                .filter(this::connectPoles).findFirst().orElse(null);
    }

    /**
     * A horizontal main bus is drawn with north-facing inputs and turned at the very end.
     * A single canonical row would therefore become a tall column beside it. Balance the
     * independent sections across several canonical rows, giving each downstream row an
     * unobstructed set of approach lanes on the west side (south on the finished map).
     * All exposed inputs still point north, i.e. west after rotation.
     */
    private Result wideFrontage(List<Result> sections) {
        List<Frontage> candidates = new ArrayList<>();
        for (int count = 1; count <= Math.min(MAX_FRONTAGE_ROWS, sections.size()); count++) {
            List<List<Result>> groups = balancedRows(sections, count);
            List<Result> rows = groups.stream().map(this::row).toList();
            List<Result> byDemand = rows.stream().sorted(Comparator.comparingInt((Result r) -> r.ports().size()).reversed()).toList();
            List<Result> byDensity = rows.stream().sorted(Comparator.comparingDouble((Result r) ->
                    (double) r.ports().size() / (ground(r).height() + WAY + INLET_SPACING * r.ports().size())).reversed()).toList();
            Stream.of(rows, byDemand, byDensity).distinct().map(this::frontage)
                    .filter(java.util.Objects::nonNull).forEach(candidates::add);
        }
        // Preserve the landscape preference, but include a real cost for every tile of approach route.
        return candidates.stream().sorted(Comparator.comparingDouble(Frontage::score))
                .map(Frontage::result).filter(this::connectPoles).findFirst().orElse(null);
    }

    private record Frontage(Result result, long approachTiles) {
        double score() {
            return landscapeScore(result) + 2.0 * approachTiles;
        }
    }

    private static double landscapeScore(Result result) {
        Area area = ground(result);
        double width = area.height(); // after the common quarter turn
        double height = area.width();
        // Prefer a broad strip under the bus. A square is acceptable if stretching
        // it would waste too much land on approach lanes.
        return width * height * Math.max(1, Math.max(Math.pow(1.5 * height / width, 2), width / (2.5 * height)));
    }

    private static List<List<Result>> balancedRows(List<Result> sections, int count) {
        List<List<Result>> groups = new ArrayList<>();
        int[] widths = new int[count];
        for (int i = 0; i < count; i++) {
            groups.add(new ArrayList<>());
        }
        for (Result section : sections.stream().sorted(Comparator.comparingInt((Result r) -> ground(r).width()).reversed()).toList()) {
            int best = 0;
            for (int i = 1; i < count; i++) {
                if (widths[i] < widths[best]) {
                    best = i;
                }
            }
            groups.get(best).add(section);
            widths[best] += ground(section).width() + GAP;
        }
        groups.forEach(g -> g.sort(Comparator.comparingInt((Result r) -> ground(r).height()).reversed()));
        return groups;
    }

    private Frontage frontage(List<Result> rows) {
        List<Result> placed = new ArrayList<>();
        List<Port> open = new ArrayList<>();
        int bottom = 0;
        int outside = -GAP;
        long approachTiles = 0;
        for (Result row : rows) {
            Area area = ground(row);
            boolean first = placed.isEmpty();
            int gap = first ? 0 : WAY + INLET_SPACING * row.ports().size();
            Result band = moved(row, -area.x(), bottom + gap - area.y());
            placed.add(band);
            bottom = ground(band).bottom();
            if (first) {
                open.addAll(band.ports());
                continue;
            }
            List<Port> inputs = band.ports().stream().sorted(Comparator.comparingInt(Port::x)).toList();
            int top = ground(band).y();
            for (int i = 0; i < inputs.size(); i++) {
                Port port = inputs.get(i);
                int lane = outside - INLET_SPACING * (inputs.size() - i);
                int turn = top - WAY - INLET_SPACING * i;
                if (!approach(band.site(), port, lane, turn)) {
                    return null;
                }
                approachTiles += (long) port.x() - lane + port.y();
                open.add(new Port(port.itemId(), true, port.perSecond(), lane, 0));
            }
            outside -= INLET_SPACING * inputs.size() + GAP;
        }
        Result result = merged(placed);
        return new Frontage(new Result(result.site(), open, result.stations(), result.scarce()), approachTiles);
    }

    /** The outer routes always turn farther out than the inner routes, so they never cross. */
    private boolean approach(BuildingSite site, Port port, int lane, int turn) {
        Tile start = new Tile(lane, 0);
        Tile first = new Tile(lane, turn);
        Tile second = new Tile(port.x(), turn);
        Tile last = new Tile(port.x(), port.y() - 1);
        List<Tile> vertical = tiles(start, first.next(Direction.NORTH));
        List<Tile> horizontal = tiles(first.next(Direction.EAST), second.next(Direction.WEST));
        List<Tile> entry = tiles(second.next(Direction.SOUTH), last);
        if (!Stream.of(vertical, horizontal, entry, List.of(first, second)).flatMap(List::stream).allMatch(site::isFree)) {
            return false;
        }
        if (!dataset.item(port.itemId()).isFluid()) {
            Belt belt = SideExits.beltAt(dataset, site, port);
            site.belt(belt, start, first, second, last);
            return true;
        }
        int reach = dataset.content().pipeline().undergroundDistance();
        site.pipe(first);
        site.pipe(second);
        return StraightPipe.build(site, vertical, site::isFree, reach)
                && StraightPipe.build(site, horizontal, site::isFree, reach)
                && StraightPipe.build(site, entry, site::isFree, reach);
    }

    private static List<Tile> tiles(Tile first, Tile last) {
        if (first.equals(last)) {
            return List.of(first);
        }
        Direction direction = first.towards(last);
        int length = Math.abs(first.x() - last.x()) + Math.abs(first.y() - last.y());
        return IntStream.rangeClosed(0, length)
                .mapToObj(i -> new Tile(first.x() + i * direction.dx, first.y() + i * direction.dy)).toList();
    }

    private static List<Rows> divisions(List<Result> sections) {
        List<Rows> divisions = new ArrayList<>(List.of(new Rows(sections, List.of())));
        // What leaves on a belt would end up between the rows.
        if (sections.stream().flatMap(s -> s.ports().stream()).anyMatch(p -> !p.isInput())) {
            return divisions;
        }
        int free = Math.min(sections.size(), MOST_DIVIDED) - 1;
        for (int choice = 1; choice < 1 << free; choice++) {
            int lower = choice;
            Map<Boolean, List<Integer>> rows = IntStream.range(0, sections.size()).boxed()
                    .collect(Collectors.partitioningBy(i -> i > free ? i % 2 == 1 : i > 0 && (lower >> i - 1 & 1) == 1));
            divisions.add(new Rows(rows.get(false).stream().map(sections::get).toList(), rows.get(true).stream().map(sections::get).toList()));
        }
        return divisions;
    }

    /** Side by side, with common belts for ore. */
    private Result row(List<Result> sections) {
        List<Result> placed = new ArrayList<>();
        int left = 0;
        for (Result section : sections) {
            Area ground = ground(section);
            placed.add(moved(section, left - ground.x(), -ground.y()));
            left += ground.width() + GAP;
        }
        Result row = merged(placed);
        return new Result(row.site(), new InputTrunks(dataset, row.site()).build(row.ports()), row.stations(), row.scarce());
    }

    /** The lower row as close to the upper one as the way between them allows, once with common left ends and once with right ones. */
    private static Stream<Result> both(Result upper, Result lower) {
        if (lower.site().entities().isEmpty()) {
            return Stream.of(upper);
        }
        Result turned = turned(lower, 2);
        Area above = ground(upper);
        Area below = ground(turned);
        return IntStream.of(above.x() - below.x(), above.right() - below.right()).distinct().mapToObj(across -> {
            Result aligned = moved(turned, across, 0);
            return merged(List.of(upper, moved(aligned, 0, distance(upper, aligned))));
        });
    }

    private static int distance(Result upper, Result lower) {
        Map<Integer, Integer> bottoms = new HashMap<>();
        for (PlacedEntity e : upper.site().entities()) {
            IntStream.range(e.left() - WAY, e.left() + e.width() + WAY).forEach(x -> bottoms.merge(x, e.top() + e.height(), Math::max));
        }
        return lower.site().entities().stream().mapToInt(e -> IntStream.range(e.left(), e.left() + e.width())
                .map(x -> bottoms.getOrDefault(x, Integer.MIN_VALUE / 2)).max().orElseThrow() + WAY - e.top()).max().orElseThrow();
    }

    private boolean connectPoles(Result result) {
        BuildingSite site = result.site();
        site.reserveRooms();
        site.reserve(result.ports().stream().flatMap(p -> p.wayOut(WAY_OUT)).toList());
        boolean hasPower = new PowerGrid(site, pole).connect();
        site.releaseReserved();
        return hasPower;
    }

    private static Area ground(Result result) {
        return Area.around(result.site().entities());
    }

    static Result merged(List<Result> parts) {
        BuildingSite site = new BuildingSite();
        parts.forEach(p -> {
            site.addAll(p.site(), e -> e);
            site.rooms().addAll(p.site().rooms());
        });
        Set<ItemNet> scarce = parts.stream().flatMap(p -> p.scarce().stream()).collect(Collectors.toSet());
        return new Result(site, parts.stream().flatMap(p -> p.ports().stream()).toList(), parts.stream().flatMap(p -> p.stations().stream()).toList(), scarce);
    }

    static Result moved(Result part, int right, int down) {
        BuildingSite site = new BuildingSite();
        site.addAll(part.site(), e -> e.moved(right, down));
        part.site().rooms().forEach(r -> site.rooms().add(r.moved(right, down)));
        return new Result(site, part.ports().stream().map(p -> p.moved(right, down)).toList(), part.stations(), part.scarce());
    }

    /** @param times quarter turns, see {@link Direction#LEFT_TURN} */
    static Result turned(Result part, int times) {
        Result result = part;
        for (int turn = 0; turn < Math.floorMod(times, 4); turn++) {
            BuildingSite site = new BuildingSite();
            site.addAll(result.site(), PlacedEntity::turned);
            result.site().rooms().forEach(r -> site.rooms().add(r.turned()));
            result = new Result(site, result.ports().stream().map(Port::turned).toList(), part.stations(), part.scarce());
        }
        return result;
    }
}
