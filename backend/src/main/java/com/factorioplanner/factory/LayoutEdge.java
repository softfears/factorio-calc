package com.factorioplanner.factory;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * One item stream between two elements.
 *
 * @param beltId belt tier; {@code null} means the plan's belt, ignored for fluids
 * @param lines  parallel belts or pipelines
 */
public record LayoutEdge(
        @NotBlank @Size(max = 500) String id,
        @NotBlank String source,
        @NotBlank String target,
        @NotBlank String itemId,
        String beltId,
        @Min(1) @Max(10_000) int lines) {

    LayoutEdge withLines(int count) {
        return new LayoutEdge(id, source, target, itemId, beltId, count);
    }

    LayoutEdge withBelt(String belt) {
        return new LayoutEdge(id, source, target, itemId, belt, lines);
    }
}
