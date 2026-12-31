package com.factorioplanner.construction;

import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.DesignedPlant.Supply;
import com.factorioplanner.construction.FactoryBuilder.PoleChoice;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.item.Item;
import com.factorioplanner.planet.Planet;
import com.factorioplanner.power.ElectricPole;
import com.factorioplanner.power.PowerSource;
import com.factorioplanner.recipe.RecipeKind;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * Lays out a power plant of the asked size. It consists of equal units, and a very large one also of equal blueprints
 * that are pasted several times.
 */
public final class PlantBuilder {

    /** Planets where every building needs heating, or where there is no ground to build on. */
    private static final List<String> NOT_ON = List.of("aquilo", "shattered-planet");
    private static final int MOST_BUILDINGS = 15_000;
    /** Units one below another; a pipeline in the game reaches 320 tiles. */
    private static final int LONGEST_COLUMN = 300;
    private static final String FIELD_POLE = "substation";
    private static final String ROW_POLE = "medium-electric-pole";
    private static final String SMALL_POLE = "small-electric-pole";

    /** Whether there is a layout for this source on this planet, and not only numbers. */
    public static boolean canBuild(Planet planet) {
        return !NOT_ON.contains(planet.id());
    }

    /** Kinds of poles that fit between the buildings of this source, the best one first. */
    public static List<String> poles(String sourceId) {
        return isField(sourceId) ? List.of(FIELD_POLE, ROW_POLE) : List.of(ROW_POLE, SMALL_POLE);
    }

    /** Whether the plant gets its fuel from a belt; chests feed the others. */
    public static boolean usesBelt(String sourceId) {
        return sourceId.equals("steam") || sourceId.equals("heating-tower");
    }

    private static boolean isField(String sourceId) {
        return sourceId.equals("solar") || sourceId.startsWith("lightning");
    }

    public DesignedPlant build(GameDataset dataset, PlantOrder order) {
        Planet planet = dataset.planetOrHome(order.planetId());
        PowerSource source = dataset.findPowerSource(order.sourceId()).filter(s -> planet.powerSources().isEmpty() || planet.powerSources().contains(s.id()))
                .orElseThrow(() -> invalid("Ta elektrownia nie działa na planecie " + planet.name() + "."));
        if (!canBuild(planet)) {
            throw invalid("Na planecie " + planet.name() + " program nie układa elektrowni do wklejenia.");
        }
        Pole pole = pole(dataset, order);
        PlantData data = new PlantData(dataset, planet, source, fuel(dataset, planet, source, order.fuelItemId()),
                order.beltId() == null ? dataset.content().belts().getFirst()
                        : dataset.findBelt(order.beltId()).orElseThrow(() -> invalid("Ten zestaw danych nie ma wybranej taśmy.")));
        PlantKind kind = kind(data, pole);

        double watts = order.megawatts() * PowerSource.WATTS_PER_UNIT;
        int units = (int) Math.max(kind.leastUnits(), Math.ceil(watts / kind.mostWatts() - 1e-6));
        PlantUnit unit = kind.unit(Math.min(kind.mostWatts(), watts / units));
        if (!kind.hasPoles() && !unit.addPoles(pole, kind.sharesWater() ? waterColumn(unit) : List.of())) {
            throw invalid("Wybrane słupy nie dosięgają wszystkich budynków tej elektrowni. Wybierz słupy o większym zasięgu.");
        }
        unit.site.releaseReserved();
        int copies = (int) Math.ceil(units / (double) mostUnits(kind, unit));
        int together = (int) Math.ceil(units / (double) copies);
        ConstructedFactory factory = assemble(dataset, kind, unit, together, copies, pole);
        int all = together * copies;
        return new DesignedPlant(factory, all * (unit.watts - unit.ownWatts), all * unit.ownWatts, supplies(unit, all), kind.startsAlone());
    }

