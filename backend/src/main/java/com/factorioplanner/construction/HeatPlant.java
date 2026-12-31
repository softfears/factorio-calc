package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.machine.Machine;
import com.factorioplanner.power.PowerSource;
import com.factorioplanner.power.NuclearModules;
import com.factorioplanner.power.ReactorGrid;

/**
 * Heat from the middle goes west and east through a double line of heat pipes. Heat exchangers stand on both sides of
 * the line, each with two turbines behind it. The middle holds nuclear reactors or heating towers.
 */
final class HeatPlant implements PlantKind {

    private static final String BOILING = "boil:heat-exchanger";
    private static final int TURBINES = 2;
    /** Rows of the double line are 0 and 1, so these are the nearest rows of exchangers. */
    private static final int ABOVE = -1;
    private static final int BELOW = 2;
    private static final int MOST_TOWERS = 8;
    /** First row above everything else, for the belt with fuel. */
    private static final int FUEL_ROW = -13;

    /**
     * What stands in the middle, with its left edge at column 0.
     *
     * @param width  columns, with heat pipes that collect the heat
     * @param bottom last row that it takes
     */
    private record Middle(int left, int width, int bottom) {

        int right() {
            return left + width - 1;
        }
    }

    private final PlantData data;
    private final boolean isNuclear;
    private final boolean automated;
    private final NuclearModules nuclearModules;
    private final Machine exchanger;
    private final Machine turbine;
    private final double exchangerWatts;
    private final PlantInserter inserter;

    HeatPlant(PlantData data, boolean isNuclear) {
        this(data, isNuclear, false, true);
    }

    HeatPlant(PlantData data, boolean isNuclear, boolean automated, boolean grouped) {
        this.data = data;
        this.automated = automated && isNuclear;
        this.isNuclear = isNuclear;
        this.nuclearModules = this.automated ? NuclearModules.of(data.dataset(), grouped) : null;
        this.exchanger = data.machine("heat-exchanger");
        this.turbine = data.machine("steam-turbine");
        this.exchangerWatts = exchanger.energy().activeWatts();
        this.inserter = isNuclear ? new PlantInserter(data.dataset().inserter("inserter"), 1)
                : PlantInserter.find(data.dataset(), fuelPerTower(), 3, true).orElseThrow(data::weakFuel);
    }

    private double heatWatts() {
        return isNuclear ? data.dataset().recipe("burn:uranium-fuel-cell").products().stream().filter(p -> p.item().equals("heat")).findFirst().orElseThrow()
                .amount() / data.dataset().recipe("burn:uranium-fuel-cell").seconds() * PowerSource.WATTS_PER_UNIT : tower().energy().activeWatts();
    }

    private Machine tower() {
        return data.machine("heating-tower");
    }

    /** Items per second for one tower at full power. */
    private double fuelPerTower() {
        return tower().energy().activeWatts() / tower().energy().effectivity() / data.fuel().fuel().energyJoules();
    }

    private double heatOf(int sources) {
        return isNuclear ? sources * (1 + ReactorGrid.bonus(sources)) * heatWatts() : sources * heatWatts();
    }

    private int mostSources() {
        if (isNuclear) {
            return nuclearModules == null ? 4 : nuclearModules.mostReactors();
        }
        int pairs = (int) Math.min(MOST_TOWERS / 2, data.beltCapacity() / fuelPerTower() / 2 + 1e-9);
        if (pairs < 1) {
            throw data.weakFuel();
        }
        return 2 * pairs;
    }

    /** Reactors and towers stand in two columns, so their number is even. Only a reactor may be alone. */
    private int sourcesFor(double watts) {
        if (nuclearModules != null) return nuclearModules.reactorsFor(watts);
        for (int count = isNuclear ? 1 : 2; count < mostSources(); count = count == 1 ? 2 : count + 2) {
            if (usable(count) >= watts - 1e-3) {
                return count;
            }
        }
        return mostSources();
    }

    private double usable(int sources) {
        return nuclearModules == null ? Math.min(heatOf(sources), mostExchangers() * exchangerWatts) - ownWatts(sources)
                : nuclearModules.usableWatts(sources);
    }

