package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.SparePart;
import com.factorioplanner.construction.PlacedEntity.BeaconWork;
import com.factorioplanner.construction.PlacedEntity.ChestOrder;
import com.factorioplanner.construction.PlacedEntity.LaboratoryWork;
import com.factorioplanner.construction.PlacedEntity.MachineWork;
import com.factorioplanner.construction.PlacedEntity.PoleKind;
import com.factorioplanner.defence.Defence;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.BeaconSelection;
import com.factorioplanner.production.MachineSetup;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/** What robots need in stock to replace destroyed buildings and to repair damaged ones. */
final class SpareParts {

    static final String REPAIR_PACK = "repair-pack";
    private static final int REPAIR_PACKS_PER_ROBOPORT = 10;
    private static final int FEWEST_REPAIR_PACKS = 50;
    /** One in so many buildings waits in the store, but at least a few of each kind. Of belts and the like, a single bite takes several. */
    private static final int BUILDINGS_PER_SPARE = 50;
    static final int FEWEST_SPARES = 2;
    static final int FEWEST_SMALL_SPARES = 20;
    /** Turrets take the first filling of their chests into themselves. */
    private static final int AMMO_FILLINGS = 2;

    private final GameDataset dataset;
    private final BuildingSite site;

    SpareParts(GameDataset dataset, BuildingSite site) {
        this.dataset = dataset;
        this.site = site;
    }

    private record Kind(String itemId, String qualityId) {
    }

    /** Robots replace a building only with the same one, quality and modules included. Ammunition fills the chests of the turrets. */
    List<SparePart> list(int roboports) {
        Map<Kind, Integer> built = new LinkedHashMap<>();
        Set<String> small = new HashSet<>();
        for (PlacedEntity entity : site.entities()) {
            MachineSetup setup = switch (entity.details()) {
                case MachineWork work -> work.setup();
                case LaboratoryWork work -> work.setup();
                case BeaconWork(BeaconSelection beacon) -> new MachineSetup(null, beacon.qualityId(), beacon.modules(), null);
                default -> null;
            };
            String quality = entity.details() instanceof PoleKind(String qualityId) ? qualityId : setup == null ? null : setup.qualityId();
            built.merge(new Kind(entity.name(), quality), 1, Integer::sum);
            if (entity.width() * entity.height() == 1) {
                small.add(entity.name());
            }
            if (setup != null) {
                setup.modules().forEach(m -> built.merge(new Kind(m.moduleId(), m.qualityId()), m.count(), Integer::sum));
            }
        }
        List<SparePart> parts = new ArrayList<>();
        parts.add(new SparePart(REPAIR_PACK, null, Math.max(FEWEST_REPAIR_PACKS, REPAIR_PACKS_PER_ROBOPORT * roboports)));
        built.entrySet().stream().filter(e -> dataset.findItem(e.getKey().itemId()).isPresent())
                .map(e -> new SparePart(e.getKey().itemId(), e.getKey().qualityId(),
                        Math.min(e.getValue(), Math.max(small.contains(e.getKey().itemId()) ? FEWEST_SMALL_SPARES : FEWEST_SPARES, Math.ceilDiv(e.getValue(), BUILDINGS_PER_SPARE)))))
                .sorted(Comparator.comparingInt(SparePart::count).reversed().thenComparing(SparePart::itemId)).forEach(parts::add);
        Set<String> ammunition = dataset.content().defences().stream().map(Defence::ammoId).filter(Objects::nonNull).collect(Collectors.toSet());
        site.entities().stream().map(PlacedEntity::details).filter(ChestOrder.class::isInstance).flatMap(o -> ((ChestOrder) o).items().entrySet().stream())
                .filter(o -> ammunition.contains(o.getKey())).collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, Integer::sum, LinkedHashMap::new))
                .forEach((ammo, count) -> parts.add(new SparePart(ammo, null, AMMO_FILLINGS * count)));
        return parts;
    }
}
