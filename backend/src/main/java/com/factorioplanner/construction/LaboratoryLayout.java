package com.factorioplanner.construction;

import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.machine.Beacon;
import com.factorioplanner.production.BeaconPattern;
import com.factorioplanner.production.BeaconSelection;
import com.factorioplanner.production.LaboratoryScheme;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Laboratories with their belts, inserters and beacons on a site of their own. The belts enter at the top from the west. */
abstract class LaboratoryLayout {

    /** The same beacons for all laboratories. */
    record Beacons(Beacon kind, BeaconSelection selection, BeaconPattern pattern) {

        int size() {
            return kind.size().getFirst();
        }

        boolean reach(int beaconAt, int laboratoryAt, int laboratorySize) {
            return BeaconPattern.reaches(beaconAt, laboratoryAt, laboratorySize, kind);
        }
    }

    protected final Laboratories laboratories;
    protected final InserterChooser inserters;
    protected final Pole pole;
    /** {@code null} without them. */
    protected final Beacons beacons;
    protected final BuildingSite site = new BuildingSite();
    /** Buildings on that site that need electricity. */
    private final List<PlacedEntity> consumers = new ArrayList<>();
    protected final List<BuildWarnings.Station> stations = new ArrayList<>();

    protected LaboratoryLayout(Laboratories laboratories, InserterChooser inserters, Pole pole, Beacons beacons) {
        this.laboratories = laboratories;
        this.inserters = inserters;
        this.pole = pole;
        this.beacons = beacons;
    }

    /**
     * @param width tiles that the block should not exceed
     * @param room  0 for the usual arrangement, more to leave places free for poles that found none
     */
    static LaboratoryLayout create(GameDataset dataset, Laboratories laboratories, InserterChooser inserters, Pole pole, int width, int room) {
        LaboratoryScheme scheme = laboratories.scheme();
        Beacons beacons = scheme.hasBeacons() ? beacons(dataset, laboratories) : null;
        if (scheme == LaboratoryScheme.BEACON_RING && beacons != null) {
            return new LaboratoryRing(laboratories, inserters, pole, beacons, width, room);
        }
        return new LaboratoryRows(laboratories, inserters, pole, beacons, width);
    }

    private static Beacons beacons(GameDataset dataset, Laboratories laboratories) {
        RowTask example = laboratories.tasks().getFirst();
        List<BeaconSelection> chosen = example.process().performance().setup().beacons();
        if (laboratories.tasks().stream().anyMatch(t -> !t.machine().size().equals(example.machine().size())
                || !t.process().performance().setup().beacons().equals(chosen))) {
            throw new InvalidRequestException("W schemacie z beaconami wszystkie laboratoria muszą być tego samego rodzaju i mieć te same beacony. "
                    + "Wyrównaj ich wyposażenie albo wybierz schemat bez beaconów.", List.of());
        }
        if (chosen.isEmpty()) {
            return null;
        }
        Beacon kind = dataset.beacon(chosen.getFirst().beaconId());
        return new Beacons(kind, chosen.getFirst(), BeaconPattern.of(laboratories.scheme(), example.machine(), kind, dataset));
    }

    /** The largest useful {@code room}. */
    static int mostRoom(Laboratories laboratories) {
        return laboratories.scheme() == LaboratoryScheme.BEACON_RING ? laboratories.lines().size() : 0;
    }

    abstract int width();

    abstract int height();

    /** @param order lines as they enter, from the top one */
    abstract void build(List<PackLine> order);

    BuildingSite site() {
        return site;
    }

    List<PlacedEntity> consumers() {
        return consumers;
    }

    List<BuildWarnings.Station> stations() {
        return stations;
    }

    protected void addConsumer(PlacedEntity entity) {
        site.add(entity);
        consumers.add(entity);
    }

    protected void addLaboratory(RowTask task, int x, int y) {
        addConsumer(new PlacedEntity(task.machine().id(), x, y, task.width(), task.height(), Direction.NORTH,
                new PlacedEntity.LaboratoryWork(task.process().performance().setup())));
    }

    protected void addBeacon(int x, int y) {
        addConsumer(new PlacedEntity(beacons.kind().id(), x, y, beacons.size(), beacons.size(), Direction.NORTH,
                new PlacedEntity.BeaconWork(beacons.selection())));
    }

    /** A belt through the given corners that dives wherever the ground is taken. */
    protected void layBelt(Belt belt, List<Tile> corners, Predicate<Tile> isTaken) {
        for (int i = 0; i + 1 < corners.size(); i++) {
            Tile end = corners.get(i + 1);
            if (corners.get(i).equals(end)) {
                continue;
            }
            Direction direction = corners.get(i).towards(end);
            for (Tile tile = corners.get(i); !tile.equals(end); tile = tile.next(direction)) {
                Tile next = tile.next(direction);
                if (!isTaken.test(next)) {
                    site.beltTile(belt, tile, direction);
                    continue;
                }
                while (isTaken.test(next)) {
                    next = next.next(direction);
                }
                site.undergroundBelt(belt, tile, next);
                if (next.equals(end)) {
                    if (i + 2 == corners.size()) {
                        return;
                    }
                    throw new IllegalStateException("A belt cannot turn where it comes up at " + end);
                }
                tile = next;
            }
            if (i + 2 == corners.size()) {
                site.beltTile(belt, end, direction);
            }
        }
    }

    protected static double rate(RowTask task, PackLine line) {
        return task.fullRate(line.west(), false) + (line.east() == null ? 0 : task.fullRate(line.east(), false));
    }
}
