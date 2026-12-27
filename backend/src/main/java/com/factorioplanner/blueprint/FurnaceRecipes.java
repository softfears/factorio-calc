package com.factorioplanner.blueprint;

import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.logistics.Inserter;
import com.factorioplanner.machine.Machine;
import com.factorioplanner.recipe.Ingredient;
import com.factorioplanner.recipe.Recipe;
import com.factorioplanner.recipe.RecipeKind;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Works out what furnaces in a blueprint smelt. The game never stores it, but their products travel on belts to
 * machines whose recipes are known, and usually only one furnace recipe makes something that those machines use.
 */
final class FurnaceRecipes {

    private static final int[] DX = {0, 1, 0, -1};
    private static final int[] DY = {-1, 0, 1, 0};

    private record Point(int x, int y) {

        Point next(int direction, int distance) {
            return new Point(x + DX[direction] * distance, y + DY[direction] * distance);
        }
    }

    /** @param from where the inserter picks up; {@code to} is where it drops */
    private record Move(Point from, Point to) {
    }

    private final GameDataset dataset;
    private final List<Blueprint.Entity> entities;
    private final Map<Point, Integer> places = new HashMap<>();
    /** Moves by the entity from which the inserter takes. */
    private final Map<Integer, List<Move>> moves = new HashMap<>();
    private final Map<Integer, Recipe> known = new HashMap<>();

    FurnaceRecipes(GameDataset dataset, List<Blueprint.Entity> entities) {
        this.dataset = dataset;
        this.entities = entities;
    }

    /** @return recipe by position in the list of entities, only for furnaces where there is no doubt */
    Map<Integer, Recipe> find() {
        List<Integer> open = new ArrayList<>();
        for (int i = 0; i < entities.size(); i++) {
            Machine machine = dataset.findMachine(entities.get(i).name()).orElse(null);
            if (machine != null && entities.get(i).recipeId() != null) {
                Optional<Recipe> recipe = dataset.findRecipe(entities.get(i).recipeId());
                if (recipe.isPresent()) {
                    known.put(i, recipe.get());
                }
            } else if (machine != null && !recipes(machine).isEmpty()) {
                open.add(i);
            }
        }
        if (open.isEmpty() || known.isEmpty()) {
            return Map.of();
        }
        readTiles();
        Map<Integer, Set<Integer>> users = new HashMap<>();
        open.forEach(furnace -> users.put(furnace, users(furnace)));
        Map<Integer, Recipe> found = new HashMap<>();
        // A furnace may work for another one, as with iron for steel, so a new answer can lead to the next.
        while (open.removeIf(furnace -> decide(furnace, users.get(furnace), found))) {
            known.putAll(found);
        }
        return found;
    }

    private List<Recipe> recipes(Machine machine) {
        return dataset.recipes().stream().filter(r -> r.kind() == RecipeKind.CRAFTING && machine.canRun(r)).toList();
    }

    private boolean decide(int furnace, Set<Integer> users, Map<Integer, Recipe> found) {
        Set<String> needed = new HashSet<>();
        users.stream().map(known::get).filter(r -> r != null).forEach(r -> r.ingredients().stream().map(Ingredient::item).forEach(needed::add));
        Machine machine = dataset.machine(entities.get(furnace).name());
        List<Recipe> possible = recipes(machine).stream().filter(r -> r.products().stream().anyMatch(p -> needed.contains(p.item()))).limit(2).toList();
        if (possible.size() != 1) {
            return false;
        }
        found.put(furnace, possible.getFirst());
        return true;
    }

    private void readTiles() {
        for (int i = 0; i < entities.size(); i++) {
            Blueprint.Entity entity = entities.get(i);
            List<Integer> size = EntityFootprints.of(entity, dataset);
            int left = (int) Math.round(entity.x() - size.get(0) / 2.0);
            int top = (int) Math.round(entity.y() - size.get(1) / 2.0);
            for (int x = 0; x < size.get(0); x++) {
                for (int y = 0; y < size.get(1); y++) {
                    places.put(new Point(left + x, top + y), i);
                }
            }
        }
        for (Blueprint.Entity entity : entities) {
            Inserter inserter = dataset.findInserter(entity.name()).orElse(null);
            if (inserter != null) {
                Point at = tile(entity);
                // The direction of an inserter points to where it picks up.
                Move move = new Move(at.next(entity.quarterTurns(), inserter.reach()), at.next((entity.quarterTurns() + 2) % 4, inserter.reach()));
                Integer from = places.get(move.from());
                if (from != null) {
                    moves.computeIfAbsent(from, f -> new ArrayList<>()).add(move);
                }
            }
        }
    }

    private static Point tile(Blueprint.Entity entity) {
        return new Point((int) Math.floor(entity.x()), (int) Math.floor(entity.y()));
    }

    /** Machines that get what the furnace makes, straight from an inserter or over belts. */
    private Set<Integer> users(int furnace) {
        Set<Integer> users = new HashSet<>();
        Set<Integer> seen = new HashSet<>();
        Deque<Integer> open = new ArrayDeque<>();
        follow(furnace, users, seen, open);
        while (!open.isEmpty()) {
            int belt = open.poll();
            follow(belt, users, seen, open);
            for (Point next : nextTiles(belt)) {
                reach(places.get(next), users, seen, open);
            }
        }
        return users;
    }

    private void follow(int from, Set<Integer> users, Set<Integer> seen, Deque<Integer> open) {
        moves.getOrDefault(from, List.of()).forEach(m -> reach(places.get(m.to()), users, seen, open));
    }

    private void reach(Integer entity, Set<Integer> users, Set<Integer> seen, Deque<Integer> open) {
        if (entity == null) {
            return;
        }
        String name = entities.get(entity).name();
        if (dataset.findMachine(name).isPresent()) {
            users.add(entity);
        } else if (isBelt(name) && seen.add(entity)) {
            open.add(entity);
        }
    }

    private boolean isBelt(String name) {
        return dataset.content().belts().stream().anyMatch(b -> name.equals(b.id()) || name.equals(b.undergroundId()) || name.equals(b.splitterId()));
    }

    /** Tiles onto which a belt, a splitter or an underground belt moves its items. */
    private List<Point> nextTiles(int number) {
        Blueprint.Entity entity = entities.get(number);
        int direction = entity.quarterTurns();
        Point at = tile(entity);
        Belt underground = dataset.content().belts().stream().filter(b -> entity.name().equals(b.undergroundId())).findFirst().orElse(null);
        if (underground != null && !entity.isExit()) {
            for (int distance = 1; distance <= underground.undergroundDistance(); distance++) {
                Integer other = places.get(at.next(direction, distance));
                if (other != null && entities.get(other).name().equals(entity.name()) && entities.get(other).quarterTurns() == direction) {
                    return entities.get(other).isExit() ? List.of(at.next(direction, distance)) : List.of();
                }
            }
            return List.of();
        }
        if (entity.name().endsWith("splitter")) {
            // Its centre lies between two tiles.
            Point second = direction % 2 == 0 ? new Point(at.x() - 1, at.y()) : new Point(at.x(), at.y() - 1);
            return List.of(at.next(direction, 1), second.next(direction, 1));
        }
        return List.of(at.next(direction, 1));
    }
}
