package com.factorioplanner.project;

import com.factorioplanner.production.ProductionTarget;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A project on the list, without its drawings, which take most of its space.
 *
 * @param targets of the factories on all planets
 */
public record ProjectSummary(UUID id, String name, String description, String datasetId, List<ProductionTarget> targets, Instant updatedAt) {
}
