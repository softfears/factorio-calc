package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;

/** Leads a belt or a pipe of the factory straight out through the defence, to where the player connects it. */
record PortLine(Port port, RingSide side, int along, int depth) {

    static PortLine of(Port port, RingSide side) {
        Tile tile = new Tile(port.x(), port.y());
        return new PortLine(port, side, side.along(tile), side.depth(tile));
    }

    /** Whether nothing of the factory is in the way. */
    boolean isClear(BuildingSite site) {
        for (int i = depth - 1; i >= 0; i--) {
            if (!site.isFree(side.tile(along, i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * @param isPassedUnder rows that stay free even where nothing stands yet
     * @return the new end, or {@code null} if the way is blocked
     */
    Port build(BuildingSite site, GameDataset dataset, IntPredicate isPassedUnder) {
        IntPredicate isOpen = row -> !isPassedUnder.test(row) && site.isFree(side.tile(along, row));
        boolean isBuilt = dataset.item(port.itemId()).isFluid() ? buildPipe(site, dataset.content().pipeline().undergroundDistance(), isOpen)
                : buildBelt(site, belt(site, dataset), isOpen);
        if (!isBuilt) {
            return null;
        }
        Tile end = side.tile(along, 0);
        return port.moved(end.x() - port.x(), end.y() - port.y());
    }

    private boolean buildPipe(BuildingSite site, int reach, IntPredicate isOpen) {
        List<Tile> line = new ArrayList<>();
        for (int row = depth - 1; row >= 0; row--) {
            line.add(side.tile(along, row));
        }
        return StraightPipe.build(site, line, tile -> isOpen.test(side.depth(tile)), reach);
    }

    private boolean buildBelt(BuildingSite site, Belt belt, IntPredicate isOpen) {
        // First and last row of every section that is passed underground, both ends included.
        List<int[]> tunnels = new ArrayList<>();
        for (int row = depth - 1; row >= 0; row--) {
            if (isOpen.test(row)) {
                continue;
            }
            int start = row + 1;
            while (row >= 0 && !isOpen.test(row)) {
                row--;
            }
            boolean isTaken = start == depth || !tunnels.isEmpty() && tunnels.getLast()[1] <= start;
            if (isTaken || row < 0 || start - row > belt.undergroundDistance()) {
                return false;
            }
            tunnels.add(new int[]{start, row});
        }
        Direction direction = port.isInput() ? side.inward() : side.outward();
        for (int row = depth - 1; row >= 0; row--) {
            int from = row;
            int[] tunnel = tunnels.stream().filter(t -> t[0] == from).findFirst().orElse(null);
            if (tunnel == null) {
                site.beltTile(belt, side.tile(along, row), direction);
                continue;
            }
            Tile inner = side.tile(along, tunnel[0]);
            Tile outer = side.tile(along, tunnel[1]);
            site.undergroundBelt(belt, port.isInput() ? outer : inner, port.isInput() ? inner : outer);
            row = tunnel[1];
        }
        return true;
    }

    /** The same kind as the one that ends here. */
    private Belt belt(BuildingSite site, GameDataset dataset) {
        String name = site.at(new Tile(port.x(), port.y())).orElseThrow().name();
        return dataset.content().belts().stream().filter(b -> name.equals(b.id()) || name.equals(b.undergroundId()) || name.equals(b.splitterId()))
                .findFirst().orElseThrow();
    }
}