    private double ownWatts(int sources) {
        return nuclearModules != null ? sources * nuclearModules.ownWattsPerReactor()
                : sources * inserter.watts() * (isNuclear ? 2 : 1);
    }

    /** In 1.1 each of the four rows has a pump of its own. */
    private int mostExchangers() {
        return data.isLegacy() ? 4 * (int) (data.pumpPerSecond() / data.waterFor(BOILING)) : Integer.MAX_VALUE;
    }

    @Override
    public double mostWatts() {
        return usable(mostSources());
    }

    @Override
    public PlantUnit unit(double watts) {
        int sources = sourcesFor(watts);
        double own = ownWatts(sources);
        int exchangers = Math.max(4, (int) Math.ceil((watts + own) / exchangerWatts - 1e-9));
        PlantUnit unit = new PlantUnit();
        unit.watts = Math.min(exchangers * exchangerWatts, heatOf(sources));
        unit.ownWatts = own;
        Middle middle = isNuclear ? reactors(unit, sources) : towers(unit, sources);

        int[] rows = new int[4];
        for (int i = 0; i < exchangers; i++) {
            rows[i % 4]++;
        }
        int west = side(unit, middle.left() - 1, rows[0], rows[2], true);
        int east = side(unit, middle.right() + 1, rows[1], rows[3], false);
        double water = data.waterFor(BOILING);
        if (data.isLegacy()) {
            unit.port("water", rows[0] * water, westEnd(middle, rows[0]), ABOVE, Edge.WEST);
            unit.port("water", rows[2] * water, westEnd(middle, rows[2]), BELOW, Edge.WEST);
            unit.port("water", rows[1] * water, eastEnd(middle, rows[1]), ABOVE, Edge.EAST);
            unit.port("water", rows[3] * water, eastEnd(middle, rows[3]), BELOW, Edge.EAST);
            unit.ports.stream().filter(p -> p.itemId().equals("water")).forEach(p -> unit.pipes(p.x(), p.y(), p.x(), p.y()));
        } else {
            unit.pipes(west, ABOVE, west, BELOW);
            unit.pipes(west, ABOVE, westEnd(middle, rows[0]), ABOVE);
            unit.pipes(west, BELOW, westEnd(middle, rows[2]), BELOW);
            unit.pipes(east, ABOVE, east, BELOW);
            unit.pipes(east, ABOVE, eastEnd(middle, rows[1]), ABOVE);
            unit.pipes(east, BELOW, eastEnd(middle, rows[3]), BELOW);
            int link = Math.max(BELOW + 1, middle.bottom() + (automated && sources == 4 ? 7 : 1));
            unit.pipes(middle.left() - 1, BELOW, middle.left() - 1, link);
            unit.pipes(middle.left() - 1, link, middle.right() + 1, link);
            unit.pipes(middle.right() + 1, BELOW, middle.right() + 1, link);
            unit.port("water", exchangers * water, west, 0, Edge.WEST);
            if (automated && sources == 4) lowerBelts(unit, middle, link);
        }
        if (automated && data.isLegacy() && sources == 4) lowerBelts(unit, middle, -1);
        if (!isNuclear) {
            int column = 4;
            unit.site.belt(data.belt(), new Tile(west, FUEL_ROW), new Tile(column, FUEL_ROW), new Tile(column, middle.bottom()));
            unit.port(data.fuel().id(), unit.watts / heatWatts() * fuelPerTower(), west, FUEL_ROW, Edge.WEST);
        }
        return unit;
    }

    /** Column of the pipe behind the last exchanger of a row. */
    private static int westEnd(Middle middle, int count) {
        return middle.left() - 2 - lastColumn(count) - 1;
    }

    private static int eastEnd(Middle middle, int count) {
        return middle.right() + 2 + lastColumn(count) + 1;
    }

    private static int lastColumn(int count) {
        return PlantData.offset(count - 1) + 2;
    }

