package com.factorioplanner.gamedata;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.List;

@RestController
@RequestMapping("/api/v1/datasets")
@Tag(name = "Dane gry", description = "Wersje gry i ich zawartość")
class DatasetController {

    private final DatasetRegistry registry;

    DatasetController(DatasetRegistry registry) {
        this.registry = registry;
    }

    @GetMapping
    @Operation(summary = "Lista dostępnych wersji gry")
    List<DatasetSummary> list() {
        return registry.all().stream().map(d -> DatasetSummary.of(d.content())).toList();
    }

    @GetMapping("/{datasetId}")
    @Operation(summary = "Pełny zestaw danych jednej wersji")
    DatasetContent get(@PathVariable String datasetId) {
        return registry.get(datasetId).content();
    }

    @GetMapping("/{datasetId}/icons")
    @Operation(summary = "Arkusz ikon (WebP)")
    ResponseEntity<Resource> icons(@PathVariable String datasetId) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("image/webp"))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(1))).body(registry.icons(datasetId));
    }
}
