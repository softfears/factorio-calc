package com.factorioplanner.construction;

import com.factorioplanner.production.Reinforcement;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What one blueprint has to hold.
 *
 * @param tasks     machines by element of the plan
 * @param omissions machines of the whole plan that no blueprint has
 * @param copies    how many of these factories make what the plan wants
 */
record BuildTask(Map<String, RowTask> tasks, List<ItemNet> nets, Laboratories laboratories, List<ConstructedFactory.Omission> omissions, int copies) {

    int machines() {
        return tasks.values().stream().mapToInt(RowTask::machines).sum();
    }

    /** More machines for what ran short in the game. Those that work without a break are limited by their inserters, so more would only wait. */
    BuildTask reinforced(Reinforcement reinforcement) {
        if (reinforcement == null || reinforcement.machines().isEmpty()) {
            return this;
        }
        Map<String, RowTask> stronger = new LinkedHashMap<>();
        tasks.forEach((id, task) -> stronger.put(id, nets.stream().anyMatch(n -> n.isNonstop(id)) ? task
                : task.reinforced(reinforcement.ofMachines(task.process().recipe()))));
        return new BuildTask(stronger, nets, laboratories, omissions, copies);
    }

    /** The task of one of several equal factories that work side by side. */
    BuildTask divided(int parts) {
        if (parts == 1) {
            return this;
        }
        Map<String, RowTask> shares = new LinkedHashMap<>();
        tasks.forEach((id, task) -> shares.put(id, task.share(parts)));
        return new BuildTask(shares, nets.stream().map(n -> n.part(parts)).toList(), laboratories.part(parts), omissions, copies * parts);
    }

    /** So many equal factories that one lane of a belt can bring all packs of a kind to the laboratories. */
    int partsForPacks() {
        double parts = laboratories.lines().stream().mapToDouble(line -> nets.stream().filter(n -> line.carries(n.item)).mapToDouble(n -> n.delivery)
                .max().orElse(0) / line.capacity()).max().orElse(0);
        double used = laboratories.lines().stream().mapToDouble(l -> Math.max(laboratories.use(l.west()), l.east() == null ? 0 : laboratories.use(l.east()))
                / l.capacity()).max().orElse(0);
        return Math.max(1, (int) Math.ceil(Math.max(parts, used) - 1e-6));
    }
}
