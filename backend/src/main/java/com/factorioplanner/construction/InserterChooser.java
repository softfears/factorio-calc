package com.factorioplanner.construction;

import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Inserter;
import com.factorioplanner.logistics.LogisticsCalculator;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Picks inserters for one side of a machine: the plan's kind, or a faster one that the player has when there is no room for enough of them. */
final class InserterChooser {

    /**
     * Taking from a moving belt is slower than the chest-to-chest speed of the dataset. In Factorio 2.1.28 two fast
     * inserters picking two items from one belt reached 72% of it.
     */
    private static final double BELT_EFFICIENCY = 0.7;

    /**
     * @param near      inserters for the belt next to them
     * @param farCount  long-handed inserters for the belt behind it
     * @param nearShare part of the needed throughput they reach, at most 1
     * @param upgrade   how many kinds faster than the plan's inserter
     */
    record Choice(Inserter near, int nearCount, int farCount, double nearShare, double farShare, int upgrade) {

        double share() {
            return Math.min(nearShare, farShare);
        }
    }

    private final LogisticsCalculator logistics;
    private final List<Inserter> ordinary;
    private final Inserter longHanded;
    /** Before 2.0 only a special inserter had a filter. */
    private final Inserter withFilter;

    InserterChooser(GameDataset dataset, LogisticsCalculator logistics) {
        this.logistics = logistics;
        List<Inserter> all = dataset.content().inserters();
        this.withFilter = all.stream().filter(i -> i.id().contains("filter")).findFirst().orElse(null);
        this.longHanded = all.stream().filter(i -> i.reach() == 2).findFirst().orElse(null);
        Inserter planned = logistics.inserter();
        List<Inserter> usable = all.stream().filter(i -> i.reach() == 1 && !i.id().contains("filter") && !i.id().contains("burner")
                && (!i.beltStacking() || i.equals(planned))).sorted(Comparator.comparingDouble(logistics::inserterCapacity)).toList();
        String bestId = logistics.bestInserterId();
        double most = bestId == null ? Double.MAX_VALUE : logistics.inserterCapacity(dataset.inserter(bestId));
        double least = usable.contains(planned) ? logistics.inserterCapacity(planned) : 0;
        this.ordinary = usable.stream().filter(i -> i.equals(planned) || logistics.inserterCapacity(i) > least && logistics.inserterCapacity(i) <= most).toList();
    }

    boolean hasLongHanded() {
        return longHanded != null;
    }

    Inserter longHanded() {
        return longHanded;
    }

    /** Whether every inserter can hold a filter. */
    boolean canFilterFar() {
        return withFilter == null;
    }

    /**
     * @param nearRate items per second for the nearer belt; 0 without one
     * @param room     free tiles beside the machine
     * @param filtered whether the nearer inserters must hold a filter
     */
    Choice choose(double nearRate, double farRate, int room, boolean filtered) {
        return choose(nearRate, farRate, room, filtered, 1);
    }

    /** @param wanted part of the rates that is enough, because the machine is not planned to work all the time */
    Choice choose(double nearRate, double farRate, int room, boolean filtered, double wanted) {
        List<Inserter> kinds = filtered && withFilter != null ? List.of(withFilter) : ordinary;
        List<Choice> choices = new ArrayList<>();
        for (int i = 0; i < kinds.size(); i++) {
            Choice choice = fit(kinds.get(i), nearRate, farRate, room, wanted, i);
            choices.add(choice);
            if (choice.share() >= wanted - 1e-9) {
                return choice;
            }
        }
        return choices.stream().max(Comparator.comparingDouble(Choice::share)).orElseThrow();
    }

    private Choice fit(Inserter kind, double nearRate, double farRate, int room, double wanted, int upgrade) {
        double nearCapacity = logistics.inserterCapacity(kind) * BELT_EFFICIENCY;
        double farCapacity = longHanded == null ? 1 : logistics.inserterCapacity(longHanded) * BELT_EFFICIENCY;
        int near = count(nearRate * wanted, nearCapacity);
        int far = count(farRate * wanted, farCapacity);
        while (near + far > room && near + far > 0) {
            boolean dropNear = far <= (farRate > 0 ? 1 : 0)
                    || near > 1 && (near - 1) * nearCapacity / nearRate >= (far - 1) * farCapacity / farRate;
            if (dropNear) {
                near--;
            } else {
                far--;
            }
        }
        return new Choice(kind, near, far, share(near, nearCapacity, nearRate), share(far, farCapacity, farRate), upgrade);
    }

    private static int count(double rate, double capacity) {
        return rate <= 0 ? 0 : Math.max(1, (int) Math.ceil(rate / capacity - 1e-9));
    }

    private static double share(int count, double capacity, double rate) {
        return rate <= 0 ? 1 : Math.min(1, count * capacity / rate);
    }
}
