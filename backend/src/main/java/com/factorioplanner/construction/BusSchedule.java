package com.factorioplanner.construction;

import com.factorioplanner.production.BusSide;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Decides on which edge of the main bus each area stands and in which order they are built. The next one goes to the
 * edge that is shorter so far, so both edges fill up evenly. Areas that do not need each other can stand one behind
 * another; together they make a band.
 */
final class BusSchedule {

    /**
     * @param modules from the bus outwards
     * @param isLast  whether it belongs to the block of science packs below everything else
     */
    record Band(List<BusModule> modules, boolean isEast, boolean isLast) {
    }

    /** A taller area behind a lower one leaves free space at the bus. */
    private static final double HEIGHT_ACCEPTED = 1.3;
    /** How much the order may differ from the best guess. */
    private static final double VARIATION = 0.6;

    /** Areas for packs that stand one behind another. */
    private static final int PACKS_IN_BAND = 3;

    private final List<BusModule> modules;
    /** Areas that make science packs, in their fixed order. */
    private final List<BusModule> packs;
    private final BusSide side;
    private final int depth;
    private final Map<BusModule, List<BusModule>> users = new HashMap<>();
    private final Map<BusModule, Integer> suppliers = new HashMap<>();
    private final Map<BusModule, Integer> chain = new HashMap<>();

    /**
     * @param modules suppliers before the areas that need them
     * @param shared  what travels on the bus
     * @param packOrder science packs in the order in which they stand
     * @param depth   columns beside the bus that a band may take, unless a single area needs more
     */
    BusSchedule(List<BusModule> modules, Collection<ItemNet> shared, List<String> packOrder, BusSide side, int depth) {
        this.side = side;
        this.depth = depth;
        for (int i = 0; i < modules.size(); i++) {
            BusModule supplier = modules.get(i);
            List<BusModule> later = modules.subList(i + 1, modules.size()).stream()
                    .filter(m -> shared.stream().anyMatch(n -> supplier.makes(n) && m.uses(n))).toList();
            users.put(supplier, later);
            later.forEach(m -> suppliers.merge(m, 1, Integer::sum));
        }
        for (BusModule module : modules.reversed()) {
            chain.put(module, rows(module) + users.get(module).stream().mapToInt(chain::get).max().orElse(0));
        }
        this.packs = modules.stream().filter(m -> m.rank(packOrder) >= 0 && users.get(m).isEmpty())
                .sorted(Comparator.comparingInt(m -> m.rank(packOrder))).toList();
        this.modules = modules.stream().filter(m -> !packs.contains(m)).toList();
    }

    /** @param attempt 0 for the best guess, other numbers for arrangements that are not far from it */
    List<Band> bands(int attempt) {
        Random random = new Random(attempt);
        Map<BusModule, Double> urgency = new HashMap<>();
        modules.forEach(m -> urgency.put(m, chain.get(m) * (attempt == 0 ? 1 : 1 + VARIATION * (random.nextDouble() - 0.5))));
        Map<BusModule, Integer> earliest = new HashMap<>();
        Map<BusModule, Integer> openSuppliers = new HashMap<>(suppliers);
        int[] ends = new int[2];
        List<BusModule> left = new ArrayList<>(modules);
        List<Band> bands = new ArrayList<>();
        while (!left.isEmpty()) {
            int edge = side == BusSide.RIGHT || side == BusSide.BOTH && ends[1] <= ends[0] ? 1 : 0;
            int free = ends[edge];
            List<BusModule> ready = left.stream().filter(m -> openSuppliers.getOrDefault(m, 0) == 0)
                    .sorted(Comparator.comparingInt((BusModule m) -> Math.max(free, earliest.getOrDefault(m, 0))).thenComparing(m -> -urgency.get(m))).toList();
            BusModule first = ready.getFirst();
            int start = Math.max(free, earliest.getOrDefault(first, 0));
            List<BusModule> band = new ArrayList<>(List.of(first));
            int width = first.width();
            for (BusModule module : ready.subList(1, ready.size())) {
                if (width + module.width() < depth && earliest.getOrDefault(module, 0) <= start && module.height() <= first.height() * HEIGHT_ACCEPTED) {
                    band.add(module);
                    width += module.width() + 1;
                }
            }
            left.removeAll(band);
            bands.add(new Band(band, edge == 1, false));
            int end = start + band.stream().mapToInt(BusModule::height).max().orElse(0) + band.stream().mapToInt(m -> m.result.ports().size()).sum();
            ends[edge] = end;
            for (BusModule module : band) {
                for (BusModule user : users.get(module)) {
                    earliest.merge(user, end, Math::max);
                    openSuppliers.merge(user, -1, Integer::sum);
                }
            }
        }
        bands.addAll(packBands());
        return bands;
    }

    /** One block below everything else, the same in every arrangement. */
    private List<Band> packBands() {
        List<Band> bands = new ArrayList<>();
        int inBand = side == BusSide.BOTH ? Math.clamp(Math.ceilDiv(packs.size(), 2), 1, PACKS_IN_BAND) : PACKS_IN_BAND;
        for (int i = 0; i < packs.size(); i += inBand) {
            boolean isEast = side == BusSide.RIGHT || side == BusSide.BOTH && bands.size() % 2 == 1;
            bands.add(new Band(packs.subList(i, Math.min(packs.size(), i + inBand)), isEast, true));
        }
        return bands;
    }

    /** Rows for the machines, and about one for every belt that leads to them or back. */
    private static int rows(BusModule module) {
        return module.height() + module.result.ports().size();
    }
}
