package com.factorioplanner.blueprint;

import com.factorioplanner.production.ModuleSelection;

import java.util.List;

/**
 * One blueprint of the game, before it is matched with a dataset.
 *
 * @param label name given by its author; {@code null} when there is none
 * @param book  names of the books around it, outermost first
 */
record Blueprint(String label, List<String> book, List<Entity> entities) {

    /**
     * @param x            centre, in tiles
     * @param quarterTurns clockwise turns from north, 0 to 3
     * @param recipeId     {@code null} when the game does not store one, as with furnaces and drills
     * @param requests     items the entity asks for: modules, but also fuel or ammunition
     * @param isExit       whether this is the end of an underground belt where items come up
     * @param track        direction of a piece of railway in sixteenths of a turn; {@code null} for anything else
     */
    record Entity(String name, double x, double y, int quarterTurns, String recipeId, String qualityId,
                  List<ModuleSelection> requests, boolean isExit, Integer track) {
    }
}
