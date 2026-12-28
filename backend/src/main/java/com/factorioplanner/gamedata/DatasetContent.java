package com.factorioplanner.gamedata;

import com.factorioplanner.defence.Defence;
import com.factorioplanner.item.Flooring;
import com.factorioplanner.item.Item;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.logistics.Inserter;
import com.factorioplanner.logistics.InserterCapacityLevel;
import com.factorioplanner.logistics.Pipeline;
import com.factorioplanner.logistics.Roboport;
import com.factorioplanner.machine.Beacon;
import com.factorioplanner.machine.Machine;
import com.factorioplanner.machine.Module;
import com.factorioplanner.machine.Quality;
import com.factorioplanner.planet.Planet;
import com.factorioplanner.power.Accumulator;
import com.factorioplanner.power.ElectricPole;
import com.factorioplanner.power.PowerSource;
import com.factorioplanner.recipe.Recipe;

import java.util.List;

/**
 * The dataset file as it is written on disk and sent to the client.
 *
 * @param roboport {@code null} when the dataset describes none; factories then have no robots
 */
public record DatasetContent(
        String id,
        String name,
        String gameVersion,
        String variant,
        DatasetSource source,
        List<Item> items,
        List<Recipe> recipes,
        List<Machine> machines,
        List<Module> modules,
        List<Beacon> beacons,
        List<Belt> belts,
        List<Inserter> inserters,
        List<InserterCapacityLevel> inserterCapacityLevels,
        int maximumBeltStackSize,
        List<ElectricPole> electricPoles,
        List<Flooring> floorings,
        Roboport roboport,
        List<Defence> defences,
        Pipeline pipeline,
        List<Quality> qualities,
        List<ProductivityResearch> productivityResearch,
        LabResearch labResearch,
        Accumulator accumulator,
        List<PowerSource> powerSources,
        List<Planet> planets,
        DatasetDefaults defaults) {

    private static final LabResearch NO_LAB_RESEARCH = new LabResearch("", "", List.of());

    public DatasetContent {
        labResearch = labResearch == null ? NO_LAB_RESEARCH : labResearch;
        electricPoles = electricPoles == null ? List.of() : List.copyOf(electricPoles);
        floorings = floorings == null ? List.of() : List.copyOf(floorings);
        defences = defences == null ? List.of() : List.copyOf(defences);
        powerSources = powerSources == null ? List.of() : List.copyOf(powerSources);
        planets = planets == null ? List.of() : List.copyOf(planets);
    }
}
