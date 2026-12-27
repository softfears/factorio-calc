package com.factorioplanner.project.api;

import com.factorioplanner.project.Project;
import com.factorioplanner.project.ProjectService;
import com.factorioplanner.project.api.ProjectDtos.CreateProjectRequest;
import com.factorioplanner.project.api.ProjectDtos.ProjectFile;
import com.factorioplanner.project.api.ProjectDtos.ProjectResponse;
import com.factorioplanner.project.api.ProjectDtos.ProjectSummary;
import com.factorioplanner.project.api.ProjectDtos.UpdateProjectRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects")
@Tag(name = "Projekty", description = "Zapisane fabryki")
class ProjectController {

    private final ProjectService service;

    ProjectController(ProjectService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Lista projektów, od ostatnio zmienionego")
    List<ProjectSummary> list() {
        return service.list().stream().map(ProjectSummary::of).toList();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Pełny projekt")
    ProjectResponse get(@PathVariable UUID id) {
        return ProjectResponse.of(service.get(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Nowy projekt")
    ProjectResponse create(@Valid @RequestBody CreateProjectRequest request) {
        return ProjectResponse.of(service.create(request.toDraft()));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Zapis zmian", description = "Zwraca 409, gdy projekt zmienił się od wczytania.")
    ProjectResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateProjectRequest request) {
        return ProjectResponse.of(service.update(id, request.version(), request.toDraft()));
    }

    @PostMapping("/{id}/duplicate")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Kopia projektu")
    ProjectResponse duplicate(@PathVariable UUID id) {
        return ProjectResponse.of(service.duplicate(id));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Usunięcie projektu")
    void delete(@PathVariable UUID id) {
        service.delete(id);
    }

    @GetMapping("/{id}/export")
    @Operation(summary = "Projekt jako plik JSON")
    ResponseEntity<ProjectFile> export(@PathVariable UUID id) {
        Project project = service.get(id);
        String fileName = project.name().replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_") + ".json";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(fileName, StandardCharsets.UTF_8).build().toString())
                .body(ProjectFile.of(project));
    }

    @PostMapping("/import")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Nowy projekt z pliku JSON")
    ProjectResponse importFile(@Valid @RequestBody ProjectFile file) {
        return ProjectResponse.of(service.create(file.toDraft()));
    }
}
