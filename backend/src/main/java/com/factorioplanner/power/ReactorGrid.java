package com.factorioplanner.power;

/**
 * Reactors in two rows, each touching its neighbours. Every neighbour adds the full output of one reactor
 * (<a href="https://wiki.factorio.com/Nuclear_reactor">wiki: nuclear reactor</a>).
 */
public final class ReactorGrid {

    private static final double TOLERANCE = 1e-6;

    private ReactorGrid() {
    }

    /** Average number of neighbours of a reactor. */
    public static double bonus(int reactors) {
        return reactors <= 1 ? 0 : (double) output(reactors) / reactors - 1;
    }

    /** Fewest reactors that work as hard as this many separate ones. */
    public static int smallestFor(double separate) {
        int count = Math.max(1, (int) Math.floor((separate + 4) / 4) - 1);
        while (output(count) < separate * (1 - TOLERANCE)) {
            count++;
        }
        return count;
    }

    /** Output of the whole grid in outputs of a separate reactor. */
    private static int output(int reactors) {
        if (reactors <= 1) {
            return reactors;
        }
        return reactors % 2 == 0 ? 4 * reactors - 4 : 4 * reactors - 5;
    }
}
