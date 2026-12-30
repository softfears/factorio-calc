package com.factorioplanner.factory;

import com.factorioplanner.common.Lists;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.stream.Stream;
import java.util.stream.Collectors;
import java.util.function.Predicate;
import java.util.Set;
import java.util.HashSet;

/**
 * The factory drawn by the user.
 *
 * @param groups named frames around elements; they do not affect the flow
 */
public record FactoryLayout(
        @NotNull @Size(max = 1000) List<@Valid LayoutNode> nodes,
        @NotNull @Size(max = 5000) List<@Valid LayoutEdge> edges,
        @Size(max = 200) List<@Valid LayoutGroup> groups) {

    public FactoryLayout {
        nodes = Lists.copyOrEmpty(nodes);
        edges = Lists.copyOrEmpty(edges);
        groups = Lists.copyOrEmpty(groups);
    }

    public FactoryLayout(List<LayoutNode> nodes, List<LayoutEdge> edges) {
        this(nodes, edges, List.of());
    }

    /** Elements of all groups of building parts, see {@link LayoutGroup}. What was drawn later belongs to whatever it is connected with. */
    public Set<String> partsLine() {
        return connectedWith(LayoutGroup::hasParts);
    }

    /** Those of them that work without a break. */
    public Set<String> nonstopPartsLine() {
        return connectedWith(LayoutGroup::hasNonstopParts);
    }

    private Set<String> connectedWith(Predicate<LayoutGroup> kind) {
        Set<String> members = groups.stream().filter(kind).flatMap(g -> g.nodeIds().stream()).collect(Collectors.toCollection(HashSet::new));
        if (members.isEmpty()) {
            return members;
        }
        while (members.addAll(edges.stream().filter(e -> members.contains(e.source()) || members.contains(e.target()))
                .flatMap(e -> Stream.of(e.source(), e.target())).toList())) {
            // Follows the connections until nothing new comes up.
        }
        return members;
    }
}
