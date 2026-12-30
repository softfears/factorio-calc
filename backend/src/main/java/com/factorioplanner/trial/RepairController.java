package com.factorioplanner.trial;

import com.factorioplanner.blueprint.BlueprintPress.CheckedBlueprint;
import com.factorioplanner.blueprint.BlueprintPress.ExportRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/repairs")
@Tag(name = "Naprawa fabryki", description = "Fabryka budowana i wypróbowywana od nowa, aż zrobi cały plan")
class RepairController {

    /**
     * @param factory what is exported, with the same choices as for the blueprint that needs a repair
     * @param trialId trial of that blueprint, so that it is not played twice; {@code null} without one
     */
    record RepairRequest(@NotNull @Valid ExportRequest factory, @NotNull Supply supply, UUID trialId) {
    }

    private final RepairService service;

    RepairController(RepairService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Zaczyna naprawę fabryki", description = "Dokłada maszyny i taśmy tam, gdzie próba w grze pokazała braki, i próbuje jeszcze raz. Trwa w tle.")
    RepairStatus start(@Valid @RequestBody RepairRequest request) {
        return service.start(request);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Postęp naprawy, a po jej końcu wynik")
    RepairStatus get(@PathVariable UUID id) {
        return service.get(id);
    }

    @GetMapping("/{id}/blueprint")
    @Operation(summary = "Naprawiony blueprint")
    CheckedBlueprint blueprint(@PathVariable UUID id) {
        return service.blueprint(id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Przerywa naprawę albo usuwa jej wynik")
    void stop(@PathVariable UUID id) {
        service.stop(id);
    }
}
