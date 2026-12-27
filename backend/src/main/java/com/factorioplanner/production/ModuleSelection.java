package com.factorioplanner.production;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/** @param qualityId {@code null} means normal quality */
public record ModuleSelection(@NotBlank String moduleId, String qualityId, @Min(1) @Max(100) int count) {
}
