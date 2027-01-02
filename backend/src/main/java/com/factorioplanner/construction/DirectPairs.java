package com.factorioplanner.construction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Each eligible producer has a single output and a single consumer. Each component
 * is therefore a tree or a tree with one cycle. Pairing leaves first preserves a
 * maximum matching. On a remaining cycle any first edge is safe. */
final class DirectPairs {
    private DirectPairs() {
    }

    record Pair<T>(String maker, String user, T value) {
    }

    /** Input is ordered by descending throughput. Keep the high-flow greedy plan
     * unless the leaf-first alternative avoids more intermediate belt streams. */
    static <T> List<Pair<T>> select(List<Pair<T>> edges) {
        List<Pair<T>> greedy = new ArrayList<>();
        Set<String> used = new HashSet<>();
        for (Pair<T> edge : edges) {
            if (used.contains(edge.maker()) || used.contains(edge.user())) continue;
            greedy.add(edge);
            used.add(edge.maker());
            used.add(edge.user());
        }
        if (greedy.size() == edges.size()) return greedy;
        List<Pair<T>> open = new ArrayList<>(edges);
        List<Pair<T>> pairs = new ArrayList<>();
        Map<String, Integer> degree = new HashMap<>();
        for (Pair<T> edge : edges) {
            degree.merge(edge.maker(), 1, Integer::sum);
            degree.merge(edge.user(), 1, Integer::sum);
        }
        if (greedy.size() == degree.size() / 2) return greedy;
        while (!open.isEmpty()) {
            Pair<T> next = open.stream().filter(e -> degree.get(e.maker()) == 1 || degree.get(e.user()) == 1)
                    .findFirst().orElse(open.getFirst());
            pairs.add(next);
            Set<String> taken = Set.of(next.maker(), next.user());
            open.removeIf(e -> {
                if (!taken.contains(e.maker()) && !taken.contains(e.user())) return false;
                degree.merge(e.maker(), -1, Integer::sum);
                degree.merge(e.user(), -1, Integer::sum);
                return true;
            });
        }
        return pairs.size() > greedy.size() ? pairs : greedy;
    }
}
