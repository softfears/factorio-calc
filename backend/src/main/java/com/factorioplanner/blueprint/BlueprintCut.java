package com.factorioplanner.blueprint;

import com.factorioplanner.construction.ConstructedFactory;
import com.factorioplanner.construction.PlacedEntity;
import com.factorioplanner.construction.PlacedEntity.Rail;
import com.factorioplanner.construction.PlacedEntity.RollingStock;
import com.factorioplanner.construction.PlacedEntity.TrainOrder;

import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * How a factory is cut into squares that can be pasted one by one. The game builds only on land that the player sees,
 * and a radar lights up no more than 224 by 224 tiles.
 *
 * @param left    first column of the factory, where the first square begins
 * @param size    side of a square in tiles
 * @param squares those with buildings, row by row
 * @param kept    where buildings go that are not in the square of their own middle, because they must not be cut off from others
 */
record BlueprintCut(int left, int top, int size, List<Square> squares, Map<PlacedEntity, Square> kept) {

    /** Six chunks, one less than a radar lights up, so that a square fits even if the radar is not in its middle. */
    static final int SIZE = 192;

    private static final Comparator<Square> IN_ORDER = Comparator.comparingInt(Square::row).thenComparingInt(Square::column);

    /** @param row counted from 0, like the column */
    record Square(int column, int row) {
    }

    /** @return {@code null} when the factory fits in one square */
    static BlueprintCut of(ConstructedFactory factory, List<PlacedEntity> written) {
        int left = written.stream().mapToInt(PlacedEntity::left).min().orElse(0);
        int top = written.stream().mapToInt(PlacedEntity::top).min().orElse(0);
        if (written.stream().anyMatch(e -> e.details() instanceof Rail)) {
            // Tracks stand only on every second tile, and the squares are pasted on a grid of an even size.
            left = Math.floorDiv(left, 2) * 2;
            top = Math.floorDiv(top, 2) * 2;
        }
        BlueprintCut cut = new BlueprintCut(left, top, SIZE, List.of(), new IdentityHashMap<>());
        cut.keepTogether(factory);
        List<Square> squares = written.stream().map(cut::squareOf).distinct().sorted(IN_ORDER).toList();
        return squares.size() < 2 ? null : new BlueprintCut(left, top, SIZE, squares, cut.kept);
    }

    /**
     * A train that is cut in two would never drive, and the game does not restore red wires between two blueprints. Both go to
     * the last of their squares, because a train can only be built where all of its tracks are.
     */
    private void keepTogether(ConstructedFactory factory) {
        List<PlacedEntity> entities = factory.entities();
        Links links = new Links(entities.size());
        for (int i = 1; i < entities.size(); i++) {
            if (entities.get(i).details() instanceof RollingStock(TrainOrder order) && order == null) {
                links.join(i, i - 1);
            }
        }
        factory.signalWires().forEach(w -> links.join(w.from(), w.to()));
        // Automatic pole wiring cannot restore the two distinct copper terminals of a switch.
        // Keep its explicit connections on the same page, without collecting the entire pole network.
        factory.wires().stream().filter(w -> w.fromConnector() != 5 || w.toConnector() != 5
                || entities.get(w.from()).details() instanceof PlacedEntity.StartupPowerSwitch
                || entities.get(w.to()).details() instanceof PlacedEntity.StartupPowerSwitch)
                .forEach(w -> links.join(w.from(), w.to()));
        for (List<Integer> group : links.groups()) {
            Square last = group.stream().map(entities::get).map(this::squareOf).max(IN_ORDER).orElseThrow();
            group.stream().map(entities::get).filter(e -> !squareOf(e).equals(last)).toList().forEach(e -> kept.put(e, last));
        }
    }

    /** That of its middle, unless it belongs to buildings in another one. It may reach into the next one. */
    Square squareOf(PlacedEntity entity) {
        Square other = kept.get(entity);
        return other != null ? other : new Square((int) Math.floor((entity.centreX() - left) / size), (int) Math.floor((entity.centreY() - top) / size));
    }

    /** Counted from 1, in the order in which people read. */
    int number(Square square) {
        return squares.indexOf(square) + 1;
    }

    /** Shown in the list of the book, so that players know where each part goes. */
    String label(Square square) {
        return number(square) + " z " + squares.size() + ": " + place(square);
    }

    private String place(Square square) {
        Square before = new Square(square.column() - 1, square.row());
        Square above = new Square(square.column(), square.row() - 1);
        if (number(square) == 1) {
            return "zacznij od tej części";
        }
        if (squares.contains(before)) {
            return "wklej na prawo od części " + number(before);
        }
        return squares.contains(above) ? "wklej pod częścią " + number(above)
                : "rząd " + (square.row() + 1) + ", kolumna " + (square.column() + 1);
    }

    /** All parts as they lie on the map, with the given one in brackets. */
    String map(Square current) {
        int columns = squares.stream().mapToInt(Square::column).max().orElse(0) + 1;
        int rows = squares.stream().mapToInt(Square::row).max().orElse(0) + 1;
        return IntStream.range(0, rows).mapToObj(row -> IntStream.range(0, columns).mapToObj(column -> {
            Square square = new Square(column, row);
            String number = squares.contains(square) ? String.valueOf(number(square)) : "-";
            return square.equals(current) ? "[" + number + "]" : number;
        }).collect(Collectors.joining("  "))).collect(Collectors.joining("\n"));
    }
}
