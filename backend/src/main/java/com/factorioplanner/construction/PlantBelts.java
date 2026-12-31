package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.logistics.Belt;

import java.util.ArrayList;
import java.util.List;

/** Routes plant connections outside the already designed manufacturing blocks.
 * Existing machinery and underground lines are not moved. */
final class PlantBelts {
    private static final int MARGIN = 16;
    private static final int MAX_TILES = 500_000;
    private final BuildingSite site;
    private final List<Area> buildings;
    private final List<Port> open;
    private final List<Crossing> crossings = new ArrayList<>();

    private record Crossing(Tile from, Tile to) {}

    PlantBelts(BuildingSite site, List<Area> buildings, List<Port> open) {
        this.site = site;
        this.buildings = buildings;
        this.open = open;
    }

    /** The caller can try other pairs before deciding to report missing connections. */
    boolean connect(Port from, Port to, Belt belt) {
        Direction leaving = Direction.values()[from.edge().ordinal()];
        Direction entering = Direction.values()[to.edge().ordinal()].opposite();
        if (from.ahead(1).equals(to.ahead(0)) && leaving == entering) return true;
        Area area = Area.around(site.entities());
        Area bounds = new Area(area.x() - MARGIN, area.y() - MARGIN, area.width() + MARGIN * 2, area.height() + MARGIN * 2);
        if ((long) bounds.width() * bounds.height() > MAX_TILES) return false;
        RoutingGrid grid = new RoutingGrid(bounds.width(), bounds.height());
        for (Area block : buildings) {
            block.tiles().forEach(tile -> {
                int n = number(grid, bounds, tile);
                grid.owner[n] = RoutingGrid.BLOCK;
                grid.blockUnderground(n, false, Direction.NORTH);
                grid.blockUnderground(n, false, Direction.EAST);
            });
        }
        // Ports may sit inside the bounding box, e.g. between two turbine banks.
        for (Port port : List.of(from, to)) {
            for (int step = 1; ; step++) {
                Tile tile = port.ahead(step);
                if (!bounds.contains(tile) || !site.isFree(tile)) break;
                grid.owner[number(grid, bounds, tile)] = RoutingGrid.FREE;
                if (buildings.stream().noneMatch(a -> a.contains(tile))) break;
            }
        }
        site.entities().forEach(e -> e.tiles().stream().filter(bounds::contains)
                .forEach(t -> grid.owner[number(grid, bounds, t)] = RoutingGrid.BLOCK));
        for (Port port : open) {
            if (port.equals(from) || port.equals(to)) continue;
            for (int step = 1; step <= 3; step++) {
                Tile t = port.ahead(step);
                if (bounds.contains(t)) grid.owner[number(grid, bounds, t)] = RoutingGrid.BLOCK;
            }
        }
        // An existing underground belt must never pair up with a later one.
        for (Crossing c : crossings) {
            Direction d = c.from().towards(c.to());
            for (Tile t = c.from(); ; t = t.next(d)) {
                grid.blockUnderground(number(grid, bounds, t), false, d);
                if (t.equals(c.to())) break;
            }
        }
        Tile first = from.ahead(1);
        Tile last = to.ahead(0);
        if (!bounds.contains(first) || !bounds.contains(last)) return false;
        PathFinder finder = new PathFinder(grid);
        List<PathFinder.Start> starts = List.of(new PathFinder.Start(number(grid, bounds, first), leaving, 0, from));
        List<PathFinder.Goal> goals = List.of(new PathFinder.Goal(number(grid, bounds, last), entering, 0, to));
        PathFinder.Path path = null;
        // The finder searches tile+heading states, so it can return a geometrically
        // self-intersecting path. Retry around that tile before giving up on the connection.
        for (int attempt = 0; attempt < 12; attempt++) {
            path = finder.find(1, false, belt.undergroundDistance(), starts, goals);
            if (path == null) return false;
            java.util.Set<Integer> used = new java.util.HashSet<>();
            int conflict = -1;
            for (PathFinder.Step step : path.steps()) {
                if (!site.isFree(tile(grid, bounds, step.tile())) || !used.add(step.tile())) {
                    conflict = step.tile();
                    break;
                }
                if (step.isUnderground() && (!site.isFree(tile(grid, bounds, step.exit())) || !used.add(step.exit()))) {
                    conflict = step.exit();
                    break;
                }
            }
            if (conflict < 0) break;
            if (conflict == starts.getFirst().tile()) return false;
            finder.forbid(conflict);
            path = null;
        }
        if (path == null) return false;
        for (PathFinder.Step step : path.steps()) {
            Tile a = tile(grid, bounds, step.tile());
            Tile b = tile(grid, bounds, step.exit());
            if (step.isUnderground()) {
                site.undergroundBelt(belt, a, b);
                crossings.add(new Crossing(a, b));
            } else {
                site.beltTile(belt, a, step.leaving());
            }
        }
        return true;
    }

    /** Split the source into two real, separate transport lines, not two side-loading belts. */
    List<Port> split(Port from, Belt belt) {
        return split(from, belt, false);
    }

