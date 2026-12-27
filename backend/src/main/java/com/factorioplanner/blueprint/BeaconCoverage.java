package com.factorioplanner.blueprint;

import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.machine.Beacon;
import com.factorioplanner.production.BeaconSelection;
import com.factorioplanner.production.ModuleSelection;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Finds which beacons of a blueprint reach which machines. */
final class BeaconCoverage {

    private record Kind(String beaconId, String qualityId, List<ModuleSelection> modules) {
    }

    private record Placed(Blueprint.Entity entity, Kind kind) {
    }

    private final GameDataset dataset;
    private final List<Placed> beacons = new ArrayList<>();
    private final Map<Kind, Integer> machinesPerBeacon = new HashMap<>();

    BeaconCoverage(GameDataset dataset, EquipmentReader equipment, List<Blueprint.Entity> entities) {
        this.dataset = dataset;
        for (Blueprint.Entity entity : entities) {
            if (dataset.findBeacon(entity.name()).isPresent()) {
                List<ModuleSelection> modules = equipment.modules(entity);
                if (!modules.isEmpty()) {
                    beacons.add(new Placed(entity, new Kind(entity.name(), equipment.quality(entity.qualityId()), modules)));
                }
            }
        }
        List<Blueprint.Entity> machines = entities.stream().filter(e -> dataset.findMachine(e.name()).isPresent()).toList();
        Map<Kind, Integer> placed = new HashMap<>();
        Map<Kind, Integer> links = new HashMap<>();
        for (Placed beacon : beacons) {
            placed.merge(beacon.kind(), 1, Integer::sum);
            links.merge(beacon.kind(), (int) machines.stream().filter(m -> reaches(beacon, m)).count(), Integer::sum);
        }
        placed.forEach((kind, count) -> machinesPerBeacon.put(kind,
                Math.clamp(Math.round((double) links.get(kind) / count), 1, 100)));
    }

    List<BeaconSelection> reaching(Blueprint.Entity machine) {
        Map<Kind, Integer> counts = new LinkedHashMap<>();
        beacons.stream().filter(b -> reaches(b, machine)).forEach(b -> counts.merge(b.kind(), 1, Integer::sum));
        return counts.entrySet().stream().map(e -> new BeaconSelection(e.getKey().beaconId(), e.getKey().qualityId(),
                e.getValue(), machinesPerBeacon.get(e.getKey()), e.getKey().modules())).toList();
    }

    /** The supply area only has to touch the inside of the machine. */
    private boolean reaches(Placed placed, Blueprint.Entity machine) {
        Beacon beacon = dataset.beacon(placed.entity().name());
        List<Integer> size = EntityFootprints.of(machine, dataset);
        double x = beacon.size().get(0) / 2.0 + beacon.supplyDistance() + size.get(0) / 2.0;
        double y = beacon.size().get(1) / 2.0 + beacon.supplyDistance() + size.get(1) / 2.0;
        return Math.abs(placed.entity().x() - machine.x()) < x && Math.abs(placed.entity().y() - machine.y()) < y;
    }
}
