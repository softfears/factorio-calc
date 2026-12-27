package com.factorioplanner.project.persistence;

import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.project.PlanetFactory;
import com.factorioplanner.project.ProjectSettings;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Plan, layout and settings are documents: they are always read and written whole and grow with the
 * application, so they live in JSONB columns instead of dozens of tables.
 */
@Entity
@Table(name = "project")
class ProjectEntity {

    @Id
    UUID id;

    /** {@code null} marks a new entity for Spring Data. */
    @Version
    Long version;

    @Column(nullable = false)
    String name;

    @Column(nullable = false)
    String description;

    /** Copied out of the plan for filtering. */
    @Column(name = "dataset_id", nullable = false)
    String datasetId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    ProductionPlan plan;

    @JdbcTypeCode(SqlTypes.JSON)
    FactoryLayout layout;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "other_factories", nullable = false)
    List<PlanetFactory> otherFactories;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    ProjectSettings settings;

    @Column(name = "created_at", nullable = false, updatable = false)
    Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    Instant updatedAt;

    protected ProjectEntity() {
    }

    ProjectEntity(UUID id) {
        this.id = id;
    }
}
