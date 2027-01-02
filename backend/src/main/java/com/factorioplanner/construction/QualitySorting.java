package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.PlacedEntity.SplitterPriority;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.machine.Quality;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Peels off higher qualities into individual buffers, keeping normal items on the original line. */
final class QualitySorting {
    private final GameDataset dataset;
    private final Pole pole;

    QualitySorting(GameDataset dataset, Pole pole) {
        this.dataset = dataset;
        this.pole = pole;
    }

    /** A two-tile section of a line. The caller continues the straight belt one tile beyond it. */
    void branch(BuildingSite site, Belt belt, Tile start, Direction along, int side, String item, Quality quality,
                List<PlacedEntity> consumers) {
        Direction out = along.turned(side);
        Tile other = start.next(out);
        site.prioritySplitter(belt, start, other, along,
                new SplitterPriority(null, side == 1 ? "right" : "left", item, quality.id()));
        site.beltTile(belt, start.next(along), along);
        Tile exit = other.next(along);
        site.beltTile(belt, exit, out);
        PlacedEntity arm = PlacedEntity.small("bulk-inserter", exit.next(out), out.opposite(), PlacedEntity.PLAIN);
        site.add(arm);
        consumers.add(arm);
        site.add("passive-provider-chest", exit.next(out).next(out), Direction.NORTH, PlacedEntity.PLAIN);
    }

    CompactBuilder.Result attach(CompactBuilder.Result factory, List<String> warnings) {
        Set<String> products = factory.stations().stream().map(BuildWarnings.Station::task)
                .filter(t -> t.process().performance().qualityChance() > 0)
                .flatMap(t -> t.outputs().keySet().stream()).collect(Collectors.toSet());
        if (products.isEmpty()) return factory;
        int connected = 0;
        CompactBuilder.Result current = factory;
        for (Port port : factory.ports()) {
            if (port.isInput() || !products.contains(port.itemId())) continue;
            for (int side : new int[]{1, -1}) {
                CompactBuilder.Result attempt = extend(current, port, side);
                if (attempt != null) {
                    current = attempt;
                    connected++;
                    break;
                }
            }
        }
        if (connected > 0) warnings.add("Sortowanie jakości na wyjściach: " + connected
                + ". Odbieraj wyższe poziomy ze skrzyń pasywnych dostawców. Pełne skrzynie mogą zatrzymać linię.");
        return current;
    }

    private CompactBuilder.Result extend(CompactBuilder.Result factory, Port port, int side) {
        var original = factory.site();
        var end = original.at(port.ahead(0)).orElseThrow();
        Direction along = Direction.values()[port.edge().ordinal()];
        Belt belt = dataset.content().belts().stream().filter(b -> b.id().equals(end.name())).findFirst().orElse(null);
        if (belt == null || end.direction() != along) return null;
        List<Quality> tiers = dataset.content().qualities().stream().filter(q -> q.level() > 0).toList();
        if (tiers.isEmpty()) return null;
        Set<Tile> clear = factory.ports().stream().filter(p -> !p.equals(port)).flatMap(p -> p.wayOut(4)).collect(Collectors.toSet());
        Tile start = port.ahead(1);
        for (int i = 0; i <= 2 * tiers.size(); i++) {
            Tile t = port.ahead(i + 1);
            for (int j = 0; j < 4; j++, t = t.next(along.turned(side))) {
                if (!original.isFree(t) || clear.contains(t)) return null;
            }
        }
        BuildingSite site = original.copy();
        List<PlacedEntity> consumers = new ArrayList<>();
        for (Quality tier : tiers) {
            branch(site, belt, start, along, side, port.itemId(), tier, consumers);
            start = start.next(along).next(along);
        }
        site.beltTile(belt, start, along);
        var ports = new ArrayList<>(factory.ports());
        ports.set(ports.indexOf(port), new Port(port.itemId(), false, port.perSecond(), start.x(), start.y(), port.edge()));
        if (!power(site, ports, consumers)) return null;
        return new CompactBuilder.Result(site, List.copyOf(ports), factory.stations(), factory.scarce());
    }

    boolean power(BuildingSite site, List<Port> ports, List<PlacedEntity> consumers) {
        site.reserve(ports.stream().flatMap(p -> p.wayOut(3)).toList());
        site.reserveRooms();
        PowerGrid grid = new PowerGrid(site, pole);
        boolean supplied = grid.supply(consumers) && grid.connect();
        site.releaseReserved();
        return supplied;
    }
}