    /** Prefer the straight branch when the other branch is only an overflow. */
    List<Port> split(Port from, Belt belt, boolean prioritizeFirst) {
        Direction direction = Direction.values()[from.edge().ordinal()];
        for (int distance = 1; distance <= 12; distance++) {
            Tile first = from.ahead(distance);
            for (int side : new int[]{1, -1}) {
                Tile second = first.next(direction.turned(side));
                if (!clear(first, from) || !clear(second, from)
                        || !clear(first.next(direction), from) || !clear(second.next(direction), from)
                        || buildings.stream().anyMatch(a -> a.contains(first) || a.contains(second))) continue;
                boolean straight = true;
                for (int i = 1; i < distance; i++) straight &= clear(from.ahead(i), from);
                if (!straight) continue;
                for (int i = 1; i < distance; i++) site.beltTile(belt, from.ahead(i), direction);
                site.splitter(belt, first, second, direction, prioritizeFirst ? (side == 1 ? "left" : "right") : null);
                return List.of(new Port(from.itemId(), false, from.perSecond(), first.x(), first.y(), from.edge()),
                        new Port(from.itemId(), false, from.perSecond(), second.x(), second.y(), from.edge()));
            }
        }
        return List.of();
    }

    /** Two incoming lines into the same recycling belt. */
    List<Port> mergeInputs(Port to, Belt belt) {
        Direction direction = Direction.values()[to.edge().ordinal()].opposite();
        for (int distance = 1; distance <= 12; distance++) {
            Tile first = to.ahead(distance);
            for (int side : new int[]{1, -1}) {
                Tile second = first.next(direction.turned(side));
                if (!clear(first, to) || !clear(second, to)
                        || !clear(first.next(direction.opposite()), to) || !clear(second.next(direction.opposite()), to)
                        || buildings.stream().anyMatch(a -> a.contains(first) || a.contains(second))) continue;
                boolean straight = true;
                for (int i = 1; i < distance; i++) straight &= clear(to.ahead(i), to);
                if (!straight) continue;
                for (int i = 1; i < distance; i++) site.beltTile(belt, to.ahead(i), direction);
                // The other output has no consumer. Prioritize the connected half so its internal buffer
                // cannot trap the first spent cells (particularly important for the first recycle batch).
                site.splitter(belt, first, second, direction, side == 1 ? "left" : "right");
                return List.of(new Port(to.itemId(), true, to.perSecond(), first.x(), first.y(), to.edge()),
                        new Port(to.itemId(), true, to.perSecond(), second.x(), second.y(), to.edge()));
            }
        }
        return List.of();
    }

    /** Shield previously routed underground spans from a second routing pass. */
    List<Area> undergroundAreas() {
        return crossings.stream().map(c -> new Area(Math.min(c.from().x(), c.to().x()), Math.min(c.from().y(), c.to().y()),
                Math.abs(c.from().x() - c.to().x()) + 1, Math.abs(c.from().y() - c.to().y()) + 1)).toList();
    }

    record SharedInput(Port external, Port branch) {}

    /** Keep the existing user's raw-material inlet and branch it towards the plant. */
    SharedInput shareInput(Port input, double extra, Belt belt) {
        Direction direction = Direction.values()[input.edge().ordinal()].opposite();
        if (input.perSecond() + extra > belt.itemsPerSecond()) return null;
        for (int distance = 4; distance <= 12; distance++) {
            Tile first = input.ahead(distance);
            for (int side : new int[]{1, -1}) {
                Tile second = first.next(direction.turned(side));
                Tile entry = input.ahead(distance + 1);
                if (!clear(first, input) || !clear(second, input) || !clear(entry, input)
                        || !clear(second.next(direction), input)
                        || buildings.stream().anyMatch(a -> a.contains(first) || a.contains(second))) continue;
                boolean straight = true;
                for (int i = 1; i < distance; i++) straight &= clear(input.ahead(i), input);
                if (!straight) continue;
                for (int i = 1; i < distance; i++) site.beltTile(belt, input.ahead(i), direction);
                site.splitter(belt, first, second, direction, null);
                site.beltTile(belt, entry, direction);
                return new SharedInput(new Port(input.itemId(), true, input.perSecond() + extra, entry.x(), entry.y(), input.edge()),
                        new Port(input.itemId(), false, extra, second.x(), second.y(), ConstructedFactory.Edge.values()[direction.ordinal()]));
            }
        }
        return null;
    }

    private boolean clear(Tile tile, Port except) {
        return site.isFree(tile) && open.stream().filter(p -> !p.equals(except))
                .noneMatch(p -> p.ahead(1).equals(tile) || p.ahead(2).equals(tile) || p.ahead(3).equals(tile));
    }

    private static int number(RoutingGrid grid, Area bounds, Tile t) {
        return grid.tile(t.x() - bounds.x(), t.y() - bounds.y());
    }

    private static Tile tile(RoutingGrid grid, Area bounds, int n) {
        Tile t = grid.place(n);
        return new Tile(t.x() + bounds.x(), t.y() + bounds.y());
    }
}
