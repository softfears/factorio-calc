package com.factorioplanner.project.persistence;

import com.factorioplanner.common.ConflictException;
import com.factorioplanner.project.Project;
import com.factorioplanner.project.ProjectRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Maps between the domain model and the database. */
@Repository
class JpaProjectRepository implements ProjectRepository {

    private final ProjectJpaRepository jpa;

    JpaProjectRepository(ProjectJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public List<Project> findAll() {
        return jpa.findAllByOrderByUpdatedAtDesc().stream().map(JpaProjectRepository::toDomain).toList();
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
