package com.factorioplanner.construction;

import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.logistics.LogisticsCalculator;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.power.NuclearRecycling;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Attaches real generators before the factory's common defence, flooring and electric network are built. */
final class PowerAttachment {
    private static final int GAP = 18;
    private final GameDataset dataset;
    private final ProductionPlan plan;
    private final Pole pole;
    private final Belt belt;

    PowerAttachment(GameDataset dataset, ProductionPlan plan, Pole pole) {
        this.dataset = dataset;
        this.plan = plan;
        this.pole = pole;
        this.belt = new LogisticsCalculator(dataset, plan.logistics()).defaultBelt();
    }

    CompactBuilder.Result attach(CompactBuilder.Result factory, int copies, List<String> warnings) {
        return attach(factory, copies, warnings, List.of(Area.around(factory.site().entities())));
    }

    CompactBuilder.Result attach(CompactBuilder.Result factory, int copies, List<String> warnings, List<Area> blocks) {
        var calculation = new ProductionCalculator(new DesignedPace()).calculate(dataset, plan);
        var demand = calculation.powerPlant();
        if (demand == null || demand.demandWatts() <= 0) {
            throw FactoryBuilder.invalid("Nie ma dodatniego zapotrzebowania na energię. Ustaw dodatkową moc elektrowni albo wyłącz jej dołączanie.");
        }

        var power = plan.power();
        double mw = demand.demandWatts() / 1e6 / copies;
        PlantBuilder plants = new PlantBuilder();
        List<PlantUnit> units = new ArrayList<>(plants.integratedUnits(dataset,
                new PlantOrder(dataset.id(), plan.planetId(), power.sourceId(), power.fuelItemId(), mw, belt.id(), null), pole, power.groupedReactors()));
        boolean nuclear = power.sourceId().equals("nuclear");
        var planet = dataset.planetOrHome(plan.planetId());
        boolean starter = nuclear && planet.solarPercent() > 0
                && (planet.powerSources().isEmpty() || planet.powerSources().contains("solar"))
                && PlantBuilder.poles("solar").contains(pole.id()) && dataset.findPowerSource("solar").isPresent();
        if (starter) {
            // Reserve independent power for the cold fuel-production chain and its inserters.
            double factoryMw = calculation.steps().stream().mapToDouble(s -> s.power().peakWithInserters()).sum() / 1e6 / copies;
            double starterMw = Math.max(2, Math.min(10, factoryMw * 0.35));
            units.addAll(plants.integratedUnits(dataset,
                    new PlantOrder(dataset.id(), plan.planetId(), "solar", null, starterMw, belt.id(), null), pole));
        }
        BuildingSite site = factory.site().copy();
        List<Area> areas = new ArrayList<>();
        Area original = Area.around(site.entities());
        areas.addAll(blocks);
        List<Port> open = new ArrayList<>(factory.ports());
        List<Port> plantPorts = new ArrayList<>();
        int nextY = original.y();
        for (PlantUnit unit : units) {
            Area a = Area.around(unit.site.entities());
            int dx = original.right() + GAP - a.x();
            int dy = nextY - a.y();
            areas.add(a.moved(dx, dy));
            site.addAll(unit.site, e -> e.moved(dx, dy));
            unit.ports.forEach(p -> plantPorts.add(p.moved(dx, dy)));
            nextY += a.height() + GAP;
        }
        open.addAll(plantPorts);
        PlantBelts router = new PlantBelts(site, areas, open);
        List<PlacedEntity> arms = new ArrayList<>();
        int wasteRouted = 0;
        int wasteStored = 0;
        for (String item : plantPorts.stream().map(Port::itemId).distinct().toList()) {
            if (dataset.item(item).isFluid()) continue; // water connections are routed after belts
            List<Port> needs = plantPorts.stream().filter(p -> p.isInput() && p.itemId().equals(item)).toList();
            List<Port> makes = factory.ports().stream().filter(p -> !p.isInput() && p.itemId().equals(item)).toList();
            if (!needs.isEmpty() && !makes.isEmpty()) {
                feed(needs, makes, router, open, warnings);
            } else if (!needs.isEmpty()) {
                Port raw = factory.ports().stream().filter(p -> p.isInput() && p.itemId().equals(item)).findFirst().orElse(null);
                List<Port> remaining = new ArrayList<>(needs);
                if (raw == null && remaining.size() > 1) raw = remaining.removeFirst();
                if (raw != null && !remaining.isEmpty()) {
                    double extra = remaining.stream().mapToDouble(Port::perSecond).sum();
                    PlantBelts.SharedInput shared = router.shareInput(raw, extra, belt);
                    if (shared != null) {
                        open.remove(raw);
                        open.add(shared.external());
                        open.add(shared.branch());
                        feed(remaining, List.of(shared.branch()), router, open, warnings);
                    } else {
                        warnings.add("Paliwo " + item + " ma oddzielne wejścia; wspólna taśma nie pomieści całego strumienia albo nie ma przy niej miejsca.");
                    }
                }
            }
            List<Port> waste = plantPorts.stream().filter(p -> !p.isInput() && p.itemId().equals(item)).toList();
            List<Port> recycling = new ArrayList<>(factory.ports().stream().filter(p -> p.isInput() && p.itemId().equals(item)).toList());
            while (!recycling.isEmpty() && recycling.size() < waste.size()) {
                Port target = recycling.getFirst();
                List<Port> branches = router.mergeInputs(target, belt);
                if (branches.isEmpty()) throw cannotConnect(item);
                recycling.remove(target);
                open.remove(target);
                recycling.addAll(branches);
                open.addAll(branches);
            }
            List<Port> orderedWaste = waste.size() > 2 ? waste.reversed() : waste;
            for (Port port : orderedWaste) {
                var candidates = recycling.stream().filter(open::contains);
                if (waste.size() > 2) candidates = candidates.sorted(Comparator.comparingInt(p ->
                        Math.abs(p.x() - port.x()) + Math.abs(p.y() - port.y())));
                Port consumer = candidates.filter(p -> router.connect(port, p, belt)).findFirst().orElse(null);
                if (consumer != null) {
                    open.remove(consumer);
                    open.remove(port);
                    wasteRouted++;
                } else {
                    if (recycling.stream().anyMatch(open::contains)) throw cannotConnect(item);
                    storeWaste(site, port, open, arms);
                    wasteStored++;
                }
            }
        }
        int buffered = 0;
        if (nuclear && wasteRouted > 0 && plan.targets().stream().noneMatch(t -> t.itemId().equals(NuclearRecycling.RECOVERED))) {
            for (Port output : List.copyOf(open)) {
                if (!output.isInput() && output.itemId().equals(NuclearRecycling.RECOVERED)
                        && bufferSurplus(site, output, open, arms)) buffered++;
            }
        }
        boolean usesWater = plantPorts.stream().anyMatch(p -> p.isInput() && p.itemId().equals("water"));
        PlantWater.Joined joined = !usesWater || dataset.content().gameVersion().startsWith("1.") ? null
                : PlantWater.join(site, areas, open, dataset.content().pipeline().undergroundDistance());
        BuildingSite complete = joined == null ? site : joined.site();
        List<Port> finalPorts = joined == null ? open : joined.ports();
        complete.reserve(finalPorts.stream().flatMap(p -> p.wayOut(3)).toList());
        if (!new PowerGrid(complete, pole).supply(arms) || !new PowerGrid(complete, pole).connect()) {
            throw FactoryBuilder.invalid("Nie udało się połączyć sieci elektrycznej fabryki i elektrowni. Wybierz słupy o większym zasięgu.");
        }
        complete.releaseReserved();
        if (usesWater) {
            long inlets = finalPorts.stream().filter(p -> p.isInput() && p.itemId().equals("water")).count();
            warnings.add(inlets == 1
                    ? "Instalacja wodna ma jedno wspólne wejście. Doprowadź do niego wodę z pompy przy zbiorniku; położenie brzegu zależy od mapy."
                    : "Instalacja wodna ma " + inlets + " oddzielne wejścia (wydajność lub brak bezkolizyjnej trasy). Doprowadź do nich wodę z pomp przy zbiorniku.");
        }
        if (power.sourceId().equals("nuclear")) {
            warnings.add(starter
                    ? "Panele słoneczne i akumulatory wspomagają rozruch zimnej elektrowni. Doprowadź surowce i wodę oraz poczekaj na produkcję paliwa."
                    : "Do rozruchu zimnej elektrowni potrzebne jest początkowe zasilanie podajników (dla tych słupów lub planety nie dołączono paneli).");
            if (!dataset.content().gameVersion().startsWith("1.")) {
                warnings.add("Podajniki reaktorów podają po jednym ogniwie, gdy temperatura jest niższa niż 800°C i reaktor nie zgłasza paliwa.");
            }
            if (wasteRouted > 0) {
                warnings.add("Zużyte ogniwa trafiają taśmami do przerobu. Odzyskany U-238 zasila produkcję ogniw, jeśli jest w fabryce.");
                warnings.add(buffered > 0
                        ? "Nadwyżka U-238 ma skrzynie buforowe i oznaczone wyjście. Po zapełnieniu buforów odbieraj nadwyżkę, aby nie zatrzymać przerobu."
                        : "Odbieraj nadwyżkę U-238 z oznaczonego wyjścia, aby nie zatrzymać przerobu.");
            }
            if (wasteStored > 0) {
                warnings.add("Nieprzetworzone ogniwa trafiają do skrzyń. Wygeneruj świeży schemat z recyklingiem albo okresowo je odbieraj.");
            }
        }
        warnings.add("Wbudowany test przepływu fabryki nie symuluje jeszcze produkcji energii i rozruchu elektrowni. Sprawdź pracę w grze.");
        return new CompactBuilder.Result(complete, List.copyOf(finalPorts), factory.stations(), factory.scarce());
    }

