package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.blueprint.BlueprintImporter.PlacedBlueprint;
import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.construction.FactoryBuilder.PoleChoice;
import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.gamedata.DatasetRegistry;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.ProductionPlan;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/blueprints")
@Tag(name = "Blueprinty", description = "Schematy skopiowane z Factorio")
class BlueprintController {

    private static final int MAXIMUM_TEXT = 8_000_000;

    record ReadRequest(@NotBlank String datasetId, @NotBlank @Size(max = MAXIMUM_TEXT) String text) {
    }

    /**
     * @param index   which blueprint of the text to place
     * @param recipes recipe ids by machine group, for groups without one
     */
    record PlaceRequest(
            @NotNull @Valid ProductionPlan plan, @NotBlank @Size(max = MAXIMUM_TEXT) String text, @Min(0) int index,
            Map<String, String> recipes) {
    }

    /**
     * @param poles {@code null} for medium poles of normal quality
     * @param part  {@code null} for the whole factory
     * @param style {@code null} to build it the way it is drawn: with a main bus if the drawing has one
     */
    record ExportRequest(@NotNull @Valid ProductionPlan plan, @NotNull @Valid FactoryLayout layout, @NotBlank @Size(max = 200) String name,
                         PoleChoice poles, FactoryPart part, FactoryStyle style) {
    }

    private final DatasetRegistry registry;
    private final BlueprintDecoder decoder;
    private final BlueprintImporter importer;
    private final BlueprintExporter exporter;

    BlueprintController(DatasetRegistry registry, BlueprintDecoder decoder, BlueprintImporter importer, BlueprintExporter exporter) {
        this.registry = registry;
        this.decoder = decoder;
        this.importer = importer;
        this.exporter = exporter;
    }

    @PostMapping("/read")
    @Operation(summary = "Odczytuje blueprint lub księgę blueprintów z tekstu skopiowanego w grze")
    List<BlueprintContent> read(@Valid @RequestBody ReadRequest request) {
        return importer.read(registry.get(request.datasetId()), decoder.decode(request.text()));
    }

    @PostMapping("/place")
    @Operation(summary = "Zamienia blueprint na fragment diagramu fabryki")
    PlacedBlueprint place(@Valid @RequestBody PlaceRequest request) {
        List<Blueprint> blueprints = decoder.decode(request.text());
        if (request.index() >= blueprints.size()) {
            throw new InvalidRequestException("W tym tekście nie ma blueprintu o numerze " + (request.index() + 1) + ".", List.of());
        }
        return importer.place(registry.get(request.plan().datasetId()), request.plan(), blueprints.get(request.index()),
                request.recipes() == null ? Map.of() : request.recipes());
    }

    /** What the player pastes, and whether everything in it is connected. */
    record CheckedBlueprint(@JsonUnwrapped ExportedBlueprint blueprint, ConnectionCheck check) {
    }

    @PostMapping("/export")
    @Operation(summary = "Układa narysowaną fabrykę na siatce gry i zwraca tekst blueprintu do wklejenia",
            description = "Kopalnie, pompy, elektrownie i recyklery trzeba postawić w grze ręcznie; odpowiedź je wymienia.")
    CheckedBlueprint export(@Valid @RequestBody ExportRequest request) {
        GameDataset dataset = registry.get(request.plan().datasetId());
        ExportedBlueprint exported = exporter.export(dataset, request.plan(), request.layout(), request.name(),
                request.poles() == null ? PoleChoice.DEFAULT : request.poles(),
                request.part() == null ? FactoryPart.ALL : request.part(),
                request.style() == null ? FactoryStyle.of(request.layout()) : request.style());
        return new CheckedBlueprint(exported, ConnectionCheck.of(dataset, request.plan(), exported, decoder.raw(exported.text())));
    }
}
