package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.PlacedEntity.MachineWork;
import com.factorioplanner.machine.FluidPort;
import com.factorioplanner.machine.Machine;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.recipe.Recipe;

import java.util.List;

/** One chemical plant that turns acid into steam, and a pipe with steam between two double rows of turbines. */
final class AcidPlant implements PlantKind {

    private static final String RECIPE = "acid-neutralisation";
    private static final String ACID = "sulfuric-acid";
    /** Turbines behind one another on each side of the pipe. */
    private static final int DEPTH = 2;
    private static final int LEFT = -4;
    private static final int TOP = -3;

    private final PlantData data;
    private final Machine chemicalPlant;
    private final Machine turbine;
    private final Recipe recipe;
    private final double steam;
    private final double steamPerTurbine;
    private final double turbineWatts;
    private final PlantInserter inserter;

    AcidPlant(PlantData data) {
        this.data = data;
        this.chemicalPlant = data.machine("chemical-plant");
        this.turbine = data.machine("steam-turbine");
        this.recipe = data.dataset().recipe(RECIPE);
        this.steam = recipe.products().getFirst().amount() / recipe.seconds() * chemicalPlant.speed();
        this.steamPerTurbine = data.dataset().recipe("generate:steam-turbine").ingredients().getFirst().amount();
        this.turbineWatts = data.generatorWatts("steam-turbine");
        this.inserter = PlantInserter.find(data.dataset(), perSecond("calcite"), 3, true).orElseThrow();
    }

    private double perSecond(String item) {
        return recipe.ingredients().stream().filter(i -> i.item().equals(item)).findFirst().orElseThrow().amount() / recipe.seconds() * chemicalPlant.speed();
    }

    private double ownWatts() {
        return chemicalPlant.energy().activeWatts() + chemicalPlant.energy().drainWatts() + inserter.watts();
    }

    @Override
    public double mostWatts() {
        return steam / steamPerTurbine * turbineWatts - ownWatts();
    }

    @Override
    public PlantUnit unit(double watts) {
        int turbines = (int) Math.ceil((watts + ownWatts()) / turbineWatts - 1e-9);
        PlantUnit unit = new PlantUnit();
        unit.watts = Math.min(turbines * turbineWatts, steam / steamPerTurbine * turbineWatts);
        unit.ownWatts = ownWatts();
        double work = unit.watts / (steam / steamPerTurbine * turbineWatts);
        unit.site.add(new PlacedEntity(chemicalPlant.id(), LEFT, TOP, 3, 3, Direction.NORTH,
                new MachineWork(RECIPE, false, new MachineSetup(chemicalPlant.id(), null, List.of(), List.of()))));

        // The second connection on either side stays free, so pipes reach the first one from a row farther away.
        FluidPort in = chemicalPlant.fluidInputs().getFirst();
        FluidPort out = chemicalPlant.fluidOutputs().getFirst();
        int left = LEFT - 3;
        unit.pipes(left, TOP - 2, LEFT + in.offset(), TOP - 2);
        unit.pipes(LEFT + in.offset(), TOP - 2, LEFT + in.offset(), TOP - 1);
        unit.port(ACID, perSecond(ACID) * work, left, TOP - 2, Edge.WEST);
        int lane = 1;
        unit.pipes(LEFT + out.offset(), 0, LEFT + out.offset(), lane);

        unit.site.belt(data.belt(), new Tile(left, TOP), new Tile(LEFT - 2, TOP), new Tile(LEFT - 2, TOP + 2));
        unit.port("calcite", perSecond("calcite") * work, left, TOP, Edge.WEST);
        for (int i = 0; i < inserter.count(); i++) {
            unit.small(inserter.kind().id(), LEFT - 1, TOP + 2 - i, Direction.WEST);
        }

        int columns = (turbines + 2 * DEPTH - 1) / (2 * DEPTH);
        int placed = 0;
        for (int i = 0; i < columns; i++) {
            for (boolean isUp : new boolean[] {true, false}) {
                int count = Math.min(DEPTH, turbines - placed);
                unit.generators(turbine, PlantData.offset(i), isUp ? lane - 1 : lane + 1, isUp, count);
                placed += count;
            }
        }
        unit.pipes(LEFT + out.offset(), lane, PlantData.offset(columns - 1) + 1, lane);
        return unit;
    }
}
