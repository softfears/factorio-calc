package com.factorioplanner.calculation;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Finds groups of processes that feed each other: strongly connected components (Tarjan's algorithm). */
public final class CycleDetector {

    /** @param items items passed between the members of the loop */
    public record Loop(List<Process> processes, Set<String> items) {
    }

    private final Map<Process, List<Process>> suppliers = new HashMap<>();
    private final Map<Process, Integer> index = new HashMap<>();
    private final Map<Process, Integer> lowLink = new HashMap<>();
    private final Deque<Process> stack = new ArrayDeque<>();
    private final Set<Process> onStack = new LinkedHashSet<>();
    private final List<Loop> loops = new ArrayList<>();

    private CycleDetector(Collection<Process> processes) {
        Map<String, List<Process>> makers = new HashMap<>();
        for (Process process : processes) {
            process.production().keySet().forEach(i -> makers.computeIfAbsent(i, k -> new ArrayList<>()).add(process));
        }
        for (Process process : processes) {
            suppliers.put(process, process.consumption().keySet().stream()
                    .flatMap(i -> makers.getOrDefault(i, List.of()).stream()).distinct().toList());
        }
    }

    /** @param processes processes that are really used; idle ones would report loops that do not run */
    public static List<Loop> find(Collection<Process> processes) {
        CycleDetector detector = new CycleDetector(processes);
        for (Process process : processes) {
            if (!detector.index.containsKey(process)) {
                detector.connect(process);
            }
        }
        return detector.loops;
    }

    /** Recursion is as deep as the longest chain of recipes, a few dozen levels in the largest datasets. */
    private void connect(Process process) {
        index.put(process, index.size());
        lowLink.put(process, index.get(process));
        stack.push(process);
        onStack.add(process);
        for (Process supplier : suppliers.get(process)) {
            if (!index.containsKey(supplier)) {
                connect(supplier);
                lowLink.merge(process, lowLink.get(supplier), Math::min);
            } else if (onStack.contains(supplier)) {
                lowLink.merge(process, index.get(supplier), Math::min);
            }
        }
        if (lowLink.get(process).equals(index.get(process))) {
            closeComponent(process);
        }
    }

    private void closeComponent(Process root) {
        List<Process> members = new ArrayList<>();
        Process member;
        do {
            member = stack.pop();
            onStack.remove(member);
            members.add(member);
        } while (!member.equals(root));
        if (members.size() > 1 || suppliers.get(root).contains(root)) {
            Set<String> made = new LinkedHashSet<>();
            Set<String> used = new LinkedHashSet<>();
            members.forEach(m -> made.addAll(m.production().keySet()));
            members.forEach(m -> used.addAll(m.consumption().keySet()));
            made.retainAll(used);
            loops.add(new Loop(members, made));
        }
    }
}
