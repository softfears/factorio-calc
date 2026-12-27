package com.factorioplanner.factory;

import com.factorioplanner.common.Lists;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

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
}
