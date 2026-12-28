package com.factorioplanner.construction;

import java.util.List;

/**
 * Makes a connected factory smaller, one row or column at a time. It takes out a seam between the blocks, and belts and
 * pipes that were in the way look for a new one. If they do not find any, the seam stays and another one is tried.
 */
final class Squeezer {

    private static final double FAILED = 4;
    /** Tiles to each side of a failed seam that are avoided as well. */
    private static final int WIDTH = 2;

    private final List<Block> blocks;
    private final Tile offset;
    private BlockRouter router;

    Squeezer(BlockRouter router, List<Block> blocks, Tile offset) {
        this.router = router;
        this.blocks = blocks;
        this.offset = offset;
    }

    /** @param patience seams that may fail one after the other before it gives up */
    BlockRouter squeeze(int patience) {
        double[] penalty = penalty();
        boolean isUpright = false;
        for (int failures = 0; failures < patience; ) {
            isUpright = !isUpright;
            Seam seam = new SeamFinder(router.grid(), router.uses(), blocks, offset, penalty).find(isUpright);
            BlockRouter smaller = seam == null ? null : router.without(seam);
            if (smaller != null) {
                router = smaller;
                penalty = penalty();
                failures = 0;
                continue;
            }
            failures++;
            if (seam != null) {
                avoid(seam, penalty);
            }
        }
        return router;
    }

    private double[] penalty() {
        return new double[router.grid().width * router.grid().height];
    }

    private void avoid(Seam seam, double[] penalty) {
        RoutingGrid grid = router.grid();
        SeamFinder.Use[] uses = router.uses();
        for (int along = 0; along < seam.tiles().length; along++) {
            int across = seam.tiles()[along];
            int tile = seam.isUpright() ? grid.tile(across, along) : grid.tile(along, across);
            if (uses[tile] == SeamFinder.Use.EMPTY) {
                continue;
            }
            for (int beside = Math.max(0, across - WIDTH); beside <= Math.min((seam.isUpright() ? grid.width : grid.height) - 1, across + WIDTH); beside++) {
                penalty[seam.isUpright() ? grid.tile(beside, along) : grid.tile(along, beside)] += FAILED;
            }
        }
    }
}
