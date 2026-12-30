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

    /** Groups of building parts, which form a block with furnaces of its own beside the factory. The client names them. */
    private static final String PARTS = "group/parts-line-";
    /** Those of them whose machines only fill the chests in the given time, so they may wait for ingredients. */
    private static final String PARTS_IN_STOCK = PARTS + "stock-";

    boolean hasParts() {
        return id.startsWith(PARTS);
    }

    boolean hasNonstopParts() {
        return hasParts() && !id.startsWith(PARTS_IN_STOCK);
    }
}
