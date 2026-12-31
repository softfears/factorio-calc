package com.factorioplanner.construction;

import com.factorioplanner.construction.CompactBuilder.Result;
import com.factorioplanner.construction.ConstructedFactory.Port;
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
 * instead remain in a single row facing the same way.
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
    Result pack(List<Result> sections, boolean oneSided) {
        if (sections.size() == 1) {
            return sections.getFirst();
        }
        // The turned row is reversed, so its low ends stand below the high ones of the other row.
        List<Result> sorted = sections.stream().sorted(Comparator.comparingInt((Result r) -> ground(r).height()).reversed()).toList();
        if (oneSided) {
            Result row = row(sorted);
            return connectPoles(row) ? row : null;
        }
        return divisions(sorted).stream().sorted(Comparator.comparingDouble(Rows::score)).limit(TRIED)
                .flatMap(rows -> both(row(rows.upper()), row(rows.lower())))
                .sorted(Comparator.comparingDouble(r -> score(ground(r).width(), ground(r).height())))
                .filter(this::connectPoles).findFirst().orElse(null);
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