    /**
     * One arm of the line.
     *
     * @param riser free column next to the middle, where the water pipe goes around it
     * @return the column behind the longer row
     */
    private int side(PlantUnit unit, int riser, int above, int below, boolean isWest) {
        int way = isWest ? -1 : 1;
        for (int i = 0; i < above; i++) {
            exchanger(unit, riser + way * (1 + PlantData.offset(i)), true, isWest, i);
            if (i < below) {
                exchanger(unit, riser + way * (1 + PlantData.offset(i)), false, isWest, i);
            }
        }
        int last = riser + way * (1 + PlantData.offset(above - 1) + 1);
        unit.heatPipes(riser, 0, last, 1);
        return riser + way * (1 + lastColumn(above) + 1);
    }

    /** @param near its column closest to the middle */
    private void exchanger(PlantUnit unit, int near, boolean isUp, boolean isWest, int index) {
        int left = isWest ? near - 2 : near;
        unit.machine(exchanger, left, isUp ? -2 : 2, isUp ? Direction.NORTH : Direction.SOUTH);
        unit.generators(turbine, left, isUp ? -3 : 4, isUp, TURBINES);
        if (index % 2 == 0 && index > 0) {
            int gap = isWest ? near + 1 : near - 1;
            unit.pipes(gap, isUp ? ABOVE : BELOW, gap, isUp ? ABOVE : BELOW);
        }
    }

    /** Fuel cells come from chests, because a chest full of them lasts for days. */
    private Middle reactors(PlantUnit unit, int count) {
        Machine reactor = data.machine("nuclear-reactor");
        if (!automated) unit.chests.put("uranium-fuel-cell", count / data.dataset().recipe("burn:uranium-fuel-cell").seconds());
        int size = reactor.size().getFirst();
        int rows = count > 2 ? 2 : 1;
        int top = rows == 2 ? 1 - size : -size / 2;
        for (int i = 0; i < count; i++) {
            int left = i % 2 * size;
            boolean isAbove = i < 2;
            boolean controlled = automated && !data.isLegacy();
            PlacedEntity core = new PlacedEntity(reactor.id(), left, top + i / 2 * size, size, size,
                    Direction.NORTH, controlled ? new PlacedEntity.ReactorReading() : PlacedEntity.PLAIN);
            unit.site.add(core);
            int beside = isAbove ? top - 1 : top + rows * size;
            int chest = isAbove ? beside - 1 : beside + 1;
            PlacedEntity fuelArm = PlacedEntity.small(inserter.kind().id(), new Tile(left + 1, beside),
                    isAbove ? Direction.NORTH : Direction.SOUTH,
                    controlled ? new PlacedEntity.ReactorFuelInserter() : PlacedEntity.PLAIN);
            unit.site.add(fuelArm);
            if (controlled) {
                int row = beside + (isAbove ? -3 : 3);
                PlacedEntity decider = new PlacedEntity("decider-combinator", left + 1, row, 2, 1,
                        Direction.EAST, new PlacedEntity.ReactorDecider(800));
                unit.site.add(decider);
                unit.site.redWire(core, false, decider, false);
                unit.site.redWire(decider, true, fuelArm, false);
            }
            unit.small(automated ? "long-handed-inserter" : inserter.kind().id(), left + 3,
                    beside, isAbove ? Direction.SOUTH : Direction.NORTH);
            if (!automated) {
                unit.small("steel-chest", left + 1, chest, Direction.NORTH);
                unit.small("steel-chest", left + 3, chest, Direction.NORTH);
            }
        }
        int width = Math.min(2, count) * size;
        if (automated) {
            double rate = Math.min(count, 2) / data.dataset().recipe("burn:uranium-fuel-cell").seconds();
            reactorBelts(unit, width, top - 2, top - 3, -14, Edge.NORTH, rate, -1);
        }
        return new Middle(0, width, top + rows * size - 1 + (rows == 2 ? (automated ? 3 : 2) : 0));
    }


