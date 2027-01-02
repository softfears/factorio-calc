package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.production.MachineSetup;

import java.util.List;

/** A cold-start bank for a single Kovarex cell. Only natural uranium processing makes the initial catalyst.
 * Reserve logic stops ore feed once the cell has both 40 U-235 and 5 U-238. Four chests buffer the stochastic U-238 coproduct
 * until enrichment starts, then feed it back in preference to the normal U-238 supply. */
final class KovarexSeedBank {
    static final String RECIPE = "uranium-processing";
    /** A second bank is not needed just because the player chose a faster belt. Bound its size and power draw. */
    static final int CENTRIFUGES = 18;

    static int count(double beltRate, double oreRate) {
        return Math.max(1, Math.min(CENTRIFUGES, (int) Math.floor(beltRate * 0.9 / oreRate + 1e-9)));
    }
    private static final String ORE = "uranium-ore";
    private static final String RARE = "uranium-235";
    private final GameDataset dataset;
    private final Belt belt;
    private final int limit;

    KovarexSeedBank(GameDataset dataset, Belt belt, int limit) {
        this.dataset = dataset;
        this.belt = belt;
        this.limit = limit;
    }

    /** Completes the fixed Kovarex cell: the rare-isotope reserve chest is at (1,3). */
    Port add(BuildingSite site, PlacedEntity reserve) {
        var recipe = dataset.recipe(RECIPE);
        var machine = dataset.machine("centrifuge");
        double oreRate = recipe.ingredients().stream().filter(i -> i.item().equals(ORE)).mapToDouble(i -> i.amount()).sum()
                * machine.speed() / recipe.seconds();
        int count = Math.min(limit, count(belt.itemsPerSecond(), oreRate));
        int top = -6 - (count - 1) * 4;
        MachineSetup setup = new MachineSetup(machine.id(), null, List.of(), List.of());

        // The catalyst feeder reads the same isolated inventory as the surplus inserter.
        PlacedEntity seed = PlacedEntity.small("fast-inserter", new Tile(1, 2), Direction.NORTH, new PlacedEntity.KovarexSeedSupply(true));
        site.add(seed);
        site.redWire(reserve, false, seed, false);
        // Feedback avoids restarting the bank every time an inserter briefly holds a catalyst.
        PlacedEntity latch = new PlacedEntity("decider-combinator", -1, 1, 2, 1, Direction.EAST,
                new PlacedEntity.KovarexStartupLatch());
        site.add(latch);
        site.redWire(reserve, false, latch, false);
        site.redWire(latch, true, latch, false);
        PlacedEntity previous = seed;
        for (int i = 0; i < count; i++) {
            int y = -6 - i * 4;
            site.add(new PlacedEntity(machine.id(), 3, y, 3, 3, Direction.NORTH,
                    new PlacedEntity.MachineWork(RECIPE, false, setup)));
            PlacedEntity feed = PlacedEntity.small("fast-inserter", new Tile(6, y + 2), Direction.EAST, new PlacedEntity.KovarexSeedSupply(false));
            site.add(feed);
            site.redWire(previous, false, feed, false);
            previous = feed;
            site.add("fast-inserter", new Tile(2, y + 2), Direction.EAST, PlacedEntity.PLAIN);
        }
        site.belt(belt, new Tile(7, top), new Tile(7, -4));
        site.belt(belt, new Tile(1, top), new Tile(1, -3));
        // Facing south, the left half is x=1; only U-235 can leave it.
        site.prioritySplitter(belt, new Tile(0, -2), new Tile(1, -2), Direction.SOUTH,
                new PlacedEntity.SplitterPriority(null, "left", RARE));
        site.belt(belt, new Tile(1, -1), new Tile(1, 1));
        site.belt(belt, new Tile(0, -1), new Tile(-12, -1));

        // Buffer the common isotope rather than discarding it or blocking natural U-235 production.
        for (int x : List.of(-3, -6, -9, -12)) {
            site.add("fast-inserter", new Tile(x, 0), Direction.NORTH, PlacedEntity.PLAIN);
            site.add("steel-chest", new Tile(x, 1), Direction.NORTH, PlacedEntity.PLAIN);
            site.add("fast-inserter", new Tile(x, 2), Direction.NORTH, PlacedEntity.PLAIN);
        }
        site.belt(belt, new Tile(-12, 3), new Tile(-4, 3));
        // The outgoing rare-surplus line crosses over this underground return.
        site.beltTile(belt, new Tile(-3, 3), Direction.SOUTH);
        site.undergroundBelt(belt, new Tile(-3, 4), new Tile(-3, 6));
        site.belt(belt, new Tile(-3, 7), new Tile(-3, 10), new Tile(7, 10), new Tile(7, 9));
        site.belt(belt, new Tile(-2, 5), new Tile(-13, 5));
        site.prioritySplitter(belt, new Tile(7, 8), new Tile(8, 8), Direction.NORTH,
                new PlacedEntity.SplitterPriority("left", "right"));
        site.beltTile(belt, new Tile(8, 7), Direction.NORTH);
        site.belt(belt, new Tile(8, 10), new Tile(8, 9));
        return new Port(ORE, true, count * oreRate, 7, top, Edge.NORTH);
    }
}
