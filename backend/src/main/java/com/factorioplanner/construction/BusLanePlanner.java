package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Port;

import java.util.ArrayList;
import java.util.DoubleSummaryStatistics;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.IntStream;

/** Counts branches and assigns output belts before the bus occupies any tiles. */
final class BusLanePlanner {

    /**
     * What one belt surely carries when several areas share it. The last output only finds gaps between the items of the
     * others, and areas do not empty both sides of a belt quite alike.
     */
    private static final double SHARED_BELT = 0.85;

    private final List<ItemNet> shared;
    private final boolean isLoose;

    BusLanePlanner(List<ItemNet> shared, boolean isLoose) {
        this.shared = shared;
        this.isLoose = isLoose;
    }

    List<BusItem> plan(List<BusSchedule.Band> bands) {
        List<BusModule> modules = bands.stream().flatMap(b -> b.modules().stream()).toList();
        Map<BusModule, Boolean> sides = new HashMap<>();
        bands.forEach(b -> b.modules().forEach(m -> sides.put(m, b.isEast())));
        Set<ItemNet> smelted = new HashSet<>();
        for (BusModule module : modules) {
            if (module.isSmelting()) {
                shared.stream().filter(n -> module.touches(n) && module.makes(n)).forEach(smelted::add);
            }
        }
        List<BusItem> items = new ArrayList<>();
        for (ItemNet net : shared) {
            BusItem item = new BusItem(net);
            countPorts(item, modules, sides);
            if (item.uses == 0 && !(net.isSupplied && net.isDelivered)) {
                continue;
            }
            if (item.isFluid()) {
                item.columns = new int[1];
            } else {
                item.suppliedLanes = net.isSupplied ? suppliedLanes(net, modules) : 0;
                item.isEvenedOut = item.tapsLeft() > 0 || net.delivery > item.usableBelt() / 2;
                planLanes(item, modules, smelted);
            }
            items.add(item);
        }
        return items;
    }

    private static void countPorts(BusItem item, List<BusModule> modules, Map<BusModule, Boolean> sides) {
        ItemNet net = item.net;
        item.firstModule = net.isSupplied ? -1 : Integer.MAX_VALUE;
        item.lastModule = net.isDelivered ? Integer.MAX_VALUE : -1;
        DoubleSummaryStatistics demand = new DoubleSummaryStatistics();
        for (int i = 0; i < modules.size(); i++) {
            BusModule module = modules.get(i);
            if (!module.touches(net)) {
                continue;
            }
            int previousUses = item.uses;
            if (module.uses(net)) {
                for (Port port : module.ports(true)) {
                    if (port.itemId().equals(net.item)) {
                        demand.accept(port.perSecond());
                        item.branchSides.addLast(sides.get(module));
                        if (item.needsTwoBranches(port)) {
                            item.branchSides.addLast(sides.get(module));
                        }
                        item.uses++;
                    }
                }
            }
            if (module.makes(net)) {
                int outputs = (int) module.ports(false).stream().filter(p -> p.itemId().equals(net.item)).count();
                item.joinsLeft += outputs;
                item.uses += outputs;
            }
            if (item.uses > previousUses) {
                item.firstModule = Math.min(item.firstModule, i);
                item.lastModule = Math.max(item.lastModule, i);
            }
        }
        item.demand = net.delivery + demand.getSum();
        item.wholeDemand = item.demand;
    }

    /** So many that all machines can start at once. Until their belts are full, none of them stops, and the last ones would get nothing. */
    private static int suppliedLanes(ItemNet net, List<BusModule> modules) {
        double rush = modules.stream().filter(m -> m.touches(net) && m.uses(net)).mapToDouble(m -> m.rush(net, false)).average().orElse(1);
        return Math.max(1, (int) Math.ceil(net.supply * rush / (net.beltRate() * SHARED_BELT) - 1e-3));
    }

    /** Decides which belt of the bus each output of an area goes to. */
    private void planLanes(BusItem item, List<BusModule> modules, Set<ItemNet> smelted) {
        double belt = item.net.belt.itemsPerSecond();
        List<Double> loads = new ArrayList<>();
        for (BusModule module : modules) {
            if (!module.touches(item.net) || !module.makes(item.net)) {
                continue;
            }
            double rush = module.rush(item.net, true);
            for (Port port : module.ports(false)) {
                if (!port.itemId().equals(item.net.item)) {
                    continue;
                }
                // Only what is on both sides of a belt can share it.
                boolean canShare = !isLoose && item.isEvenedOut && port.perSecond() <= belt * BusItem.JUNCTION_SHARE;
                double load = canShare ? Math.min(belt, port.perSecond() * rush * item.net.reserve) : belt;
                int lane = IntStream.range(0, loads.size()).filter(i -> loads.get(i) + load <= belt * SHARED_BELT).findFirst().orElse(loads.size());
                if (lane == loads.size()) {
                    loads.add(load);
                } else {
                    loads.set(lane, loads.get(lane) + load);
                }
                item.laneOf.computeIfAbsent(module, m -> new HashMap<>()).put(port, lane);
                // Makers that could give more often wait for something themselves.
                item.shares.bring(port.perSecond() * Math.min(rush, 1 + RowTask.SPARE));
            }
        }
        int lanes = item.suppliedLanes + loads.size();
        boolean isSmall = item.tapsLeft() > 0 && lanes > 1 && item.net.delivery <= item.wholeDemand * BusItem.SMALL_SHARE;
        boolean madeFromPlates = isMadeFromPlates(item.net, modules, smelted);
        item.keepsBelt = item.net.isDelivered && item.net.beltsAtEnd <= 1 && item.net.delivery <= belt * BusItem.SIDE_SHARE
                && (isSmall || !madeFromPlates && modules.stream().filter(m -> m.touches(item.net) && m.uses(item.net)).limit(2).count() > 1);
        item.isCostly = !item.net.isSupplied && !madeFromPlates;
        item.columns = new int[Math.max(lanes, item.net.beltsAtEnd) + item.firstLane()];
        item.shares.bring(belt * item.suppliedLanes);
    }

    /**
     * Whether the item comes from outside or its makers need nothing but plates, as gears do. Costlier ones, such as advanced circuits,
     * run short sooner. When what stands at the end of the bus then took its share from the belt with the branches, nothing would be
     * left for the last area, while the one before it fills its belts with a product that is useless without the other.
     */
    private boolean isMadeFromPlates(ItemNet net, List<BusModule> modules, Set<ItemNet> smelted) {
        return modules.stream().filter(m -> m.touches(net) && m.makes(net)).allMatch(m -> m.isSmelting()
                || shared.stream().filter(n -> m.touches(n) && m.uses(n))
                .allMatch(n -> n.isSupplied || smelted.contains(n)));
    }
}
