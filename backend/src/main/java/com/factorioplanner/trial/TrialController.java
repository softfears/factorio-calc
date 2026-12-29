package com.factorioplanner.trial;

import com.factorioplanner.blueprint.BlueprintExporter.Stock;
import com.factorioplanner.common.Lists;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.production.ProductionPlan;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/trials")
@Tag(name = "Próby w grze", description = "Blueprint zbudowany i uruchomiony w prawdziwym Factorio, w tle i w przyspieszeniu")
class TrialController {

    private static final int LONGEST_BLUEPRINT = 64_000_000;

    /**
     * @param text            blueprint of the whole factory, with everything else as the export gave it
     * @param copies          how many such blueprints the plan needs; one of them is tried
     * @param hasLaboratories whether laboratories stand in it
     */
    record TrialRequest(@NotNull @Valid ProductionPlan plan, @NotNull @Size(max = LONGEST_BLUEPRINT) @Pattern(regexp = "0[A-Za-z0-9+/]++={0,2}\\s*+") String text,
                        @NotNull @Size(max = 10_000) List<@NotNull Port> ports, @Size(max = 10_000) List<@NotNull Stock> stocks, @Min(1) int copies,
                        boolean hasLaboratories, @NotNull Supply supply) {

        TrialRequest {
            stocks = Lists.copyOrEmpty(stocks);
        }
    }

    private final TrialService service;

    TrialController(TrialService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Zaczyna próbę blueprintu w grze", description = "Próba trwa w tle; jej postęp i wynik podaje GET.")
    TrialStatus start(@Valid @RequestBody TrialRequest request) {
        return service.start(request);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Postęp próby, a po jej końcu wynik")
    TrialStatus get(@PathVariable UUID id) {
        return service.get(id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Przerywa próbę albo usuwa jej wynik")
    void stop(@PathVariable UUID id) {
        service.stop(id);
    }
}
