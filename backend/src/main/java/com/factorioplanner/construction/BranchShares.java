package com.factorioplanner.construction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Follows one item along the main bus and tells how much of it each area gets while all of them still fill their machines and
 * belts. For slow products such as electric furnaces that takes hours, so until then an unlucky order of branches starves an
 * area whose machines would have been enough.
 */
final class BranchShares {

    /** Part of the nearest belt that a branch gets while everything behind it takes what it can. */
    static final double HALF = 0.5;
    static final double QUARTER = 0.25;
    static final double FIRST = 1;
    static final double LAST = 0;

    /**
     * @param user   {@code null} for the end of the bus
     * @param needed planned stream
     * @param most   what the machines take when none of them stops
     */
    private record Branch(BusModule user, double share, double needed, double most) {
    }

    private final double belt;
    private final List<Branch> branches = new ArrayList<>();
    private double made;

    /** @param belt items per second on one belt */
    BranchShares(double belt) {
        this.belt = belt;
    }

    /** @param most what surely comes to the bus */
    void bring(double most) {
        made += most;
    }

    /** What stands at the end of the bus. Its belt is so long that it takes all it can get for hours. */
    void end(double share, double needed) {
        branches.add(new Branch(null, share, needed, belt));
    }

    void branch(BusModule user, double share, double needed, double most) {
        branches.add(new Branch(user, share, needed, most));
    }

    /** @return part of its planned stream that the worst supplied area gets, at most 1 */
    double worst() {
        double left = made;
        double behind = branches.stream().mapToDouble(Branch::most).sum();
        Map<BusModule, double[]> users = new HashMap<>();
        for (Branch branch : branches) {
            behind -= branch.most;
            double nearest = Math.min(left, belt);
            double taken = Math.min(Math.min(branch.most, nearest), Math.max(branch.share * nearest, left - behind));
            left -= taken;
            double[] sums = users.computeIfAbsent(branch.user, u -> new double[2]);
            sums[0] += taken;
            sums[1] += branch.needed;
        }
        return users.values().stream().mapToDouble(sums -> sums[0] / sums[1]).reduce(1, Math::min);
    }
}