    /** Supply and return each row on separate belts; the return arm reaches across the supply belt. */
    private void reactorBelts(PlantUnit unit, int width, int fuelY, int wasteY, int outside, Edge edge, double rate, int waterCrossing) {
        int right = width - 1;
        boolean pair = width > data.machine("nuclear-reactor").size().getFirst();
        Direction inward = Direction.values()[edge.ordinal()].opposite();
        int splitY = fuelY - inward.dy * 5;
        int supplyEnd = pair ? splitY - inward.dy : fuelY;
        if (waterCrossing < 0) {
            if (pair) unit.site.belt(data.belt(), new Tile(0, outside), new Tile(0, supplyEnd));
            else unit.site.belt(data.belt(), new Tile(0, outside), new Tile(0, fuelY), new Tile(1, fuelY));
            unit.site.belt(data.belt(), new Tile(3, wasteY), new Tile(right, wasteY), new Tile(right, outside));
        } else {
            // The common water pipe runs across the two return/supply columns, above their underground belts.
            unit.site.belt(data.belt(), new Tile(0, outside), new Tile(0, waterCrossing + 2));
            unit.site.undergroundBelt(data.belt(), new Tile(0, waterCrossing + 1), new Tile(0, waterCrossing - 1));
            if (waterCrossing - 2 == supplyEnd) unit.site.beltTile(data.belt(), new Tile(0, supplyEnd), inward);
            else unit.site.belt(data.belt(), new Tile(0, waterCrossing - 2), new Tile(0, supplyEnd));
            unit.site.belt(data.belt(), new Tile(3, wasteY), new Tile(right, wasteY), new Tile(right, waterCrossing - 2));
            unit.site.undergroundBelt(data.belt(), new Tile(right, waterCrossing - 1), new Tile(right, waterCrossing + 1));
            unit.site.belt(data.belt(), new Tile(right, waterCrossing + 2), new Tile(right, outside));
        }
        if (pair) {
            // Share even the first batch between both reactors. Each branch ends at its own fuel arm;
            // otherwise the cells roll past a disabled arm and collect on tiles it can never reach.
            int branchY = splitY + inward.dy;
            int secondArm = data.machine("nuclear-reactor").size().getFirst() + 1;
            unit.site.splitter(data.belt(), new Tile(0, splitY), new Tile(1, splitY), inward, null);
            unit.site.belt(data.belt(), new Tile(0, branchY), new Tile(0, fuelY), new Tile(1, fuelY));
            unit.site.belt(data.belt(), new Tile(1, branchY), new Tile(secondArm - 1, branchY));
            // Turn before entering the underground, rather than side-loading a single lane.
            unit.site.beltTile(data.belt(), new Tile(secondArm, branchY), inward);
            unit.site.undergroundBelt(data.belt(), new Tile(secondArm, branchY + inward.dy), new Tile(secondArm, fuelY));
        }
        unit.port("uranium-fuel-cell", rate, 0, outside, edge);
        String waste = data.dataset().recipe("burn:uranium-fuel-cell").products().stream()
                .map(p -> p.item()).filter(item -> !item.equals("heat")).findFirst().orElseThrow();
        unit.ports.add(new ConstructedFactory.Port(waste, false, rate, right, outside, edge));
    }

    private void lowerBelts(PlantUnit unit, Middle middle, int link) {
        int wasteY = middle.bottom();
        reactorBelts(unit, middle.width(), wasteY - 1, wasteY, Math.max(15, link + 4), Edge.SOUTH,
                2 / data.dataset().recipe("burn:uranium-fuel-cell").seconds(), link);
    }

    /** Two columns of towers with a belt between them. Heat pipes on the outer sides collect the heat. */
    private Middle towers(PlantUnit unit, int count) {
        int rows = count / 2;
        int size = tower().size().getFirst();
        // Between towers a row stays free for poles.
        int pitch = size + 1;
        int top = 1 - 2 * rows;
        int bottom = -top;
        for (int i = 0; i < count; i++) {
            int y = top + i / 2 * pitch;
            boolean isWest = i % 2 == 0;
            unit.machine(tower(), isWest ? 0 : 6, y, Direction.NORTH);
            for (int k = 0; k < inserter.count(); k++) {
                unit.small(inserter.kind().id(), isWest ? 3 : 5, y + (k + 1) % 3, isWest ? Direction.EAST : Direction.WEST);
            }
        }
        unit.heatPipes(-1, top, -1, bottom);
        unit.heatPipes(9, top, 9, bottom);
        return new Middle(-1, 11, bottom);
    }

    @Override
    public boolean startsAlone() {
        return !inserter.isElectric();
    }
}
