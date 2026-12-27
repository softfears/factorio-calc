package com.factorioplanner.factory;

import com.factorioplanner.production.MachineSetup;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * An element of the diagram.
 *
 * @param recipeId      recipe of a MACHINES node
 * @param itemId        item of a SOURCE or SINK node
 * @param machineCount  machines really placed
 * @param setup         equipment set on the diagram; missing parts come from the plan
 * @param ratePerSecond SOURCE: largest delivery, {@code null} means unlimited; SINK: demanded amount,
 *                      {@code null} means "take whatever is left"
 */
public record LayoutNode(
        @NotBlank @Size(max = 100) String id,
        @NotNull NodeType type,
        String recipeId,
        String itemId,
        @Min(0) @Max(1_000_000) Integer machineCount,
        @Valid MachineSetup setup,
        @Positive Double ratePerSecond,
        double x,
        double y) {
}
