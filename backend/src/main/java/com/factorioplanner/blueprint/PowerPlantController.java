package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.construction.DesignedPlant;
import com.factorioplanner.construction.DesignedPlant.Supply;
import com.factorioplanner.construction.PlantBuilder;
import com.factorioplanner.construction.PlantOrder;
import com.factorioplanner.gamedata.DatasetRegistry;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.planet.Planet;
import com.factorioplanner.power.PowerSource;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

@RestController
@RequestMapping("/api/v1/power-plants")
@Tag(name = "Elektrownie", description = "Elektrownie do wklejenia w grze")
class PowerPlantController {

    private static final Map<String, String> ICONS = Map.of("steam", "steam-engine", "solar", "solar-panel", "nuclear", "nuclear-reactor",
            "heating-tower", "heating-tower", "acid-steam", "steam-turbine", "fusion", "fusion-reactor");

    /**
     * @param planetId {@code null} in datasets without planets
     * @param canBuild whether the program lays out power plants there
     */
    record PlanetChoices(String planetId, boolean canBuild, List<SourceChoice> sources) {
    }

    /**
     * @param poles    kinds of poles that fit
     * @param usesBelt whether a belt brings fuel, so that its speed matters
     */
    record SourceChoice(String sourceId, List<String> poles, boolean usesBelt) {
    }

    /**
     * @param watts       what all copies together give all the time, without their own use
     * @param ownWatts    what they use themselves
     * @param supplies    what the player brings, for all copies together
     * @param startsAlone whether it starts without any other power
     */
    record DesignedPowerPlant(ExportedBlueprint blueprint, double watts, double ownWatts, List<Supply> supplies, boolean startsAlone) {
    }

    private final DatasetRegistry registry;
    private final PlantBuilder builder;
    private final BlueprintExporter exporter;

    PowerPlantController(DatasetRegistry registry, PlantBuilder builder, BlueprintExporter exporter) {
        this.registry = registry;
        this.builder = builder;
        this.exporter = exporter;
    }

    @GetMapping("/choices")
    @Operation(summary = "Elektrownie, które program umie ułożyć na każdej planecie")
    List<PlanetChoices> choices(@RequestParam String datasetId) {
        GameDataset dataset = registry.get(datasetId);
        List<Planet> planets = dataset.content().planets();
        if (planets.isEmpty()) {
            return List.of(new PlanetChoices(null, true, dataset.content().powerSources().stream().map(s -> choice(s.id())).toList()));
        }
        return planets.stream().map(p -> new PlanetChoices(p.id(), PlantBuilder.canBuild(p),
                p.powerSources().stream().map(PowerPlantController::choice).toList())).toList();
    }

    private static SourceChoice choice(String sourceId) {
        return new SourceChoice(sourceId, PlantBuilder.poles(sourceId), PlantBuilder.usesBelt(sourceId));
    }

    @PostMapping
    @Operation(summary = "Układa elektrownię o podanej mocy i zwraca tekst blueprintu do wklejenia")
    DesignedPowerPlant design(@Valid @RequestBody PlantOrder order) {
        GameDataset dataset = registry.get(order.datasetId());
        DesignedPlant plant = builder.build(dataset, order);
        PowerSource source = dataset.findPowerSource(order.sourceId()).orElseThrow();
        String name = "%s, %s".formatted(source.name(), megawatts(plant.watts() / plant.factory().copies()));
        List<String> icons = Stream.of(ICONS.getOrDefault(source.id(), source.id())).filter(id -> dataset.findItem(id).isPresent()).toList();
        return new DesignedPowerPlant(exporter.write(dataset, plant.factory(), name, icons), plant.watts(), plant.ownWatts(), plant.supplies(),
                plant.startsAlone());
    }

    private static String megawatts(double watts) {
        double megawatts = watts / PowerSource.WATTS_PER_UNIT;
        return megawatts < 10 ? "%.1f MW".formatted(megawatts).replace('.', ',') : Math.round(megawatts) + " MW";
    }
}