    private void feed(List<Port> needs, List<Port> makes, PlantBelts router, List<Port> open, List<String> warnings) {
        List<Port> available = new ArrayList<>(makes);
        double totalDemand = needs.stream().mapToDouble(Port::perSecond).sum();
        double totalSupply = makes.stream().mapToDouble(Port::perSecond).sum();
        if (totalDemand > totalSupply + 1e-6) {
            warnings.add("Elektrownia może zużyć " + needs.getFirst().itemId() + " szybciej niż wynika z planu. Sprawdź zapas paliwa i rozbuduj produkcję, jeśli ogniwa się kończą.");
        }
        // Each plant inlet gets a transport line; split a source if there are fewer sources than inlets.
        while (available.size() < needs.size()) {
            Port source = available.stream().max(Comparator.comparingDouble(Port::perSecond)).orElseThrow();
            List<Port> branches = router.split(source, belt);
            if (branches.isEmpty()) throw cannotConnect(source.itemId());
            available.remove(source);
            open.remove(source);
            available.addAll(branches);
            open.addAll(branches);
        }
        // Long, cross-module routes are the least flexible; establish them before nearby branches.
        List<Port> ordered = needs.size() > 2 ? needs.reversed() : needs;
        for (Port target : ordered) {
            var candidates = available.stream();
            if (needs.size() > 2) candidates = candidates.sorted(Comparator.comparingInt(p ->
                    Math.abs(p.x() - target.x()) + Math.abs(p.y() - target.y())));
            Port source = candidates.filter(p -> router.connect(p, target, belt)).findFirst().orElseThrow(() -> cannotConnect(target.itemId()));
            available.remove(source);
            open.remove(source);
            open.remove(target);
        }
    }

