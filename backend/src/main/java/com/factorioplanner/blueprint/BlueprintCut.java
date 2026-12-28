package com.factorioplanner.blueprint;

import com.factorioplanner.construction.PlacedEntity;

import java.util.Comparator;
import java.util.List;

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

        /** Like a field of a chessboard, with the column as a letter. */
        String name() {
            return (column < 26 ? "" : String.valueOf((char) ('A' + column / 26 - 1))) + (char) ('A' + column % 26) + (row + 1);
        }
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

    int columns() {
        return squares.stream().mapToInt(Square::column).max().orElse(-1) + 1;
    }

    int rows() {
        return squares.stream().mapToInt(Square::row).max().orElse(-1) + 1;
    }
}
