package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Port;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** A lucky U-235 drop makes ten cells, but cannot sustain a large plant until enrichment starts. */
final class ReactorStartup {
    private ReactorStartup() {}

    static void protect(BuildingSite site, Pole pole, String belt, List<Port> ports, List<String> warnings) {
        var latches = site.entities().stream().filter(e -> e.details() instanceof PlacedEntity.KovarexStartupLatch).toList();
        var outputs = ports.stream().filter(p -> !p.isInput() && p.itemId().equals("uranium-fuel-cell")).toList();
        if (latches.size() != 1 || outputs.size() != 1) return;
        var latch = latches.getFirst();
        var output = outputs.getFirst();
        // Prefer the end of the service extension, but allow a pole nearer the assembler.
        for (int i = 0; i <= 8; i++) {
            var tile = output.ahead(-i);
            var part = site.at(tile).orElse(null);
            if (part == null || !part.name().equals(belt) || !(part.details() instanceof PlacedEntity.Plain)
                    || part.direction().ordinal() != output.edge().ordinal()) break;
            var path = path(site, pole, latch, part);
            if (path.isEmpty()) continue;
            var gate = PlacedEntity.small(belt, tile, part.direction(), new PlacedEntity.FuelGate());
            site.remove(part);
            site.add(gate);
            var previous = latch;
            for (var relay : path) {
                site.redWire(previous, previous == latch, relay, false);
                previous = relay;
            }
            site.redWire(previous, false, gate, false);
            warnings.add("Taśma z ogniwami czeka na gotowość Kovarexa. Podłącz rudę i wodę przed rozruchem.");
            return;
        }
        warnings.add("Brak połączenia sterującego taśmą ogniw. Poczekaj z pełnym obciążeniem na rozruch Kovarexa.");
    }

    /** Relay the existing start signal through poles only. Never bridge other signal networks. */
    private static List<PlacedEntity> path(BuildingSite site, Pole pole, PlacedEntity latch, PlacedEntity gate) {
        var relays = site.entities().stream().filter(e -> e.name().equals(pole.id())).toList();
        var queue = new ArrayDeque<PlacedEntity>();
        var parent = new HashMap<PlacedEntity, PlacedEntity>();
        double reach = Math.min(9, pole.wireReach());
        queue.add(latch);
        while (!queue.isEmpty()) {
            var current = queue.removeFirst();
            if (current != latch && near(current, gate, reach)) {
                var route = new ArrayList<PlacedEntity>();
                for (var p = current; p != latch; p = parent.get(p)) route.add(p);
                return route.reversed();
            }
            for (var next : relays) {
                if (!parent.containsKey(next) && near(current, next, reach)) {
                    parent.put(next, current);
                    queue.add(next);
                }
            }
        }
        return List.of();
    }

    private static boolean near(PlacedEntity a, PlacedEntity b, double reach) {
        return Math.hypot(a.centreX() - b.centreX(), a.centreY() - b.centreY()) <= reach;
    }
}
