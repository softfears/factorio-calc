package com.factorioplanner.production;

import com.factorioplanner.common.Lists;
import jakarta.validation.Valid;

import java.util.List;

/**
 * How a machine is equipped. Used both as the default for a machine type and for a single recipe.
 *
 * @param machineId {@code null} means the machine chosen for the recipe's category
 * @param modules   {@code null} means "not set here", an empty list means "no modules"
 * @param beacons   as with modules
 */
public record MachineSetup(
        String machineId,
        String qualityId,
        List<@Valid ModuleSelection> modules,
        List<@Valid BeaconSelection> beacons) {

    public static final MachineSetup EMPTY = new MachineSetup(null, null, null, null);

    public MachineSetup {
        modules = Lists.copyOrNull(modules);
        beacons = Lists.copyOrNull(beacons);
    }
}
