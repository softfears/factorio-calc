package com.factorioplanner.blueprint;

import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** Which entities of a blueprint belong together, by their positions in a list. */
final class Links {

    private final int[] parents;

    Links(int size) {
        this.parents = IntStream.range(0, size).toArray();
    }

    void join(int first, int second) {
        parents[root(first)] = root(second);
    }

    private int root(int at) {
        int root = at;
        while (parents[root] != root) {
            parents[root] = parents[parents[root]];
            root = parents[root];
        }
        return root;
    }

    /** Those with more than one member. */
    Collection<List<Integer>> groups() {
        int[] sizes = new int[parents.length];
        IntStream.range(0, parents.length).forEach(i -> sizes[root(i)]++);
        return IntStream.range(0, parents.length).filter(i -> sizes[root(i)] > 1).boxed().collect(Collectors.groupingBy(this::root)).values();
    }
}
