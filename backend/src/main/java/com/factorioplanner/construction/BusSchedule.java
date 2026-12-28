package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.production.BusSide;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Decides on which edge of the main bus each area stands and in which order they are built. With areas on both edges
 * the next one goes where it can start first, and among equals the one with the longest chain of areas behind it.
 */
final class BusSchedule {

    record Place(BusModule module, boolean isEast) {
    }

    private BusSchedule() {
    }

    /** @param modules suppliers before the areas that need them */
    static List<Place> places(List<BusModule> modules, Collection<ItemNet> shared, BusSide side) {
        if (side != BusSide.BOTH) {
            return modules.stream().map(m -> new Place(m, side == BusSide.RIGHT)).toList();
        }
        Map<BusModule, List<BusModule>> users = new HashMap<>();
        Map<BusModule, Integer> openSuppliers = new HashMap<>();
        for (int i = 0; i < modules.size(); i++) {
            BusModule supplier = modules.get(i);
            List<BusModule> later = modules.subList(i + 1, modules.size()).stream()
                    .filter(m -> shared.stream().anyMatch(n -> supplier.makes(n) && m.uses(n))).toList();
            users.put(supplier, later);
            later.forEach(m -> openSuppliers.merge(m, 1, Integer::sum));
        }
        Map<BusModule, Integer> chain = new HashMap<>();
        for (BusModule module : modules.reversed()) {
            chain.put(module, height(module) + users.get(module).stream().mapToInt(chain::get).max().orElse(0));
        }

        Map<BusModule, Integer> earliest = new HashMap<>();
        int[] ends = new int[2];
        List<BusModule> left = new ArrayList<>(modules);
        List<Place> places = new ArrayList<>();
        while (!left.isEmpty()) {
            int edge = ends[1] <= ends[0] ? 1 : 0;
            BusModule next = null;
            for (BusModule module : left) {
                if (openSuppliers.getOrDefault(module, 0) == 0 && (next == null || comesBefore(module, next, ends[edge], earliest, chain))) {
                    next = module;
                }
            }
            left.remove(next);
            places.add(new Place(next, edge == 1));
            int end = Math.max(ends[edge], earliest.getOrDefault(next, 0)) + height(next);
            ends[edge] = end;
            for (BusModule user : users.get(next)) {
                earliest.merge(user, end, Math::max);
                openSuppliers.merge(user, -1, Integer::sum);
            }
        }
        return places;
    }

    private static boolean comesBefore(BusModule module, BusModule other, int free, Map<BusModule, Integer> earliest, Map<BusModule, Integer> chain) {
        int start = Math.max(free, earliest.getOrDefault(module, 0));
        int otherStart = Math.max(free, earliest.getOrDefault(other, 0));
        return start < otherStart || start == otherStart && chain.get(module) > chain.get(other);
    }

    /** Rows for the machines, and about one for every belt that leads to them or back. */
    private static int height(BusModule module) {
        List<PlacedEntity> entities = module.result.site().entities();
        List<Port> ports = module.result.ports();
        return entities.stream().mapToInt(e -> e.top() + e.height()).max().orElse(0) - entities.stream().mapToInt(PlacedEntity::top).min().orElse(0)
                + ports.size();
    }
}
