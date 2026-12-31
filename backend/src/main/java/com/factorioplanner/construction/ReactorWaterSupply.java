package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Port;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** Brings reactor water to the same (north, before rotation) frontage as the fuel district.
 * The collectors run in the service corridor, crossing the already routed fuel and return belts underground. */
final class ReactorWaterSupply {
    private static final double PUMP_CAPACITY = 1200;
    private static final int SPACING = 3;
    private static final int CLEARANCE = 3;

    private ReactorWaterSupply() {}

    static int columns(List<PlantUnit> units) {
        return Math.max(0, groups(units.stream().flatMap(u -> u.ports.stream()).filter(ReactorWaterSupply::water).toList()).size() - 1) * SPACING;
    }

    static PlantWater.Joined build(BuildingSite original, List<Port> plantPorts, List<Port> open,
                                  int plantLeft, int fuelRight, int front, int reach) {
        List<Port> water = plantPorts.stream().filter(ReactorWaterSupply::water)
                .sorted(Comparator.comparingInt(Port::y)).toList();
        List<List<Port>> groups = groups(water);
        BuildingSite site = original;
        List<Port> ports = new ArrayList<>(open);
        int right = plantLeft - CLEARANCE;
        for (int i = 0; i < groups.size(); i++) {
            List<Port> group = groups.get(i);
            boolean laid = false;
            // Each later collector is farther west, so its branch cannot cross an earlier one.
            int minX = fuelRight + CLEARANCE + (groups.size() - i - 1) * SPACING;
            for (int x = right; x >= minX && !laid; x--) {
                for (int y = front - 2; y >= front - 8 && !laid; y--) {
                    BuildingSite attempt = site.copy();
                    if (!lay(attempt, site, group, ports, x, y, reach)) continue;
                    site = attempt;
                    ports.removeAll(group);
                    ports.add(new Port("water", true, group.stream().mapToDouble(Port::perSecond).sum(), x, y, Edge.NORTH));
                    right = x - SPACING;
                    laid = true;
                }
            }
            if (!laid) throw FactoryBuilder.invalid("Nie udało się poprowadzić wody do elektrowni od strony wejść surowców. Zmień rozmiar lub układ elektrowni.");
        }
        return new PlantWater.Joined(site, List.copyOf(ports));
    }

    private static boolean lay(BuildingSite site, BuildingSite original, List<Port> group, List<Port> open,
                               int x, int front, int reach) {
        Set<Tile> access = open.stream().filter(p -> !group.contains(p)).flatMap(p -> p.wayOut(3)).collect(Collectors.toSet());
        Set<Tile> sources = group.stream().map(p -> p.ahead(0)).collect(Collectors.toSet());
        Predicate<Tile> safe = tile -> site.isFree(tile) && !access.contains(tile)
                && java.util.Arrays.stream(Direction.values()).map(tile::next).allMatch(next -> sources.contains(next)
                || original.at(next).filter(e -> e.name().equals(BuildingSite.PIPE)
                        || e.name().equals(BuildingSite.UNDERGROUND_PIPE) && next.next(e.direction()).equals(tile)).isEmpty());
        int from = front;
        for (Port source : group) {
            if (source.edge() != Edge.WEST || source.x() <= x || source.y() < from) return false;
            Tile junction = new Tile(x, source.y());
            if (!safe.test(junction)) return false;
            List<Tile> vertical = IntStream.range(from, source.y()).mapToObj(y -> new Tile(x, y)).toList();
            List<Tile> branch = IntStream.range(x + 1, source.x()).mapToObj(col -> new Tile(col, source.y())).toList();
            if (!clearUnderground(original, vertical, true, reach) || !clearUnderground(original, branch, false, reach)) return false;
            site.pipe(junction);
            if (!StraightPipe.build(site, vertical, safe, reach) || !StraightPipe.build(site, branch, safe, reach)) return false;
            from = source.y() + 1;
        }
        return true;
    }

    /** Do not pair a new underground segment with an existing parallel fluid line. */
    private static boolean clearUnderground(BuildingSite original, List<Tile> line, boolean vertical, int reach) {
        if (line.isEmpty()) return true;
        Tile first = line.getFirst();
        Tile last = line.getLast();
        return original.entities().stream().filter(e -> e.name().equals(BuildingSite.UNDERGROUND_PIPE))
                .filter(e -> vertical ? e.direction().dx == 0 : e.direction().dy == 0)
                .noneMatch(e -> vertical
                        ? e.left() == first.x() && e.top() >= first.y() - reach && e.top() <= last.y() + reach
                        : e.top() == first.y() && e.left() >= first.x() - reach && e.left() <= last.x() + reach);
    }

    private static boolean water(Port port) {
        return port.isInput() && port.itemId().equals("water");
    }

    private static List<List<Port>> groups(List<Port> ports) {
        List<List<Port>> groups = new ArrayList<>();
        double flow = 0;
        for (Port port : ports) {
            if (groups.isEmpty() || flow + port.perSecond() > PUMP_CAPACITY) {
                groups.add(new ArrayList<>());
                flow = 0;
            }
            groups.getLast().add(port);
            flow += port.perSecond();
        }
        return groups;
    }
}
