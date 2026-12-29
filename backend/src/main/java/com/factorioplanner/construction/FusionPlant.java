package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.PlacedEntity.MachineWork;
import com.factorioplanner.machine.Machine;
import com.factorioplanner.production.MachineSetup;

import java.util.List;

/**
 * Two fusion reactors side by side, so that each works twice as hard, with four generators at each of them. The hot
 * coolant goes around to two cryogenic plants and returns cold to the reactors.
 */
final class FusionPlant implements PlantKind {

    private static final String COOLING = "fluoroketone-cooling";
    private static final String COLD = "fluoroketone-cold";
    private static final int REACTORS = 2;
    private static final int GENERATORS = 4 * REACTORS;
    /** Rows of hot coolant behind the generators. */
    private static final int HOT_ABOVE = -6;
    private static final int HOT_BELOW = 11;
    private static final int COLD_ROW = 2;

    private final PlantData data;
    private final Machine reactor;
    private final Machine generator;
    private final Machine cooler;
    private final PlantInserter inserter;

    FusionPlant(PlantData data) {
        this.data = data;
        this.reactor = data.machine("fusion-reactor");
        this.generator = data.machine("fusion-generator");
        this.cooler = data.machine("cryogenic-plant");
        this.inserter = new PlantInserter(data.dataset().inserter("inserter"), 1);
    }

    private double ownWatts() {
        return REACTORS * (reactor.energy().activeWatts() + inserter.watts() + cooler.energy().activeWatts() + cooler.energy().drainWatts());
    }

    @Override
    public double mostWatts() {
        return GENERATORS * data.generatorWatts("fusion-generator") - ownWatts();
    }

    /** Always whole: with fewer generators the reactors only burn less, and that they do anyway. */
    @Override
    public PlantUnit unit(double watts) {
        PlantUnit unit = new PlantUnit();
        unit.watts = mostWatts() + ownWatts();
        unit.ownWatts = ownWatts();
        int size = reactor.size().getFirst();
        for (int i = 0; i < REACTORS; i++) {
            unit.machine(reactor, i * size, 0, Direction.NORTH);
        }
        // Their connections meet only one tile to the right of the reactors.
        for (int i = 0; i < GENERATORS / 2; i++) {
            int left = 1 + i * generator.size().getFirst();
            unit.generators(generator, left, -1, true, 1);
            unit.machine(generator, left, size, Direction.SOUTH);
        }
        int right = REACTORS * size;
        unit.chests.put("fusion-power-cell", REACTORS / data.dataset().recipe("burn:fusion-power-cell").seconds());
        unit.small(inserter.kind().id(), right, 2, Direction.EAST);
        unit.small("steel-chest", right + 1, 2, Direction.NORTH);
        unit.small(inserter.kind().id(), -1, 2, Direction.WEST);
        unit.small("steel-chest", -2, 2, Direction.NORTH);

        // Turned around, so that the first connections, in the last columns, take hot coolant from above and give cold below.
        int[] coolers = {-9, -15};
        int last = cooler.size().getFirst() - 1;
        for (int left : coolers) {
            unit.site.add(new PlacedEntity(cooler.id(), left, -4, cooler.size().get(0), cooler.size().get(1), Direction.SOUTH,
                    new MachineWork(COOLING, false, new MachineSetup(cooler.id(), null, List.of(), List.of()))));
            unit.pipes(left + last, HOT_ABOVE, left + last, HOT_ABOVE + 1);
            unit.pipes(left + last, COLD_ROW - 1, left + last, COLD_ROW);
        }
        unit.pipes(coolers[1] + last, HOT_ABOVE, right + 2, HOT_ABOVE);
        unit.pipes(right + 2, HOT_ABOVE, right + 2, HOT_BELOW);
        unit.pipes(1, HOT_BELOW, right + 2, HOT_BELOW);
        unit.pipes(coolers[1], COLD_ROW, -4, COLD_ROW);
        unit.pipes(-4, COLD_ROW, -4, COLD_ROW + 2);
        unit.pipes(-4, COLD_ROW + 2, -1, COLD_ROW + 2);
        unit.port(COLD, 0, coolers[1], COLD_ROW, Edge.WEST);
        return unit;
    }
}