    /** Units for a factory, with fuel and used fuel on belts instead of manually filled chests. */
    List<PlantUnit> integratedUnits(GameDataset dataset, PlantOrder order, Pole pole) {
        return integratedUnits(dataset, order, pole, true);
    }

    List<PlantUnit> integratedUnits(GameDataset dataset, PlantOrder order, Pole pole, boolean grouped) {
        Planet planet = dataset.planetOrHome(order.planetId());
        PowerSource source = dataset.findPowerSource(order.sourceId())
                .filter(s -> planet.powerSources().isEmpty() || planet.powerSources().contains(s.id()))
                .orElseThrow(() -> invalid("Ta elektrownia nie działa na wybranej planecie."));
        if (!canBuild(planet) || !poles(source.id()).contains(pole.id()) || source.id().equals("fusion")) {
            throw invalid("Nie można połączyć tej elektrowni z fabryką przy wybranych słupach lub na tej planecie. Wybierz średnie słupy lub wyłącz dołączanie elektrowni.");
        }
        PlantData data = new PlantData(dataset, planet, source, fuel(dataset, planet, source, order.fuelItemId()),
                order.beltId() == null ? dataset.content().belts().getFirst() : dataset.findBelt(order.beltId()).orElseThrow());
        PlantKind kind = source.id().equals("nuclear") ? new HeatPlant(data, true, true, grouped) : kind(data, pole);
        double watts = order.megawatts() * PowerSource.WATTS_PER_UNIT;
        int count = (int) Math.max(kind.leastUnits(), Math.ceil(watts / kind.mostWatts() - 1e-6));
        PlantUnit unit = kind.unit(Math.min(kind.mostWatts(), watts / count));
        if (!kind.hasPoles() && !unit.addPoles(pole, List.of())) {
            throw invalid("Wybrane słupy nie dosięgają budynków elektrowni.");
        }
        unit.site.releaseReserved();
        if (!unit.chests.isEmpty() || (long) count * unit.site.entities().size() > MOST_BUILDINGS) {
            throw invalid("Elektrownia jest za duża albo wymaga ręcznego uzupełniania paliwa. Podziel plan lub wybierz osobną elektrownię.");
        }
        return java.util.Collections.nCopies(count, unit);
    }

    private static int mostUnits(PlantKind kind, PlantUnit unit) {
        int byBuildings = Math.max(1, MOST_BUILDINGS / unit.site.entities().size());
        return kind.isField() ? byBuildings : Math.min(byBuildings, Math.max(1, LONGEST_COLUMN / (Area.around(unit.site.entities()).height() + 1)));
    }

    private static PlantKind kind(PlantData data, Pole pole) {
        return switch (data.source().id()) {
            case "steam" -> new SteamPlant(data);
            case "nuclear" -> new HeatPlant(data, true);
            case "heating-tower" -> new HeatPlant(data, false);
            case "acid-steam" -> new AcidPlant(data);
            case "fusion" -> new FusionPlant(data);
            case "solar" -> new FieldPlant(data, RecipeKind.SOLAR, pole);
            case "lightning-collector", "lightning-rod" -> new FieldPlant(data, RecipeKind.LIGHTNING, pole);
            default -> throw invalid("Program nie umie jeszcze ułożyć elektrowni „" + data.source().name() + "”.");
        };
    }

