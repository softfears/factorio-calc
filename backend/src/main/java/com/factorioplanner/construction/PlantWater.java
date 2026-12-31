package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Port;

import java.util.ArrayList;
import java.util.List;

/** Where possible, one external water supply feeds both the production area and the power plant.
 * Never join other fluids or move an existing pipe. If no safe route exists, keep separate inlets. */
final class PlantWater {
    private static final int MARGIN = 18;
    private static final int MAX_TILES = 500_000;
    private static final double PUMP_CAPACITY = 1200;

    record Joined(BuildingSite site, List<Port> ports) {}

    static Joined join(BuildingSite original, List<Area> buildings, List<Port> ports, int reach) {
        List<Port> water = ports.stream().filter(p -> p.isInput() && p.itemId().equals("water")).toList();
        double flow = water.stream().mapToDouble(Port::perSecond).sum();
        if (water.size() <= 1 || flow > PUMP_CAPACITY || reach < 5) return null;
        BuildingSite site = original.copy();
        Port primary = water.getFirst();
        List<Port> remaining = new ArrayList<>(ports);
        // Keep the new manifold beyond neighbouring raw-material ports.
        Tile first = primary.ahead(1);
        Tile end = primary.ahead(6);
        Tile junction = primary.ahead(7);
        if (!site.isFree(first) || !site.isFree(end) || !site.isFree(junction)
                || buildings.stream().anyMatch(a -> a.contains(end) || a.contains(junction))) return null;
        site.undergroundPipe(first, end);
        site.pipe(junction);
        Port inlet = new Port("water", true, flow, junction.x(), junction.y(), primary.edge());
        remaining.remove(primary);
        remaining.add(inlet);
        for (Port source : water.subList(1, water.size())) {
            if (!lay(site, buildings, remaining, source, inlet)) return null;
            remaining.remove(source);
        }
        return new Joined(site, List.copyOf(remaining));
    }

    private static boolean lay(BuildingSite site, List<Area> buildings, List<Port> open, Port source, Port inlet) {
        Area a = Area.around(site.entities());
        Area bounds = new Area(a.x() - MARGIN, a.y() - MARGIN, a.width() + MARGIN * 2, a.height() + MARGIN * 2);
        if ((long) bounds.width() * bounds.height() > MAX_TILES) return false;
        RoutingGrid grid = new RoutingGrid(bounds.width(), bounds.height());
        // A pipe directly outside a machine footprint may connect to an exposed fluid port
        // (for example steam on the back of a turbine). Leave a full tile of clearance.
        List<Area> protectedAreas = buildings.stream()
                .map(b -> new Area(b.x() - 1, b.y() - 1, b.width() + 2, b.height() + 2)).toList();
        for (Area area : protectedAreas) area.tiles().forEach(t -> block(grid, bounds, t));
        for (int i = 1; ; i++) {
            Tile tile = source.ahead(i);
            if (!bounds.contains(tile) || !site.isFree(tile)) break;
            grid.owner[number(grid, bounds, tile)] = RoutingGrid.FREE;
            if (protectedAreas.stream().noneMatch(b -> b.contains(tile))) break;
        }
        Tile goal = inlet.ahead(0);
        // A pipe opens to every side; reserve all existing pipe openings except the two intended ends.
        for (PlacedEntity e : site.entities()) {
            e.tiles().forEach(t -> block(grid, bounds, t));
            Tile t = new Tile(e.left(), e.top());
            if (t.equals(source.ahead(0)) || t.equals(goal)) continue;
            if (e.name().equals(BuildingSite.PIPE)) {
                for (Direction d : Direction.values()) block(grid, bounds, t.next(d));
            } else if (e.name().equals(BuildingSite.UNDERGROUND_PIPE)) {
                block(grid, bounds, t.next(e.direction()));
            }
        }
        for (Port p : open) {
            if (p.equals(source)) continue;
            // Do not occupy any other input's access corridor.
            for (int i = 1; i <= 3; i++) block(grid, bounds, p.ahead(i));
        }
        Direction out = Direction.values()[source.edge().ordinal()];
        Direction access = Direction.values()[inlet.edge().ordinal()];
        PathFinder finder = new PathFinder(grid);
        var starts = List.of(new PathFinder.Start(number(grid, bounds, source.ahead(1)), out, 0, source));
        var goals = new ArrayList<PathFinder.Goal>();
        for (Direction d : List.of(access.turned(1), access.turned(-1))) {
            goals.add(new PathFinder.Goal(number(grid, bounds, goal), d, 0, inlet));
        }
        PathFinder.Path path = finder.find(1, true, 0, starts, goals);
        if (path == null) return false;
        java.util.Set<Tile> used = new java.util.HashSet<>();
        for (var step : path.steps()) {
            Tile t = place(grid, bounds, step.tile());
            if (!site.isFree(t) || !used.add(t)) return false;
        }
        for (var step : path.steps()) site.pipe(place(grid, bounds, step.tile()));
        return true;
    }

    private static void block(RoutingGrid grid, Area bounds, Tile t) {
        if (bounds.contains(t)) grid.owner[number(grid, bounds, t)] = RoutingGrid.BLOCK;
    }

    private static int number(RoutingGrid grid, Area bounds, Tile t) {
        return grid.tile(t.x() - bounds.x(), t.y() - bounds.y());
    }

    private static Tile place(RoutingGrid grid, Area bounds, int n) {
        Tile t = grid.place(n);
        return new Tile(t.x() + bounds.x(), t.y() + bounds.y());
    }
}
