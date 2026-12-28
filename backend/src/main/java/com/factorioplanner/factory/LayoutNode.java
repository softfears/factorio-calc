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
 * @param itemId        item of a SOURCE, SINK or BUS node
 * @param machineCount  machines really placed
 * @param setup         equipment set on the diagram; missing parts come from the plan
 * @param ratePerSecond SOURCE: largest delivery, {@code null} means unlimited; SINK: demanded amount,
 *                      {@code null} means "take whatever is left"
 * @param beltId        BUS: belt tier; {@code null} means the plan's belt, ignored for fluids
 * @param lines         BUS: parallel belts or pipelines; {@code null} means one
 * @param lock          keeps the value set by hand when the layout is balanced; {@code null} means it may change
 * @param builtCount    how many of the machines already stand in the game
 */
public record LayoutNode(
        @NotBlank @Size(max = 200) String id,
        @NotNull NodeType type,
        String recipeId,
        String itemId,
        @Min(0) @Max(1_000_000) Integer machineCount,
        @Valid MachineSetup setup,
        @Positive Double ratePerSecond,
        String beltId,
        @Min(1) @Max(10_000) Integer lines,
        @Valid NodeLock lock,
        @Min(0) @Max(1_000_000) Integer builtCount,
        double x,
        double y) {

    /** An element other than a bus. */
    public LayoutNode(String id, NodeType type, String recipeId, String itemId, Integer machineCount, MachineSetup setup,
                      Double ratePerSecond, double x, double y) {
        this(id, type, recipeId, itemId, machineCount, setup, ratePerSecond, null, null, null, null, x, y);
    }

    static LayoutNode bus(String id, String itemId, String beltId, int lines) {
        return new LayoutNode(id, NodeType.BUS, null, itemId, null, null, null, beltId, lines, null, null, 0, 0);
    }

    LayoutNode withMachineCount(int count) {
        return new LayoutNode(id, type, recipeId, itemId, count, setup, ratePerSecond, beltId, lines, lock, builtCount, x, y);
    }

    LayoutNode withLines(int count) {
        return new LayoutNode(id, type, recipeId, itemId, machineCount, setup, ratePerSecond, beltId, count, lock, builtCount, x, y);
    }

    LayoutNode withBelt(String belt) {
        return new LayoutNode(id, type, recipeId, itemId, machineCount, setup, ratePerSecond, belt, lines, lock, builtCount, x, y);
    }

    LayoutNode withRate(double perSecond) {
        return new LayoutNode(id, type, recipeId, itemId, machineCount, setup, perSecond, beltId, lines, lock, builtCount, x, y);
    }

    LayoutNode withId(String newId) {
        return new LayoutNode(newId, type, recipeId, itemId, machineCount, setup, ratePerSecond, beltId, lines, lock, builtCount, x, y);
    }
}
