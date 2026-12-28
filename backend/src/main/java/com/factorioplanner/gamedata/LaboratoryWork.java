package com.factorioplanner.gamedata;

import com.factorioplanner.item.Item;
import com.factorioplanner.item.ItemType;
import com.factorioplanner.machine.Machine;
import com.factorioplanner.machine.MachineKind;
import com.factorioplanner.recipe.Ingredient;
import com.factorioplanner.recipe.Product;
import com.factorioplanner.recipe.Recipe;
import com.factorioplanner.recipe.RecipeKind;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Laboratories that use up science packs without a technology being chosen. There is one item and one recipe for every set
 * of packs and length of the research cycle, with the same id, e.g. {@code laboratories:60:automation+logistic}.
 * They are too many to list in a dataset, so they are made on demand. A unit of the item is one pack of each kind.
 */
final class LaboratoryWork {

    private static final String PREFIX = "laboratories:";
    /** Left out of the ids, which become parts of other ids. */
    private static final String PACK_SUFFIX = "-science-pack";
    private static final int LONGEST_CYCLE = 3600;

    private final Set<String> packs;
    /** Any technology, for what they all have in common; {@code null} when the game has none. */
    private final Recipe technology;
    private final Machine laboratory;

    LaboratoryWork(DatasetContent content) {
        List<Recipe> technologies = content.recipes().stream().filter(r -> r.kind() == RecipeKind.RESEARCH).toList();
        this.packs = technologies.stream().flatMap(r -> r.ingredients().stream()).map(Ingredient::item).collect(Collectors.toSet());
        this.technology = technologies.stream().findFirst().orElse(null);
        this.laboratory = content.machines().stream().filter(m -> m.kind() == MachineKind.LABORATORY).findFirst().orElse(null);
    }

    Optional<Item> item(String id) {
        return recipe(id).map(r -> new Item(id, "Zużyta nauka", ItemType.RESEARCH, null, null, null, null, r.icon()));
    }

    Optional<Recipe> recipe(String id) {
        if (id == null || !id.startsWith(PREFIX) || technology == null || laboratory == null) {
            return Optional.empty();
        }
        String[] parts = id.substring(PREFIX.length()).split(":", -1);
        if (parts.length != 2 || !parts[0].matches("[1-9]\\d{0,3}") || Integer.parseInt(parts[0]) > LONGEST_CYCLE) {
            return Optional.empty();
        }
        List<String> used = Arrays.stream(parts[1].split("\\+", -1)).map(p -> p + PACK_SUFFIX).toList();
        if (!packs.containsAll(used) || new LinkedHashSet<>(used).size() < used.size()) {
            return Optional.empty();
        }
        return Optional.of(new Recipe(id, "Laboratoria", RecipeKind.RESEARCH, technology.categories(), Integer.parseInt(parts[0]),
                used.stream().map(p -> new Ingredient(p, 1, null, null)).toList(), List.of(new Product(id, 1, null, 0, null, null)), laboratory.icon(),
                technology.allowedEffects(), technology.maximumProductivity(), null, false, false, false, null, null, null));
    }
}
