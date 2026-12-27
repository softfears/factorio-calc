package com.factorioplanner.project.api;

import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.ProductionTarget;
import com.factorioplanner.project.Project;
import com.factorioplanner.project.ProjectService.Draft;
import com.factorioplanner.project.ProjectSettings;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Shapes of projects in the REST API. */
final class ProjectDtos {

    private ProjectDtos() {
    }

    record ProjectSummary(
            UUID id, String name, String description, String datasetId, List<ProductionTarget> targets, Instant updatedAt) {

        static ProjectSummary of(Project p) {
            return new ProjectSummary(p.id(), p.name(), p.description(), p.plan().datasetId(), p.plan().targets(), p.updatedAt());
        }
    }

    record ProjectResponse(
            UUID id, String name, String description, ProductionPlan plan, FactoryLayout layout, ProjectSettings settings,
            long version, Instant createdAt, Instant updatedAt) {

        static ProjectResponse of(Project p) {
            return new ProjectResponse(p.id(), p.name(), p.description(), p.plan(), p.layout(), p.settings(), p.version(),
                    p.createdAt(), p.updatedAt());
        }
    }

    record CreateProjectRequest(
            @NotBlank @Size(max = 120) String name,
            @Size(max = 2000) String description,
            @NotNull @Valid ProductionPlan plan,
            @Valid FactoryLayout layout,
            ProjectSettings settings) {

        Draft toDraft() {
            return new Draft(name, description, plan, layout, settings);
        }
    }

    record UpdateProjectRequest(
            @NotNull Long version,
            @NotBlank @Size(max = 120) String name,
            @Size(max = 2000) String description,
            @NotNull @Valid ProductionPlan plan,
            @Valid FactoryLayout layout,
            ProjectSettings settings) {

        Draft toDraft() {
            return new Draft(name, description, plan, layout, settings);
        }
    }

    /**
     * File exchanged between users and installations. It has no ids or dates of the source database.
     *
     * @param formatVersion raised when the meaning of the file changes
     */
    record ProjectFile(
            @NotNull @Min(1) @Max(CURRENT_FORMAT) Integer formatVersion,
            @NotBlank @Size(max = 120) String name,
            @Size(max = 2000) String description,
            @NotNull @Valid ProductionPlan plan,
            @Valid FactoryLayout layout,
            ProjectSettings settings) {

        static final int CURRENT_FORMAT = 1;

        static ProjectFile of(Project p) {
            return new ProjectFile(CURRENT_FORMAT, p.name(), p.description(), p.plan(), p.layout(), p.settings());
        }

        Draft toDraft() {
            return new Draft(name, description, plan, layout, settings);
        }
    }
}