    /** A buffer takes the unused uranium off the output belt without removing the external outlet. */
    private boolean bufferSurplus(BuildingSite site, Port port, List<Port> open, List<PlacedEntity> arms) {
        Direction out = Direction.values()[port.edge().ordinal()];
        for (int distance = 1; distance <= 10; distance++) {
            Tile first = port.ahead(distance);
            Tile last = port.ahead(distance + 1);
            List<Tile> route = java.util.stream.IntStream.rangeClosed(1, distance + 1).mapToObj(port::ahead).toList();
            if (route.stream().anyMatch(t -> !site.isFree(t))
                    || open.stream().filter(p -> !p.equals(port)).anyMatch(p -> p.wayOut(3).anyMatch(route::contains))) break;
            for (int turn : new int[]{1, -1}) {
                Direction side = out.turned(turn);
                Tile arm = first.next(side);
                Tile chest = arm.next(side);
                List<Tile> used = List.of(arm, chest);
                if (used.stream().anyMatch(t -> !site.isFree(t))
                        || open.stream().filter(p -> !p.equals(port)).anyMatch(p -> p.wayOut(3).anyMatch(used::contains))) continue;
                route.forEach(t -> site.beltTile(belt, t, out));
                PlacedEntity inserter = PlacedEntity.small("fast-inserter", arm, side.opposite(), PlacedEntity.PLAIN);
                site.add(inserter);
                arms.add(inserter);
                site.add("steel-chest", chest, Direction.NORTH, PlacedEntity.PLAIN);
                open.remove(port);
                open.add(new Port(port.itemId(), false, port.perSecond(), last.x(), last.y(), port.edge()));
                return true;
            }
        }
        return false;
    }

    private void storeWaste(BuildingSite site, Port port, List<Port> open, List<PlacedEntity> arms) {
        if (!site.isFree(port.ahead(1)) || !site.isFree(port.ahead(2))
                || open.stream().filter(p -> !p.equals(port)).anyMatch(p -> p.wayOut(2).anyMatch(t -> t.equals(port.ahead(1)) || t.equals(port.ahead(2))))) {
            throw cannotConnect(port.itemId());
        }
        Direction direction = Direction.values()[port.edge().ordinal()].opposite();
        PlacedEntity arm = PlacedEntity.small("inserter", port.ahead(1), direction, PlacedEntity.PLAIN);
        site.add(arm);
        arms.add(arm);
        site.add("steel-chest", port.ahead(2), Direction.NORTH, PlacedEntity.PLAIN);
        open.remove(port);
    }

    private static InvalidRequestException cannotConnect(String item) {
        return FactoryBuilder.invalid("Nie znaleziono bezkolizyjnego połączenia elektrowni dla " + item
                + ". Zmień układ fabryki albo wyłącz dołączanie elektrowni.");
    }
}
