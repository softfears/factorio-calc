package com.factorioplanner.construction;

import com.factorioplanner.defence.Defence;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;

/** Spreads the chosen turrets along one side, so that each kind covers the whole side. */
final class TurretRow {

    /** How overdue every kind is at the start of a side, so that even the rarest one stands there at least once. */
    private static final double FIRST = 3;

    /**
     * @param along first tile
     * @param width tiles along the side, with what supplies the turret beside it
     */
    record Placement(Defence turret, int along, int width) {
    }

    private TurretRow() {
    }

    /** @param overlap how many turrets of a kind stand within the length of their range */
    static List<Placement> fill(List<Defence> turrets, Map<Defence, Integer> widths, int overlap, int from, int to, IntPredicate isFree) {
        Map<Defence, Double> last = new HashMap<>();
        turrets.forEach(t -> last.put(t, from - FIRST * t.range() / overlap));
        // Where several are equally overdue, the widest goes first, because the others still fit into what is left.
        List<Defence> byWidth = turrets.stream().sorted(Comparator.comparing(widths::get).reversed()).toList();
        List<Placement> placements = new ArrayList<>();
        int along = from;
        while (along < to) {
            Defence best = null;
            double bestDue = 1;
            for (Defence turret : byWidth) {
                double due = (along - last.get(turret)) * overlap / turret.range();
                if ((due > bestDue || best == null && due == 1) && fits(along, widths.get(turret), to, isFree)) {
                    best = turret;
                    bestDue = due;
                }
            }
            if (best == null) {
                along++;
                continue;
            }
            placements.add(new Placement(best, along, widths.get(best)));
            last.put(best, (double) along);
            along += widths.get(best);
        }
        return placements;
    }

    private static boolean fits(int along, int width, int to, IntPredicate isFree) {
        for (int i = along; i < along + width; i++) {
            if (i >= to || !isFree.test(i)) {
                return false;
            }
        }
        return true;
    }
}
