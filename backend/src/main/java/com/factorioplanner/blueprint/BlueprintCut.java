package com.factorioplanner.blueprint;

import com.factorioplanner.construction.PlacedEntity;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * How a factory is cut into squares that can be pasted one by one. The game builds only on land that the player sees,
 * and a radar lights up no more than 224 by 224 tiles.
 *
 * @param left    first column of the factory, where the first square begins
 * @param size    side of a square in tiles
 * @param squares those with buildings, row by row
 */
record BlueprintCut(int left, int top, int size, List<Square> squares) {

    /** Six chunks, one less than a radar lights up, so that a square fits even if the radar is not in its middle. */
    static final int SIZE = 192;

    /** @param row counted from 0, like the column */
    record Square(int column, int row) {
    }

    /** @return {@code null} when the factory fits in one square */
    static BlueprintCut of(List<PlacedEntity> entities, int left, int top) {
        BlueprintCut cut = new BlueprintCut(left, top, SIZE, List.of());
        List<Square> squares = entities.stream().map(cut::squareOf).distinct()
                .sorted(Comparator.comparingInt(Square::row).thenComparingInt(Square::column)).toList();
        return squares.size() < 2 ? null : new BlueprintCut(left, top, SIZE, squares);
    }

    /** The square of its middle. It may reach into the next one. */
    Square squareOf(PlacedEntity entity) {
        return new Square((int) Math.floor((entity.centreX() - left) / size), (int) Math.floor((entity.centreY() - top) / size));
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
