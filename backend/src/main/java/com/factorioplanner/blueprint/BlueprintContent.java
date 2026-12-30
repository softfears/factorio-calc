package com.factorioplanner.blueprint;

import com.factorioplanner.production.MachineSetup;

import java.util.List;

/**
 * What a blueprint contains, matched with the game version of the plan.
 *
 * @param index    position in the pasted text, used to choose the blueprint later
 * @param book     names of the books around it
 * @param machines machines grouped by recipe and equipment
 * @param beltId   fastest belt used; {@code null} without belts
 * @param others   everything else, most numerous first
 * @param drawing  every entity for a preview; empty when there are too many to draw
 * @param warnings what this game version does not know
 */
public record BlueprintContent(
        int index, String label, List<String> book, int width, int height, List<MachineGroup> machines, String beltId,
        List<EntityCount> others, List<DrawnEntity> drawing, List<String> warnings) {

    /**
     * Equal machines doing the same work.
     *
     * @param recipeId          {@code null} when the blueprint does not say, as with furnaces and drills
     * @param suggestedRecipeId recipe worked out from the machines supplied by a furnace; the player may choose another
     */
    public record MachineGroup(String id, String machineId, String recipeId, String suggestedRecipeId, int count, MachineSetup setup) {
    }

    public record EntityCount(String name, int count) {
    }

    /**
     * @param x       left edge in tiles, counted from the left edge of the blueprint
     * @param turns   quarter turns clockwise from north
     * @param groupId machine group; {@code null} for other entities
     * @param track   direction of a piece of railway in sixteenths of a turn; {@code null} for anything else
     */
    public record DrawnEntity(String name, double x, double y, int width, int height, int turns, String groupId, Integer track) {
    }
}
