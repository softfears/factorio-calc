package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.ConstructedFactory.Wire;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** A single circuit-controlled intertie: solar and turbines power the local fuel cycle
 * even if the rest of the factory is drawing more than the cold plant can provide. */
final class NuclearStartupGrid {
    private final BuildingSite site;
    private final Pole pole;
    private final int boundary;

    NuclearStartupGrid(BuildingSite site, Pole pole) {
        this.site = site;
        this.pole = pole;
        this.boundary = site.nuclearPowerBoundary();
    }

    List<Wire> build(List<Port> ports, List<String> warnings) {
        site.reserveRooms();
        site.reserve(ports.stream().flatMap(p -> p.wayOut(3)).toList());
        // Keep both sides physically separate. Every pole, including late defence / robot
        // poles, is assigned to exactly one side of the district's service corridor.
        Predicate<PlacedEntity> factory = e -> e.centreX() < boundary;
        Predicate<PlacedEntity> nuclear = factory.negate();
        List<PlacedEntity> mainPoles = site.entities().stream().filter(this::isPole).filter(factory).toList();
        List<PlacedEntity> nuclearPoles = site.entities().stream().filter(this::isPole).filter(nuclear).toList();
        Area bounds = Area.around(site.entities());
        Station station = null;
        // Start near the common frontage; trying every row also handles different offsets
        // of the factory, cooling field and solar array.
        for (int y = bounds.y() + 2; y < bounds.bottom() - 3 && station == null; y++) {
            station = station(y, mainPoles, nuclearPoles);
        }
        if (station == null) {
            throw FactoryBuilder.invalid("Brak miejsca na automatyczny wyłącznik rozruchowy elektrowni. Zmień ułożenie fabryki lub słupy.");
        }
        station.entities().forEach(site::add);
        site.redWire(station.sensor(), false, station.latch(), false);
        site.redWire(station.latch(), true, station.latch(), false);
        if (distance(station.latch(), station.control()) <= 9) {
            site.redWire(station.latch(), true, station.control(), false);
        } else {
            site.redWire(station.latch(), true, station.fuel(), false);
            site.redWire(station.fuel(), false, station.control(), false);
        }
        PowerGrid mainGrid = new PowerGrid(site, pole, factory);
        PowerGrid fuelGrid = new PowerGrid(site, pole, nuclear);
        if (!mainGrid.connect() || !fuelGrid.connect()) {
            throw FactoryBuilder.invalid("Nie udało się rozdzielić sieci elektrycznej fabryki i bloku atomowego.");
        }
        site.releaseReserved();
        Station placed = station;
        if (site.entities().stream().filter(this::isPole).filter(factory).filter(p -> p.name().equals(pole.id()))
                .anyMatch(p -> pole.powers(new Tile(p.left(), p.top()), placed.sensor())
                        || pole.powers(new Tile(p.left(), p.top()), placed.latch()))) {
            throw FactoryBuilder.invalid("Słup fabryki zasila czujnik rozruchowy atomu. Zmień rodzaj słupów.");
        }
        List<PlacedEntity> entities = site.entities();
        int control = entities.indexOf(station.control());
        List<Wire> wires = new ArrayList<>(mainGrid.wires());
        wires.addAll(fuelGrid.wires());
        // 5 = left copper terminal, 6 = right copper terminal of a Factorio 2.x power switch.
        // No other copper edge crosses the boundary.
        wires.add(new Wire(entities.indexOf(station.main()), control, 5, 5));
        wires.add(new Wire(entities.indexOf(station.fuel()), control, 5, 6));
        warnings.add("Automatyczny wyłącznik chroni rozruch atomu: dołącza fabrykę przy 95% naładowania akumulatorów, odłącza ją przy 85%. Nie mostkuj obu sieci słupami.");
        return List.copyOf(wires);
    }

    private boolean isPole(PlacedEntity e) {
        return e.name().equals(pole.id()) || e.name().equals(PowerGrid.RELAY);
    }

    private Station station(int y, List<PlacedEntity> mainPoles, List<PlacedEntity> nuclearPoles) {
        PlacedEntity control = new PlacedEntity("power-switch", boundary - 1, y, 2, 2,
                Direction.NORTH, new PlacedEntity.StartupPowerSwitch());
        boolean wide = pole.supplyDistance() >= 6;
        PlacedEntity main = pole.at(new Tile(boundary - pole.size() - (wide ? 5 : 2), y));
        PlacedEntity fuel = pole.at(new Tile(boundary + (wide ? 4 : 2), y));
        PlacedEntity sensor = new PlacedEntity("accumulator", boundary + (wide ? 9 : 3), y + pole.size(), 2, 2,
                Direction.NORTH, new PlacedEntity.StartupAccumulator());
        PlacedEntity latch = new PlacedEntity("decider-combinator", boundary + (wide ? 9 : 4), y - 1, 2, 1,
                Direction.EAST, new PlacedEntity.StartupPowerLatch());
        Station station = new Station(control, main, fuel, sensor, latch);
        var tiles = station.entities().stream().flatMap(e -> e.tiles().stream()).toList();
        if (tiles.stream().distinct().count() != tiles.size() || !tiles.stream().allMatch(site::isFree)) return null;
        if (distance(main, control) > Math.min(9, pole.wireReach())
                || distance(fuel, control) > Math.min(9, pole.wireReach())) return null;
        // The sensor and the latch must be powered on the nuclear side, never by the main grid.
        if (!pole.powers(new Tile(fuel.left(), fuel.top()), sensor)
                || !pole.powers(new Tile(fuel.left(), fuel.top()), latch)) return null;
        if (java.util.stream.Stream.concat(mainPoles.stream(), java.util.stream.Stream.of(main))
                .filter(p -> p.name().equals(pole.id()))
                .anyMatch(p -> pole.powers(new Tile(p.left(), p.top()), sensor)
                        || pole.powers(new Tile(p.left(), p.top()), latch))) return null;
        // Prefer a station already within wire reach of each existing district.
        if (mainPoles.stream().noneMatch(p -> distance(p, main) <= pole.wireReach())
                || nuclearPoles.stream().noneMatch(p -> distance(p, fuel) <= pole.wireReach())) return null;
        return station;
    }

    private static double distance(PlacedEntity a, PlacedEntity b) {
        return Math.hypot(a.centreX() - b.centreX(), a.centreY() - b.centreY());
    }

    private record Station(PlacedEntity control, PlacedEntity main, PlacedEntity fuel,
                           PlacedEntity sensor, PlacedEntity latch) {
        List<PlacedEntity> entities() {
            return List.of(control, main, fuel, sensor, latch);
        }
    }
}
