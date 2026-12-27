package com.factorioplanner.factory;

import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.recipe.Recipe;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Tells which part of a factory turns ore into plates. That is work of furnaces, and of foundries where metal comes
 * from molten ore or lava. Steel belongs here too, because it is made of nothing but plates.
 */
public final class SmeltingPart {

    private static final String FURNACES = "smelting";
    private static final Set<String> CATEGORIES = Set.of(FURNACES, "metallurgy");

    private final GameDataset dataset;
    private final Set<String> ores;
    private final Set<String> plates;
    private final Set<String> recipes = new HashSet<>();

    public SmeltingPart(GameDataset dataset) {
        this.dataset = dataset;
        this.ores = productsOf(dataset.recipes().stream().filter(r -> r.kind().isExtraction()).toList());
        this.plates = productsOf(dataset.recipes().stream().filter(r -> r.categories().contains(FURNACES)).toList());
        Set<String> available = new HashSet<>(ores);
        // Every pass adds what can be made of the results of the previous one.
        boolean isGrowing = true;
        while (isGrowing) {
            List<Recipe> found = dataset.recipes().stream().filter(r -> !recipes.contains(r.id()) && smelts(r, available)).toList();
            found.forEach(r -> recipes.add(r.id()));
            available.addAll(productsOf(found));
            isGrowing = !found.isEmpty();
        }
    }

    private static Set<String> productsOf(Collection<Recipe> recipes) {
        return recipes.stream().flatMap(r -> r.products().stream()).map(p -> p.item()).collect(Collectors.toSet());
    }

    private boolean smelts(Recipe recipe, Set<String> available) {
        if (!CATEGORIES.containsAll(recipe.categories()) || recipe.categories().isEmpty()
                || !recipe.ingredients().stream().allMatch(i -> available.contains(i.item()))) {
            return false;
        }
        // Foundries also cast gears and pipes, which is no longer smelting.
        return recipe.products().stream().anyMatch(p -> plates.contains(p.item()) || dataset.item(p.item()).isFluid())
                || recipe.ingredients().stream().anyMatch(i -> ores.contains(i.item()) && dataset.item(i.item()).isSolid());
    }

    public boolean contains(String recipeId) {
        return recipes.contains(recipeId);
    }

    /** Furnaces of a drawing together with the mines, deliveries and lanes that serve only them. */
    public Set<String> nodesOf(List<LayoutNode> nodes, List<LayoutEdge> edges) {
        Set<String> smelting = nodes.stream().filter(n -> n.type() == NodeType.MACHINES && contains(n.recipeId()))
                .map(LayoutNode::id).collect(Collectors.toSet());
        boolean isGrowing = !smelting.isEmpty();
        while (isGrowing) {
            isGrowing = smelting.addAll(nodes.stream().filter(this::isSupply).map(LayoutNode::id)
                    .filter(id -> servesOnly(id, smelting, edges)).toList());
        }
        return smelting;
    }

    private boolean isSupply(LayoutNode node) {
        return switch (node.type()) {
            case SOURCE, BUS -> true;
            case MACHINES -> dataset.recipe(node.recipeId()).kind().isExtraction();
            case SINK -> false;
        };
    }

    private static boolean servesOnly(String id, Set<String> smelting, List<LayoutEdge> edges) {
        List<LayoutEdge> outgoing = edges.stream().filter(e -> e.source().equals(id)).toList();
        return !outgoing.isEmpty() && outgoing.stream().allMatch(e -> smelting.contains(e.target()));
    }
}
