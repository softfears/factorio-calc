package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.construction.FactoryBuilder.PoleChoice;
import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.gamedata.DatasetRegistry;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.ProductionPlan;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Exports a drawn factory and checks at once whether everything in it is connected. */
public class BlueprintPress {

    /**
     * @param poles {@code null} for medium poles of normal quality
     * @param part  {@code null} for the whole factory
     * @param style {@code null} to build it the way it is drawn: with a main bus if the drawing has one
     */
    public record ExportRequest(@NotNull @Valid ProductionPlan plan, @NotNull @Valid FactoryLayout layout, @NotBlank @Size(max = 200) String name,
                                PoleChoice poles, FactoryPart part, FactoryStyle style, boolean includePower, boolean optimizeLayout) {

        public ExportRequest {
            poles = poles == null ? PoleChoice.DEFAULT : poles;
            part = part == null ? FactoryPart.ALL : part;
            style = style != null || layout == null ? style : FactoryStyle.of(layout);
        }

        public ExportRequest(ProductionPlan plan, FactoryLayout layout, String name, PoleChoice poles, FactoryPart part, FactoryStyle style) {
            this(plan, layout, name, poles, part, style, false, false);
        }

        public ExportRequest(ProductionPlan plan, FactoryLayout layout, String name, PoleChoice poles, FactoryPart part, FactoryStyle style, boolean includePower) {
            this(plan, layout, name, poles, part, style, includePower, false);
        }

        public ExportRequest withoutOptimization() {
            return new ExportRequest(plan, layout, name, poles, part, style, includePower, false);
        }

        public ExportRequest withPlan(ProductionPlan changed) {
            return new ExportRequest(changed, layout, name, poles, part, style, includePower, optimizeLayout);
        }
    }

    /** What the player pastes, and whether everything in it is connected. */
    public record CheckedBlueprint(@JsonUnwrapped ExportedBlueprint blueprint, ConnectionCheck check, BlueprintOptimization.Search layoutSearch) {
        public CheckedBlueprint(ExportedBlueprint blueprint, ConnectionCheck check) {
            this(blueprint, check, null);
        }
    }

    private final DatasetRegistry registry;
    private final BlueprintDecoder decoder;
    private final BlueprintExporter exporter;

    public BlueprintPress(DatasetRegistry registry, BlueprintDecoder decoder, BlueprintExporter exporter) {
        this.registry = registry;
        this.decoder = decoder;
        this.exporter = exporter;
    }

    public CheckedBlueprint export(ExportRequest request) {
        GameDataset dataset = registry.get(request.plan().datasetId());
        if (request.optimizeLayout()) {
            return BlueprintOptimization.choose(dataset, request, candidate -> exportOnce(dataset, candidate));
        }
        return exportOnce(dataset, request);
    }

    private CheckedBlueprint exportOnce(GameDataset dataset, ExportRequest request) {
        ExportedBlueprint exported = exporter.export(dataset, request.plan(), request.layout(), request.name(), request.poles(), request.part(), request.style(), request.includePower());
        return new CheckedBlueprint(exported, ConnectionCheck.of(dataset, request.plan(), exported, decoder.raw(exported.text())));
    }
}
