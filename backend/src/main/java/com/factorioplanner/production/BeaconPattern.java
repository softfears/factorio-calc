package com.factorioplanner.production;

import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.machine.Beacon;
import com.factorioplanner.machine.Machine;

import java.util.stream.IntStream;

/**
 * Where the beacons of a {@link LaboratoryScheme} stand, so that each laboratory feels equally many of them.
 *
 * @param pitch    tiles after which the same beacons and laboratories follow again from west to east
 * @param gap      tiles between the laboratories of a chain
 * @param first    western edge of a beacon, counted from the bundle of belts
 * @param inRow    beacons side by side in every pitch
 * @param count    beacons that reach a laboratory
 * @param sharedBy laboratories that a beacon reaches on average
 */
public record BeaconPattern(int pitch, int gap, int first, int inRow, int count, int sharedBy) {

    /** Belts between two chains of laboratories. */
    public static final int BUNDLE = 2;
    /** In a ring: a belt and an inserter on both sides of the laboratory. */
    public static final int RING_MARGIN = 2;

    public static BeaconPattern of(LaboratoryScheme scheme, Machine laboratory, Beacon beacon, GameDataset dataset) {
        int width = laboratory.size().getFirst();
        return scheme == LaboratoryScheme.BEACON_RING ? ring(width, beacon) : rows(scheme, width, beacon, dataset);
    }

    private static BeaconPattern ring(int width, Beacon beacon) {
        int size = beacon.size().getFirst();
        int inside = width + 2 * RING_MARGIN;
        int onSide = inside / size;
        int count = 4 + 4 * onSide;
        // Neighbours share the corners and the sides between them.
        return new BeaconPattern(inside + size, 0, -size, onSide + 1, count, count / (1 + 2 * onSide));
    }

    /** From west to east: the bundle, an inserter, the laboratories with gaps between them, and an inserter. */
    private static BeaconPattern rows(LaboratoryScheme scheme, int width, Beacon beacon, GameDataset dataset) {
        int size = beacon.size().getFirst();
        int chain = scheme.chain();
        // With one more tile the beacons may fill the row. Only a long-handed inserter reaches across that gap, and before 2.0
        // it had no filter: two of them facing each other would carry the same pack to and fro.
        boolean canWiden = dataset.content().inserters().stream().noneMatch(i -> i.id().contains("filter"));
        int gap = pitch(chain, width, 1) % size == size - 1 && canWiden ? 2 : 1;
        int pitch = pitch(chain, width, gap);
        int best = 0;
        int most = 0;
        int inRow = pitch / size;
        for (int first = 0; first < pitch; first++) {
            int start = first;
            int inReach = IntStream.range(0, chain).map(i -> {
                int laboratory = BUNDLE + 1 + i * (width + gap);
                return (int) IntStream.range(-2 * inRow, 2 * inRow)
                        .filter(b -> reaches(start + Math.floorDiv(b, inRow) * pitch + Math.floorMod(b, inRow) * size, laboratory, width, beacon)).count();
            }).min().orElseThrow();
            if (inReach > most) {
                most = inReach;
                best = first;
            }
        }
        // A row of beacons serves the laboratories above and below it.
        return new BeaconPattern(pitch, gap, best, inRow, most * (scheme.rowsBetweenBeacons() == 1 ? 2 : 1), Math.max(1, 2 * chain * most / inRow));
    }

    private static int pitch(int chain, int width, int gap) {
        return BUNDLE + 2 + chain * width + (chain - 1) * gap;
    }

    /** Along one axis. */
    public static boolean reaches(int beaconAt, int laboratoryAt, int laboratorySize, Beacon beacon) {
        return beaconAt - beacon.supplyDistance() < laboratoryAt + laboratorySize
                && beaconAt + beacon.size().getFirst() + beacon.supplyDistance() > laboratoryAt;
    }
}
