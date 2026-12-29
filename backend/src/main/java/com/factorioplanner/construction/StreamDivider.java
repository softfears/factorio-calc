package com.factorioplanner.construction;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Divides the machines of a large factory so that each part works for one belt of users. Streams of many belts then
 * become single belts that have nothing to do with each other, which are far easier to lay. Machines whose items fill
 * more belts than their ingredients, such as those for cables, are given to the users that they can stand beside.
 */
final class StreamDivider {

    /** Part of a belt that users may need beyond what it carries, because machines do not divide evenly. */
    private static final double ACCEPTED_OVERLOAD = 0.01;
    /** Part of a machine that is only an inexact sum. Anything more needs another machine, or the last users on the belt starve. */
    private static final double ROUNDING_ERROR = 1e-6;
    /** Part of a belt from which it pays to give a user its own makers. */
    private static final double WORTH_HANDING_OVER = 0.25;

    /** Users that share one belt, or one that has its own makers. */
    private static final class Share {
        final Set<String> users = new LinkedHashSet<>();
        double demand;
        double delivery;
        boolean isDirect;

        void add(String user, double rate) {
            users.add(user);
            demand += rate;
        }
    }

    private final RowDesigner designer;
    private final Pole pole;
    private final Map<String, RowTask> tasks = new LinkedHashMap<>();
    private final List<ItemNet> nets = new ArrayList<>();
    /** Machines that already stand beside the ones they work for or get items from. */
    private final Set<String> paired = new HashSet<>();
    private final Map<String, Integer> parts = new HashMap<>();

    StreamDivider(RowDesigner designer, Collection<RowTask> tasks, List<ItemNet> nets, Pole pole) {
        this.designer = designer;
        this.pole = pole;
        tasks.forEach(t -> this.tasks.put(t.nodeId(), t));
        nets.forEach(n -> this.nets.add(n.copy()));
        divide();
    }

    List<RowTask> tasks() {
        return List.copyOf(tasks.values());
    }

    List<ItemNet> nets() {
        return nets;
    }

    /** From the products back to the raw materials, because the parts of the users decide those of the makers. */
    private void divide() {
        Set<String> open = new LinkedHashSet<>(tasks.keySet());
        while (true) {
            RowTask next = open.stream().filter(id -> nets.stream().filter(n -> n.producers.contains(id)).allMatch(n -> n.consumers.stream().noneMatch(open::contains)))
                    .map(tasks::get).max(Comparator.comparingDouble(StreamDivider::made)).orElse(null);
            if (next == null) {
                return;
            }
            open.remove(next.nodeId());
            makers(next).forEach(this::divideByIngredients);
        }
    }

    private static double made(RowTask task) {
        return task.outputs().keySet().stream().mapToDouble(i -> task.machines() * task.plannedRate(i, true)).sum();
    }

    private static double capacity(ItemNet net) {
        return net.belt.itemsPerSecond() * TrackPlanner.USABLE_SHARE / (1 + RowTask.SPARE);
    }

    private double demand(String user, ItemNet net) {
        RowTask task = tasks.get(user);
        return task.machines() * task.plannedRate(net.item, false);
    }

    // --- users -----------------------------------------------------------------------------------

    /** Divides machines so that one belt of each ingredient is enough for a part. */
    private void divideByIngredients(String id) {
        RowTask task = tasks.get(id);
        if (paired.contains(id)) {
            return;
        }
        double belts = 1;
        for (ItemNet net : nets) {
            if (net.belt != null && net.consumers.contains(id) && !net.producers.contains(id)) {
                double demand = demand(id, net);
                RowTask maker = expandingMaker(net);
                double needed = maker == null || !task.fluids().isEmpty() ? demand / capacity(net)
                        : nets.stream().filter(n -> n.belt != null && n.consumers.contains(maker.nodeId()))
                        .mapToDouble(n -> demand * maker.fullRate(n.item, false) / maker.fullRate(net.item, true) / capacity(n)).max().orElse(0);
                belts = Math.max(belts, needed);
            }
        }
        int count = Math.min(task.machines(), (int) Math.ceil(belts - ACCEPTED_OVERLOAD));
        if (count > 1) {
            int[] machines = new int[count];
            for (int i = 0; i < count; i++) {
                machines[i] = task.machines() / count + (i < task.machines() % count ? 1 : 0);
            }
            replace(task, machines, null);
        }
    }

    /** @return the only maker of the item if it makes more items than it takes, so that it should stand beside the users */
    private RowTask expandingMaker(ItemNet net) {
        if (net.isSupplied || net.producers.size() != 1) {
            return null;
        }
        RowTask maker = tasks.get(net.producers.iterator().next());
        boolean isExpanding = maker.outputs().size() == 1 && maker.fluids().isEmpty()
                && maker.fullRate(net.item, true) > maker.inputs().values().stream().mapToDouble(r -> r).sum();
        return isExpanding ? maker : null;
    }

    // --- makers ----------------------------------------------------------------------------------

