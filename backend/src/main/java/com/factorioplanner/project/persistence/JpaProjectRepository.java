package com.factorioplanner.project.persistence;

import com.factorioplanner.common.ConflictException;
import com.factorioplanner.production.ProductionTarget;
import com.factorioplanner.project.Project;
import com.factorioplanner.project.ProjectRepository;
import com.factorioplanner.project.ProjectSummary;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Maps between the domain model and the database. */
@Repository
class JpaProjectRepository implements ProjectRepository {

    private final ProjectJpaRepository jpa;
    private final ObjectMapper json;

    JpaProjectRepository(ProjectJpaRepository jpa, ObjectMapper json) {
        this.jpa = jpa;
        this.json = json;
    }

    @Override
    public List<ProjectSummary> summaries() {
        return jpa.summaries().stream().map(r -> new ProjectSummary(r.getId(), r.getName(), r.getDescription(), r.getDatasetId(),
                targets(r.getTargets()), r.getUpdatedAt())).toList();
    }

    private List<ProductionTarget> targets(String text) {
        try {
            return json.readValue(text, new TypeReference<>() {
            });
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("The database has targets that cannot be read", e);
        }
    }

    @Override
    public Optional<Project> find(UUID id) {
        return jpa.findById(id).map(JpaProjectRepository::toDomain);
    }

    @Override
    public Project save(Project project) {
        ProjectEntity entity = jpa.findById(project.id()).orElseGet(() -> {
            ProjectEntity created = new ProjectEntity(project.id());
            created.createdAt = project.createdAt();
            return created;
        });
        if (entity.version != null && entity.version != project.version()) {
            throw new ConflictException("Stale version of project " + project.id());
        }
        entity.name = project.name();
        entity.description = project.description();
        entity.datasetId = project.plan().datasetId();
        entity.plan = project.plan();
        entity.layout = project.layout();
        entity.otherFactories = project.otherFactories();
        entity.settings = project.settings();
        entity.updatedAt = project.updatedAt();
        return toDomain(jpa.saveAndFlush(entity));
    }

    @Override
    public void delete(UUID id) {
        jpa.deleteById(id);
    }

    private static Project toDomain(ProjectEntity e) {
        return new Project(e.id, e.name, e.description, e.plan, e.layout, e.otherFactories, e.settings, e.version, e.createdAt, e.updatedAt);
    }
}
