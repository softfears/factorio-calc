package com.factorioplanner.factory;

import com.factorioplanner.common.Lists;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** A named frame around elements of the diagram. */
public record LayoutGroup(
        @NotBlank @Size(max = 100) String id,
        @NotBlank @Size(max = 200) String name,
        @NotNull @Size(max = 1000) List<String> nodeIds) {

    public LayoutGroup {
        nodeIds = Lists.copyOrEmpty(nodeIds);
    }
}