    /** @return the parts of these machines, each working for users that one belt can serve */
    private List<String> makers(RowTask task) {
        List<ItemNet> made = nets.stream().filter(n -> n.producers.contains(task.nodeId())).toList();
        if (made.size() != 1 || made.getFirst().belt == null) {
            return List.of(task.nodeId());
        }
        ItemNet net = made.getFirst();
        if (net.isSupplied || net.producers.size() != 1 || net.consumers.contains(task.nodeId())) {
            return List.of(task.nodeId());
        }
        List<String> direct = new ArrayList<>(net.consumers.stream().filter(u -> canStandBeside(task, u, net))
                .sorted(Comparator.comparingDouble((String u) -> demand(u, net)).reversed()).toList());
        while (true) {
            List<Share> shares = shares(net, direct);
            if (shares.size() < 2) {
                return List.of(task.nodeId());
            }
            int[] machines = machines(task, net, shares);
            int impossible = impossible(task, net, shares, machines);
            if (impossible < 0) {
                return replace(task, machines, new Division(net, shares));
            }
            direct.removeAll(shares.get(impossible).users);
        }
    }

    private boolean canStandBeside(RowTask maker, String user, ItemNet net) {
        return maker.fluids().isEmpty() && tasks.get(user).fluids().isEmpty() && !paired.contains(user)
                && demand(user, net) >= WORTH_HANDING_OVER * capacity(net);
    }

    /** Fills belts with users, the largest first. */
    private List<Share> shares(ItemNet net, List<String> direct) {
        List<Share> shares = new ArrayList<>();
        for (String user : direct) {
            Share share = new Share();
            share.isDirect = true;
            share.add(user, demand(user, net));
            shares.add(share);
        }
        List<Share> belts = new ArrayList<>();
        net.consumers.stream().filter(u -> !direct.contains(u)).sorted(Comparator.comparingDouble((String u) -> demand(u, net)).reversed())
                .forEach(u -> roomiest(belts, demand(u, net), net).add(u, demand(u, net)));
        double left = net.isDelivered ? net.delivery : 0;
        while (left > 1e-9) {
            double rate = Math.min(left, capacity(net));
            Share share = roomiest(belts, rate, net);
            share.demand += rate;
            share.delivery += rate;
            left -= rate;
        }
        shares.addAll(belts);
        return shares;
    }

    private static Share roomiest(List<Share> belts, double rate, ItemNet net) {
        return belts.stream().filter(s -> s.demand + rate <= capacity(net) * (1 + 1e-6)).findFirst().orElseGet(() -> {
            belts.add(new Share());
            return belts.getLast();
        });
    }

    /** @return machines for each share, together sometimes a few more than planned because each share needs whole ones */
    private int[] machines(RowTask task, ItemNet net, List<Share> shares) {
        double each = task.fullRate(net.item, true) * designer.largestShare(task);
        int[] machines = shares.stream().mapToInt(s -> Math.max(1, (int) Math.ceil(s.demand * (net.isDelivered ? 1 : 1 + RowTask.SPARE) / each - ROUNDING_ERROR))).toArray();
        int left = task.machines();
        for (int count : machines) {
            left -= count;
        }
        for (; left > 0; left--) {
            int busiest = 0;
            for (int i = 1; i < machines.length; i++) {
                if (shares.get(i).demand / machines[i] > shares.get(busiest).demand / machines[busiest]) {
                    busiest = i;
                }
            }
            machines[busiest]++;
        }
        return machines;
    }

    /** @return number of a share whose makers cannot pass the item on directly, or -1 */
    private int impossible(RowTask task, ItemNet net, List<Share> shares, int[] machines) {
        for (int i = 0; i < machines.length; i++) {
            if (shares.get(i).isDirect) {
                RowTask user = tasks.get(shares.get(i).users.iterator().next());
                RowTask maker = task.part(task.nodeId(), machines[i], utilization(task, net, shares.get(i), machines[i]));
                if (new DirectDesigner(designer, pole, maker, user, net.item).fewestBlocks(BlockDivider.WIDEST).isEmpty()) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static double utilization(RowTask task, ItemNet net, Share share, int machines) {
        return Math.min(1, share.demand / (machines * task.fullRate(net.item, true)));
    }

    // --- parts -----------------------------------------------------------------------------------

    /** @param shares users of each part */
    private record Division(ItemNet net, List<Share> shares) {
    }

    /** @param division {@code null} when all parts go on working for the same users */
    private List<String> replace(RowTask task, int[] machines, Division division) {
        List<String> ids = new ArrayList<>();
        tasks.remove(task.nodeId());
        for (int i = 0; i < machines.length; i++) {
            String root = task.nodeId().split("#")[0];
            String id = root + "#" + parts.merge(root, 1, Integer::sum);
            ids.add(id);
            tasks.put(id, task.part(id, machines[i], division == null ? task.utilization() : utilization(task, division.net(), division.shares().get(i), machines[i])));
        }
        for (ItemNet net : nets) {
            for (Set<String> ends : List.of(net.producers, net.consumers)) {
                if (ends.remove(task.nodeId())) {
                    ends.addAll(ids);
                }
            }
        }
        if (division != null) {
            nets.remove(division.net());
            for (int i = 0; i < ids.size(); i++) {
                Share share = division.shares().get(i);
                ItemNet net = division.net().copy();
                net.producers.retainAll(Set.of(ids.get(i)));
                net.consumers.retainAll(share.users);
                net.delivery = share.delivery;
                net.isDelivered = share.delivery > 0;
                nets.add(net);
                if (share.isDirect) {
                    paired.add(ids.get(i));
                    paired.addAll(share.users);
                }
            }
        }
        return ids;
    }
}
