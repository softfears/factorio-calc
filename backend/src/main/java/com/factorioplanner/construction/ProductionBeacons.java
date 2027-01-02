package com.factorioplanner.construction;

import com.factorioplanner.construction.PlacedEntity.BeaconWork;
import com.factorioplanner.construction.PlacedEntity.LaboratoryWork;
import com.factorioplanner.construction.PlacedEntity.MachineWork;
import com.factorioplanner.construction.PlacedEntity.PoleKind;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.BeaconSelection;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Fills powered gaps without changing the speed or quality of unrelated production lines. */
final class ProductionBeacons {
    private final BuildingSite site;
    private final Pole pole;
    private final GameDataset dataset;
    private final Map<PlacedEntity, List<BeaconSelection>> remaining = new HashMap<>();
    private final Set<Tile> keepClear = new HashSet<>();

    ProductionBeacons(GameDataset dataset, BuildingSite site, Pole pole) {
        this.dataset = dataset;
        this.site = site;
        this.pole = pole;
    }

    List<BuildWarnings.Station> fit(List<BuildWarnings.Station> stations, List<ConstructedFactory.Port> ports) {
        if (stations.stream().noneMatch(s -> !s.hasBeacons() && !s.task().process().performance().setup().beacons().isEmpty())) {
            return stations;
        }
        List<PlacedEntity> machines = new ArrayList<>();
        for (PlacedEntity e : site.entities()) {
            if (!(e.details() instanceof MachineWork work) || work.setup().beacons() == null || work.setup().beacons().isEmpty()) continue;
            List<BeaconSelection> wanted = new ArrayList<>();
            for (BeaconSelection selection : work.setup().beacons()) {
                for (int i = 0; i < selection.count(); i++) wanted.add(selection);
            }
            machines.add(e);
            remaining.put(e, wanted);
        }
        ports.forEach(p -> p.wayOut(8).forEach(keepClear::add));
        site.rooms().forEach(room -> room.tiles().forEach(keepClear::add));
        for (PlacedEntity e : machines) {
            for (BeaconSelection selection : remaining.get(e).stream().distinct().toList()) {
                while (remaining.get(e).contains(selection)) {
                    if (!place(e, selection)) break;
                }
            }
        }
        Set<String> missing = machines.stream().filter(m -> !remaining.get(m).isEmpty())
                .map(m -> ((MachineWork) m.details()).recipeId()).collect(Collectors.toSet());
        Set<String> present = machines.stream().map(m -> ((MachineWork) m.details()).recipeId()).collect(Collectors.toSet());
        present.removeAll(missing);
        return stations.stream().map(s -> present.contains(s.task().process().recipe().id())
                ? new BuildWarnings.Station(s.task(), s.share(), true) : s).toList();
    }

    private boolean place(PlacedEntity target, BeaconSelection selection) {
        var beacon = dataset.beacon(selection.beaconId());
        int w = beacon.size().getFirst(), h = beacon.size().getLast();
        int reach = (int) Math.ceil(beacon.supplyDistance());
        for (int y = target.top() - h - reach + 1; y < target.top() + target.height() + reach; y++) {
            for (int x = target.left() - w - reach + 1; x < target.left() + target.width() + reach; x++) {
                if (!site.isFree(new Tile(x, y))) continue;
                Area area = new Area(x, y, w, h);
                if (area.tiles().anyMatch(t -> !site.isFree(t) || keepClear.contains(t))) continue;
                PlacedEntity entity = new PlacedEntity(beacon.id(), x, y, w, h, Direction.NORTH, new BeaconWork(selection));
                Set<PlacedEntity> affected = new HashSet<>();
                boolean powered = false;
                int radius = Math.max(reach, (int) Math.ceil(pole.supplyDistance()) + pole.size());
                for (int j = -radius; j < h + radius; j++) {
                    for (int i = -radius; i < w + radius; i++) {
                        PlacedEntity neighbour = site.at(new Tile(x + i, y + j)).orElse(null);
                        if (neighbour == null) continue;
                        if (neighbour.details() instanceof PoleKind && neighbour.name().equals(pole.id())
                                && pole.powers(new Tile(neighbour.left(), neighbour.top()), entity)) powered = true;
                        if (i >= -reach && i < w + reach && j >= -reach && j < h + reach
                                && (neighbour.details() instanceof MachineWork || neighbour.details() instanceof LaboratoryWork)) {
                            affected.add(neighbour);
                        }
                    }
                }
                if (!powered || !affected.contains(target)
                        || affected.stream().anyMatch(m -> !remaining.getOrDefault(m, List.of()).contains(selection))) continue;
                site.add(entity);
                affected.forEach(m -> remaining.get(m).remove(selection));
                return true;
            }
        }
        return false;
    }
}