    private static ConstructedFactory assemble(GameDataset dataset, PlantKind kind, PlantUnit unit, int count, int copies, Pole pole) {
        Area area = Area.around(unit.site.entities());
        int columns = kind.isField() ? (int) Math.ceil(Math.sqrt(count * (double) area.height() / area.width())) : 1;
        int across = kind.pitch() > 0 ? Math.max(kind.pitch(), area.width()) : area.width();
        int down = kind.pitch() > 0 ? Math.max(kind.pitch(), area.height()) : area.height() + Math.max(1, pole.size());
        BuildingSite site = new BuildingSite();
        List<Port> ports = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            int x = i % columns * across;
            int y = i / columns * down;
            unit.site.entities().forEach(e -> site.add(e.moved(x, y)));
            unit.ports.forEach(p -> ports.add(p.moved(x, y)));
        }
        if (kind.sharesWater() && count > 1) {
            joinWater(site, ports);
        }
        ports.forEach(p -> site.reserve(IntStream.rangeClosed(1, 3).mapToObj(p::ahead).filter(site::isFree).toList()));
        PowerGrid grid = new PowerGrid(site, pole);
        if (!grid.connect()) {
            throw invalid("Wybrane słupy nie łączą całej elektrowni w jedną sieć. Wybierz słupy o większym zasięgu.");
        }
        site.releaseReserved();
        return Signs.add(dataset, new ConstructedFactory(List.copyOf(site.entities()), grid.wires(), ports, List.of(), List.of(), copies, null, null, null, List.of()));
    }

    /** Where {@link #joinWater} puts pipes. */
    private static List<Tile> waterColumn(PlantUnit unit) {
        Area area = Area.around(unit.site.entities());
        int x = unit.ports.stream().filter(p -> p.itemId().equals("water")).findFirst().orElseThrow().x();
        return IntStream.rangeClosed(area.y() - 1, area.bottom()).mapToObj(y -> new Tile(x, y)).filter(unit.site::isFree).toList();
    }

    /** One pipe along the left edge of all units, with one place where the player connects water. */
    private static void joinWater(BuildingSite site, List<Port> ports) {
        List<Port> water = ports.stream().filter(p -> p.itemId().equals("water")).toList();
        Port first = water.getFirst();
        for (int y = first.y(); y <= water.getLast().y(); y++) {
            Tile tile = new Tile(first.x(), y);
            if (site.isFree(tile)) {
                site.pipe(tile);
            }
        }
        ports.removeAll(water);
        ports.add(new Port(first.itemId(), true, water.stream().mapToDouble(Port::perSecond).sum(), first.x(), first.y(), first.edge()));
    }

    private static List<Supply> supplies(PlantUnit unit, int count) {
        Map<String, Double> sum = new LinkedHashMap<>();
        unit.ports.forEach(p -> sum.merge(p.itemId(), p.perSecond() * count, Double::sum));
        unit.chests.forEach((item, perSecond) -> sum.merge(item, perSecond * count, Double::sum));
        return sum.entrySet().stream().map(e -> new Supply(e.getKey(), e.getValue())).toList();
    }

    private static Item fuel(GameDataset dataset, Planet planet, PowerSource source, String chosen) {
        String category = source.fuelCategory();
        if (category == null) {
            return null;
        }
        String id = chosen != null ? chosen : planet.fuels().getOrDefault(category, dataset.content().defaults().fuels().get(category));
        return dataset.findItem(id).filter(i -> i.fuel() != null && i.fuel().categories().contains(category))
                .orElseThrow(() -> invalid("Tym nie da się palić w tej elektrowni. Wybierz inne paliwo."));
    }

    private static Pole pole(GameDataset dataset, PlantOrder order) {
        PoleChoice choice = order.poles() == null ? PoleChoice.DEFAULT : order.poles();
        List<String> fitting = poles(order.sourceId());
        String id = choice.poleId() == null ? fitting.getFirst() : choice.poleId();
        ElectricPole pole = dataset.content().electricPoles().stream().filter(p -> p.id().equals(id) && fitting.contains(id)).findFirst()
                .orElseThrow(() -> invalid("Wybrane słupy nie mieszczą się w tej elektrowni."));
        return Pole.create(pole, dataset.findQuality(choice.qualityId()).orElseThrow(() -> invalid("Ten zestaw danych nie ma wybranej jakości słupów.")));
    }

    private static InvalidRequestException invalid(String message) {
        return new InvalidRequestException(message, List.of());
    }
}
