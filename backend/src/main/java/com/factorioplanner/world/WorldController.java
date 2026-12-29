package com.factorioplanner.world;

import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.world.WorldPlan.PlannedWorld;
import com.factorioplanner.world.WorldService.WorldMap;
import com.factorioplanner.world.WorldService.WorldStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/worlds")
@Tag(name = "Światy", description = "Ocena fabryki z zapisu gry")
class WorldController {

    private static final List<String> SERIES = List.of("2.1", "2.0", "1.1");

    private final WorldService service;
    private final WorldProperties properties;

    WorldController(WorldService service, WorldProperties properties) {
        this.service = service;
        this.properties = properties;
    }

    @GetMapping
    @Operation(summary = "Wgrane światy, od najnowszego, ze stanem odczytu")
    List<WorldStatus> list() {
        return service.list();
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Wgrywa zapis gry (.zip) albo plik z moda eksportującego (.json)",
            description = "Zapis jest odczytywany w tle; postęp widać na liście światów.")
    WorldStatus add(@RequestPart("file") MultipartFile file) throws IOException {
        if (file.isEmpty()) {
            throw new InvalidRequestException("Ten plik jest pusty.", List.of());
        }
        try (InputStream content = file.getInputStream()) {
            return service.add(file.getOriginalFilename() == null ? "" : file.getOriginalFilename(), content);
        }
    }

    @GetMapping("/{id}/review")
    @Operation(summary = "Ocena fabryki, przyczyny problemów i propozycje poprawek")
    WorldReview review(@PathVariable UUID id) {
        return service.review(id);
    }

    @GetMapping("/{id}/power")
    @Operation(summary = "Ile prądu potrzebuje fabryka na każdej planecie i ile może dać to, co już stoi")
    PowerNeed power(@PathVariable UUID id) {
        return service.power(id);
    }

    @GetMapping("/{id}/map")
    @Operation(summary = "Budynki do narysowania na mapie")
    WorldMap map(@PathVariable UUID id) {
        return service.map(id);
    }

    @GetMapping("/{id}/plan")
    @Operation(summary = "Fabryka ze świata jako plan i schemat", description = "Z layout=false zwraca same ustawienia: badania, taśmy i planetę.")
    PlannedWorld plan(@PathVariable UUID id, @RequestParam int surface, @RequestParam(defaultValue = "true") boolean layout) {
        return service.plan(id, surface, layout);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Usuwa świat z listy")
    void delete(@PathVariable UUID id) {
        service.delete(id);
    }

    @GetMapping("/export-mod")
    @Operation(summary = "Mod, który zapisuje stan fabryki z własnej gry", description = "Dla światów z modami, których serwer nie ma.")
    ResponseEntity<byte[]> mod(@RequestParam(defaultValue = "2.1") String series) {
        if (!SERIES.contains(series)) {
            throw new InvalidRequestException("Mod działa w wersjach gry: " + String.join(", ", SERIES) + ".", List.of());
        }
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/zip"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(ExportMod.zipName()).build().toString())
                .body(ExportMod.zip(series, properties.watchedMinutes()));
    }
}
