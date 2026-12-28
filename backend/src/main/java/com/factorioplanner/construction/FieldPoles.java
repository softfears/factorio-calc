package com.factorioplanner.construction;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Puts poles on free tiles between buildings until all of them have power, each where it reaches the most of them. */
final class FieldPoles {

    private record Place(Tile tile, List<PlacedEntity> reached) {

        long open(Set<PlacedEntity> dark) {
            return reached.stream().filter(dark::contains).count();
        }
    }

    private final BuildingSite site;
    private final Pole pole;

    FieldPoles(BuildingSite site, Pole pole) {
        this.site = site;
        this.pole = pole;
    }

    /** @return whether everything has power */
    boolean cover(List<PlacedEntity> consumers) {
        Set<PlacedEntity> dark = new LinkedHashSet<>(consumers);
        return cover(dark, 0) || cover(dark, (int) Math.ceil(pole.supplyDistance()));
    }

    /** @param distance how many tiles may lie between a pole and a building */
    private boolean cover(Set<PlacedEntity> dark, int distance) {
        List<Place> places = places(List.copyOf(dark), distance);
        while (!dark.isEmpty()) {
            Place best = places.stream().filter(p -> isFree(p.tile())).max(Comparator.comparingLong(p -> p.open(dark))).orElse(null);
            if (best == null || best.open(dark) == 0) {
                return false;
            }
            site.add(pole.at(best.tile()));
            best.reached().forEach(dark::remove);
            places.removeIf(p -> p.open(dark) == 0);
        }
        return true;
    }

    /** Free places around the buildings, row by row. */
    private List<Place> places(List<PlacedEntity> consumers, int distance) {
        Set<Tile> tiles = new HashSet<>();
        for (PlacedEntity e : consumers) {
            for (int x = e.left() - pole.size() - distance; x <= e.left() + e.width() + distance; x++) {
                for (int y = e.top() - pole.size() - distance; y <= e.top() + e.height() + distance; y++) {
                    tiles.add(new Tile(x, y));
                }
            }
        }
        List<Place> places = new ArrayList<>();
        tiles.stream().filter(this::isFree).sorted(Comparator.comparingInt(Tile::y).thenComparingInt(Tile::x))
                .forEach(t -> places.add(new Place(t, consumers.stream().filter(e -> pole.powers(t, e)).toList())));
        return places;
    }

    private boolean isFree(Tile tile) {
        return pole.at(tile).tiles().stream().allMatch(site::isFree);
    }
}
