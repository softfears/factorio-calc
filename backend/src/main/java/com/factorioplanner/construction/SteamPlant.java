package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.machine.Machine;

/**
 * Boilers on both sides of a belt with fuel, and behind every boiler two steam engines. Water runs through the boilers
 * themselves. After every second boiler there is a free column for poles, bridged by one pipe.
 */
final class SteamPlant implements PlantKind {

    /** A longer line would be hard to place beside water. */
    private static final int MOST_IN_ROW = 20;
    private static final int ENGINES = 2;

    private final PlantData data;
    private final Machine boiler;
    private final Machine engine;
    private final Belt belt;
    private final PlantInserter inserter;
    private final double fuelPerSecond;

    SteamPlant(PlantData data) {
        this.data = data;
        this.boiler = data.machine("boiler");
        this.engine = data.machine("steam-engine");
        this.belt = data.belt();
        this.fuelPerSecond = boiler.energy().activeWatts() / data.fuel().fuel().energyJoules();
        this.inserter = PlantInserter.find(data.dataset(), fuelPerSecond, boiler.size().get(0), true).orElseThrow(data::weakFuel);
    }

    @Override
    public double mostWatts() {
        double fuelled = data.beltCapacity() / fuelPerSecond;
        double watered = data.isLegacy() ? data.pumpPerSecond() / data.waterFor("boil:boiler") : Double.MAX_VALUE;
        int boilers = (int) Math.min(2 * MOST_IN_ROW, Math.min(fuelled, watered) + 1e-9);
        if (boilers < 1) {
            throw data.weakFuel();
        }
        return boilers * net();
    }

    private double net() {
        return boiler.energy().activeWatts() - inserter.watts();
    }

    @Override
    public PlantUnit unit(double watts) {
        int boilers = (int) Math.ceil(watts / net() - 1e-9);
        int above = (boilers + 1) / 2;
        PlantUnit unit = new PlantUnit();
        unit.watts = boilers * boiler.energy().activeWatts();
        unit.ownWatts = boilers * inserter.watts();
        row(unit, above, true);
        row(unit, boilers - above, false);
        int end = PlantData.offset(above - 1) + 2;
        unit.site.belt(belt, new Tile(end, 0), new Tile(0, 0));
        unit.port(data.fuel().id(), boilers * fuelPerSecond, end, 0, Edge.EAST);
        unit.pipes(-1, -2, -1, boilers > above ? 2 : 0);
        unit.port("water", boilers * data.waterFor("boil:boiler"), -1, 0, Edge.WEST);
        return unit;
    }

    private void row(PlantUnit unit, int count, boolean isUp) {
        int side = isUp ? -1 : 1;
        for (int i = 0; i < count; i++) {
            int left = PlantData.offset(i);
            unit.machine(boiler, left, isUp ? -3 : 2, isUp ? Direction.NORTH : Direction.SOUTH);
            // The middle one first, then the others.
            for (int k = 0; k < inserter.count(); k++) {
                unit.small(inserter.kind().id(), left + (k + 1) % 3, side, isUp ? Direction.SOUTH : Direction.NORTH);
            }
            unit.generators(engine, left, isUp ? -4 : 4, isUp, ENGINES);
            if (i % 2 == 0 && i > 0) {
                unit.pipes(left - 1, 2 * side, left - 1, 2 * side);
            }
        }
    }

    /** The column of the water pipe runs through all lines. In 1.1 every line needs a pump of its own. */
    @Override
    public boolean sharesWater() {
        return !data.isLegacy();
    }

    @Override
    public boolean startsAlone() {
        return !inserter.isElectric();
    }
}
