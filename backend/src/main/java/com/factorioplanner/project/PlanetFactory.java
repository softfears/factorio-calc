package com.factorioplanner.project;

import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.production.ProductionPlan;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/** A factory of the project on another planet than the open one. The planet is in the plan. */
public record PlanetFactory(@NotNull @Valid ProductionPlan plan, @Valid FactoryLayout layout) {
}
