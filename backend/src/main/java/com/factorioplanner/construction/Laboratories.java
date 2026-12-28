package com.factorioplanner.construction;

import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.production.LaboratoryPlace;
import com.factorioplanner.production.LaboratoryScheme;
import com.factorioplanner.recipe.RecipeKind;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The laboratories of a plan and the packs that go to them.
 *
 * @param tasks laboratories by element of the plan, with their packs as inputs
 * @param lines belts for the packs, from the lowest tier
 * @param place where they stand
 * @param scheme how they are arranged
 * @param isTurned whether the finished factory is turned, see {@link ConstructedFactory#turned}. The place counts from then.
 */
record Laboratories(List<RowTask> tasks, List<PackLine> lines, LaboratoryPlace place, LaboratoryScheme scheme, boolean isTurned) {

    /** An inserter and a long-handed one on both sides of a laboratory reach four belts. */
    static final int MOST_PACKS = 8;

    static final Laboratories NONE = new Laboratories(List.of(), List.of(), LaboratoryPlace.DEFAULT, LaboratoryScheme.DIRECT, false);

    /** Every pack that leaves the machines goes to the laboratories, so that the player can also research something else. */
    static Laboratories create(GameDataset dataset, Collection<RowTask> tasks, List<ItemNet> nets, Belt planned, LaboratoryPlace place,
                               LaboratoryScheme scheme, boolean isTurned) {
        if (tasks.isEmpty()) {
            return NONE;
        }
        List<String> packs = packs(dataset, tasks, nets);
        List<PackLine> lines = new ArrayList<>();
        for (int i = 0; i < packs.size(); i += 2) {
            String west = packs.get(i);
            String east = i + 1 < packs.size() ? packs.get(i + 1) : null;
            Belt belt = nets.stream().filter(n -> n.item.equals(west) || n.item.equals(east)).map(n -> n.belt).filter(Objects::nonNull)
                    .max(Comparator.comparingDouble(Belt::itemsPerSecond)).orElse(planned);
            lines.add(new PackLine(west, east, belt));
        }
        return new Laboratories(List.copyOf(tasks), List.copyOf(lines), place, scheme, isTurned);
    }

    static List<String> packs(GameDataset dataset, Collection<RowTask> tasks, List<ItemNet> nets) {
        Set<String> known = dataset.recipes().stream().filter(r -> r.kind() == RecipeKind.RESEARCH)
                .flatMap(r -> r.ingredients().stream()).map(i -> i.item()).collect(Collectors.toSet());
        Set<String> wanted = Stream.concat(nets.stream().filter(n -> n.isDelivered && known.contains(n.item)).map(n -> n.item),
                tasks.stream().flatMap(t -> t.inputs().keySet().stream())).collect(Collectors.toSet());
        return dataset.content().items().stream().map(i -> i.id()).filter(wanted::contains).toList();
    }

    /**
     * Where they stand before the factory is turned.
     *
     * @param factory everything else
     * @param width   what the laboratories take before the turn
     */
    LaboratoryPlace place(Area factory, int width) {
        if (!isTurned) {
            return place;
        }
        if (place.hasOwnPlace()) {
            return new LaboratoryPlace(place.side(), factory.width() - place.y() - width, place.x());
        }
        return new LaboratoryPlace(switch (place.side()) {
            case LEFT -> LaboratoryPlace.Side.TOP;
            case TOP -> LaboratoryPlace.Side.RIGHT;
            case RIGHT -> LaboratoryPlace.Side.BOTTOM;
            case BOTTOM -> LaboratoryPlace.Side.LEFT;
        }, null, null);
    }

    /** Those of one of several equal factories. */
    Laboratories part(int parts) {
        return new Laboratories(tasks.stream().map(t -> t.share(parts)).toList(), lines, place, scheme, isTurned);
    }

    Laboratories mirrored() {
        return new Laboratories(tasks, lines.stream().map(PackLine::mirrored).toList(), place, scheme, isTurned);
    }

    boolean isEmpty() {
        return tasks.isEmpty();
    }

    /** Units of a pack that the laboratories use per second. */
    double use(String pack) {
        return tasks.stream().mapToDouble(t -> t.plannedRate(pack, false) * t.machines()).sum();
    }
}
