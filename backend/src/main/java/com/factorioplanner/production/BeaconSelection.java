package com.factorioplanner.production;

import com.factorioplanner.common.Lists;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * Beacons that reach every machine of a step.
 *
 * @param count    beacons in range of one machine
 * @param sharedBy how many machines one beacon serves; used only to count beacons and their power
 * @param modules  modules inside each beacon
 */
public record BeaconSelection(
        @NotBlank String beaconId,
        String qualityId,
        @Min(1) @Max(100) int count,
        @Min(1) @Max(100) Integer sharedBy,
        @NotNull List<@Valid ModuleSelection> modules) {

    public BeaconSelection {
        sharedBy = sharedBy == null ? 1 : sharedBy;
        modules = Lists.copyOrEmpty(modules);
    }

    /** Beacons to build for the given number of machines. */
    public int built(int machines) {
        return machines == 0 ? 0 : Math.max(count, (int) Math.ceil((double) machines * count / sharedBy));
    }
}
