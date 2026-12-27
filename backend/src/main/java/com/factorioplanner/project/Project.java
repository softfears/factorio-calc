package com.factorioplanner.project;

import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.production.ProductionPlan;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A saved factory: domain model, independent of how it is stored.
 *
 * @param layout  {@code null} until the user opens the factory planner
 * @param otherFactories factories on the other planets
 * @param version grows with every save; protects against overwriting newer changes
 */
public record Project(
        UUID id, String name, String description, ProductionPlan plan, FactoryLayout layout, List<PlanetFactory> otherFactories,
        ProjectSettings settings, long version, Instant createdAt, Instant updatedAt) {
}
