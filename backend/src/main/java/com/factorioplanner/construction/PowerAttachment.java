package com.factorioplanner.construction;

import com.factorioplanner.calculation.CalculationResult;
import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.logistics.LogisticsCalculator;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.MachinePerformanceCalculator;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.power.PowerSource;
import com.factorioplanner.machine.EnergyType;
import com.factorioplanner.power.NuclearRecycling;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/** Attaches real generators before the factory's common defence, flooring and electric network are built. */
final class PowerAttachment {
    private static final int GAP = 18;
    private static final int COMPACT_OFFSET = 12 - GAP;
    private static final int STORAGE_REACH = 12;
    private static final int STORAGE_ATTEMPTS = 40;
    private static final int STORAGE_HOURS = 20;
    private static final int STEEL_CHEST_SLOTS = 48;
    private static final int MAX_SURPLUS_CHESTS = 16;
    private static final Set<String> ISOTOPES = Set.of(NuclearRecycling.RECOVERED, "uranium-235");
    private static final Set<String> FUEL_RECIPES = Set.of(NuclearRecycling.FUEL, "kovarex-enrichment-process");
    private final GameDataset dataset;
    private final ProductionPlan plan;
    private final Pole pole;
    private final Belt belt;
    private final boolean northIntake;
    /** The power demand does not change between placement attempts. */
    private final CalculationResult calculation;
    private final double otherWatts;

    PowerAttachment(GameDataset dataset, ProductionPlan plan, Pole pole) {
        this(dataset, plan, pole, false, 0);
    }

    PowerAttachment(GameDataset dataset, ProductionPlan plan, Pole pole, boolean northIntake, double otherWatts) {
        this.northIntake = northIntake;
        this.otherWatts = otherWatts;
        this.dataset = dataset;
        this.plan = plan;
        this.pole = pole;
        this.belt = new LogisticsCalculator(dataset, plan.logistics()).defaultBelt();
        this.calculation = new ProductionCalculator(new DesignedPace()).calculate(dataset, plan);
    }

    /** A recipe can be the default yet unnecessary if another process supplies enough of its product. */
    boolean needsRecipe(String recipe) {
        return calculation.steps().stream().anyMatch(step -> step.recipeId().equals(recipe) && step.craftsPerSecond() > 0);
    }

    CompactBuilder.Result attach(CompactBuilder.Result factory, int copies, List<String> warnings) {
        return attach(factory, copies, warnings, List.of(Area.around(factory.site().entities())));
    }

    CompactBuilder.Result attach(CompactBuilder.Result factory, int copies, List<String> warnings, List<Area> blocks) {
        int[][] offsets = northIntake
                ? new int[][]{{COMPACT_OFFSET, 0, 0}, {COMPACT_OFFSET, 0, 1}, {0, 0, 0}, {0, 0, 1}, {0, 10, 1}, {0, -10, 1},
                    {8, 0, 1}, {8, 18, 0}, {8, -18, 0}, {16, 0, 1}}
                : plan.power().sourceId().equals("nuclear")
                    ? new int[][]{{COMPACT_OFFSET, 0, 0}, {0, 0, 0}, {0, 10, 0}, {0, -10, 0}}
                    : new int[][]{{0, 0, 0}};
        InvalidRequestException failure = null;
        Placement fallback = null;
        for (int[] offset : offsets) {
            try {
                Placement option = attachAt(factory, copies, new ArrayList<>(), blocks, offset[0], offset[1], offset[2] == 1);
                // A connected plant can still leave the overflow at the fuel machinery.
                // Keep it only if no alignment can reach storage beside the reactors.
                if (option.localStorage()) return option.accept(warnings);
                if (fallback == null) fallback = option;
            } catch (InvalidRequestException failed) {
                failure = failed;
            }
        }
        if (fallback != null) return fallback.accept(warnings);
        throw failure;
    }

    private record Placement(CompactBuilder.Result result, List<String> warnings, boolean localStorage) {
        CompactBuilder.Result accept(List<String> destination) {
            destination.addAll(warnings);
            return result;
        }
    }

    /** Conservative working draw of the buildings actually placed, not the theoretical recipe counts. */
    static double placedWatts(GameDataset dataset, List<PlacedEntity> entities) {
        MachinePerformanceCalculator performance = new MachinePerformanceCalculator(dataset);
        return entities.stream().mapToDouble(entity -> placedWatts(dataset, performance, entity)).sum();
    }

    private static double placedWatts(GameDataset dataset, MachinePerformanceCalculator performance, PlacedEntity entity) {
        var machine = dataset.findMachine(entity.name()).orElse(null);
        if (machine != null && machine.energy().type() == EnergyType.ELECTRIC) {
            MachineSetup setup = switch (entity.details()) {
                case PlacedEntity.MachineWork work -> work.setup();
                case PlacedEntity.LaboratoryWork work -> work.setup();
                default -> null;
            };
            double multiplier = setup == null ? 1 : performance.consumption(new MachineSetup(
                    setup.machineId(), setup.qualityId(), setup.modules() == null ? List.of() : setup.modules(),
                    setup.beacons() == null ? List.of() : setup.beacons()));
            double active = machine.energy().activeWatts() * multiplier;
            if (entity.details() instanceof PlacedEntity.MachineWork work) {
                var recipe = dataset.findRecipe(work.recipeId()).orElse(null);
                if (recipe != null && recipe.powerWatts() != null) active = recipe.powerWatts();
            }
            return active + machine.energy().drainWatts();
        }
        var inserter = dataset.findInserter(entity.name()).orElse(null);
        if (inserter != null) return inserter.activeWatts() + inserter.drainWatts();
        var roboport = dataset.content().roboport();
        if (roboport != null && entity.name().equals(roboport.id())) return roboport.maximumWatts();
        if (entity.name().equals("decider-combinator") || entity.name().equals("arithmetic-combinator")) return 1_000;
        return dataset.findBeacon(entity.name()).map(b -> b.powerWatts()
                * (entity.details() instanceof PlacedEntity.BeaconWork work
                ? dataset.quality(work.selection().qualityId()).beaconPowerMultiplier() : 1)).orElse(0.0);
    }

    private Placement attachAt(CompactBuilder.Result factory, int copies, List<String> warnings,
                                           List<Area> blocks, int extraGap, int offsetY, boolean alternateRouting) {
        var demand = calculation.powerPlant();
        var power = plan.power();
        double watts = demand == null ? 0 : demand.demandWatts() / copies;
        if (power.coverFactory()) {
            double external = power.extraMegawatts() + plan.targets().stream()
                    .filter(t -> t.itemId().equals(PowerSource.ELECTRICITY)).mapToDouble(t -> t.perSecond()).sum();
            double actual = otherWatts + placedWatts(dataset, factory.site().entities());
            watts = Math.max(watts, actual + external * PowerSource.WATTS_PER_UNIT / copies);
        }
        if (watts <= 0) {
            throw FactoryBuilder.invalid("Nie ma dodatniego zapotrzebowania na energię. Ustaw dodatkową moc elektrowni albo wyłącz jej dołączanie.");
        }

        double mw = watts / PowerSource.WATTS_PER_UNIT;
        PlantBuilder plants = new PlantBuilder();
        List<PlantUnit> units = new ArrayList<>(plants.integratedUnits(dataset,
                new PlantOrder(dataset.id(), plan.planetId(), power.sourceId(), power.fuelItemId(), mw, belt.id(), null), pole, power.groupedReactors()));
        boolean nuclear = power.sourceId().equals("nuclear");
        double thermalWatts = units.stream().mapToDouble(u -> u.watts).sum();
        double stationWatts = units.stream().mapToDouble(u -> u.ownWatts).sum();
        var planet = dataset.planetOrHome(plan.planetId());
        boolean starter = nuclear && planet.solarPercent() > 0
                && (planet.powerSources().isEmpty() || planet.powerSources().contains("solar"))
                && PlantBuilder.poles("solar").contains(pole.id()) && dataset.findPowerSource("solar").isPresent();
        if (starter) {
            // Size the starter from the actual local fuel chain, including rounded-up
            // machinery, seed centrifuges, inserters, and beacons. Main production is
            // disconnected during a cold start (2.x); it is not a permanent solar load.
            double localWatts = startupWatts(dataset, factory.site().entities());
            double starterMw = Math.max(2, 1.15 * localWatts / 1e6 + 0.25);
            if (dataset.content().gameVersion().startsWith("1.")) {
                // Older blueprints have no protected intertie; retain the former minimum.
                double factoryMw = calculation.steps().stream().mapToDouble(s -> s.power().peakWithInserters()).sum() / 1e6 / copies;
                long seedMachines = factory.site().entities().stream()
                        .filter(e -> e.details() instanceof PlacedEntity.KovarexSeedSupply seed && !seed.rare()).count();
                double seedMw = seedMachines == 0 ? 0 : seedMachines * dataset.machine("centrifuge").energy().activeWatts() * 1.15 / 1e6;
                starterMw = Math.max(1.25 * placedWatts(dataset, factory.site().entities()) / 1e6 + 0.5,
                        Math.max(2, Math.min(10, factoryMw * 0.35)) + seedMw);
            }
            units.addAll(plants.integratedUnits(dataset,
                    new PlantOrder(dataset.id(), plan.planetId(), "solar", null, starterMw, belt.id(), null), pole));
        }
        BuildingSite site = factory.site().copy();
        List<Area> areas = new ArrayList<>();
        Area original = Area.around(site.entities());
        areas.addAll(blocks);
        List<Port> open = new ArrayList<>(factory.ports());
        List<Port> plantPorts = new ArrayList<>();
        boolean frontWater = nuclear && northIntake && !dataset.content().gameVersion().startsWith("1.");
        int waterColumns = frontWater ? ReactorWaterSupply.columns(units) : 0;
        int plantLeft = original.right() + GAP + waterColumns + extraGap;
        int nextY = original.y() + offsetY;
        for (PlantUnit unit : units) {
            Area a = Area.around(unit.site.entities());
            int dx = plantLeft - a.x();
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
            if (dataset.item(item).isFluid()) continue;
            List<Port> needs = plantPorts.stream().filter(p -> p.isInput() && p.itemId().equals(item)).toList();
            List<Port> makes = factory.ports().stream().filter(p -> !p.isInput() && p.itemId().equals(item)).toList();
            if (!needs.isEmpty() && !makes.isEmpty()) {
                feed(needs, makes, router, open, warnings, alternateRouting);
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
                        feed(remaining, List.of(shared.branch()), router, open, warnings, alternateRouting);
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
        boolean usesWater = plantPorts.stream().anyMatch(p -> p.isInput() && p.itemId().equals("water"));
        int pipeReach = dataset.content().pipeline().undergroundDistance();
        PlantWater.Joined joined = frontWater
                ? ReactorWaterSupply.build(site, plantPorts, open, plantLeft, original.right(), Math.min(original.y(), original.y() + offsetY), pipeReach)
                : !usesWater || dataset.content().gameVersion().startsWith("1.") ? null
                : PlantWater.join(site, areas, open, pipeReach);
        BuildingSite complete = joined == null ? site : joined.site();
        List<Port> finalPorts = joined == null ? open : new ArrayList<>(joined.ports());
        List<SurplusStore> stores = new ArrayList<>();
        if (nuclear) {
            // Water and essential fuel/return connections get priority over the waste storage.
            List<Area> protectedAreas = new ArrayList<>(areas);
            protectedAreas.addAll(router.undergroundAreas());
            PlantBelts storageRouter = new PlantBelts(complete, protectedAreas, finalPorts);
            for (Port output : List.copyOf(finalPorts)) {
                if (isIncidentalUranium(output, calculation)) {
                    stores.add(storeSurplus(complete, output, finalPorts, arms, storageRouter));
                }
            }
        }
        boolean localStorage = stores.stream().allMatch(SurplusStore::nearReactor);
        List<BufferCapacity> buffers = stores.stream().map(store -> expandSurplus(complete, store, finalPorts, arms)).toList();
        complete.reserve(finalPorts.stream().flatMap(p -> p.wayOut(3)).toList());
        if (!new PowerGrid(complete, pole).supply(arms) || !new PowerGrid(complete, pole).connect()) {
            throw FactoryBuilder.invalid("Nie udało się połączyć sieci elektrycznej fabryki i elektrowni. Wybierz słupy o większym zasięgu.");
        }
        complete.releaseReserved();
        if (nuclear && starter && !dataset.content().gameVersion().startsWith("1.")
                && plan.targets().stream().noneMatch(t -> t.itemId().equals("uranium-fuel-cell"))
                && complete.entities().stream().filter(e -> e.name().equals("nuclear-reactor")).count() >= 2) {
            ReactorStartup.protect(complete, pole, belt.id(), factory.ports(), warnings);
        }

        if (usesWater) {
            long inlets = finalPorts.stream().filter(p -> p.isInput() && p.itemId().equals("water")).count();
            warnings.add(frontWater
                    ? "Woda elektrowni jest doprowadzona od strony wejść surowców. Podłącz " + inlets + " oznaczone wejścia wody w bloku atomowym do pomp przy zbiorniku."
                    : inlets == 1
                    ? "Instalacja wodna ma jedno wspólne wejście. Doprowadź do niego wodę z pompy przy zbiorniku; położenie brzegu zależy od mapy."
                    : "Instalacja wodna ma " + inlets + " oddzielne wejścia (wydajność lub brak bezkolizyjnej trasy). Doprowadź do nich wodę z pomp przy zbiorniku.");
        }
        if (power.sourceId().equals("nuclear")) {
            long turbines = complete.entities().stream().filter(e -> e.name().equals("steam-turbine")).count();
            warnings.add("Przed podłączeniem pełnego obciążenia sprawdź, czy para dotarła do wszystkich turbin ("
                    + turbines + "). Odległe wymienniki nagrzewają się dłużej.");
            warnings.add(starter
                    ? "Panele słoneczne i akumulatory wspomagają rozruch zimnej elektrowni. Doprowadź surowce i wodę oraz poczekaj na produkcję paliwa."
                    : "Do rozruchu zimnej elektrowni potrzebne jest początkowe zasilanie podajników (dla tych słupów lub planety nie dołączono paneli).");
            if (!dataset.content().gameVersion().startsWith("1.")) {
                warnings.add("Podajniki reaktorów podają po jednym ogniwie, gdy temperatura jest niższa niż 800°C i reaktor nie zgłasza paliwa.");
            }
            if (wasteRouted > 0) {
                warnings.add("Zużyte ogniwa trafiają taśmami do przerobu. Odzyskany U-238 zasila produkcję ogniw, jeśli jest w fabryce.");
            }
            warnings.add("Moc cieplno-elektryczna zbudowanych modułów (bez paneli): %.2f MW brutto, %.2f MW po odjęciu podajników reaktorów; produkcja paliwa i fabryka zużywają dodatkową moc."
                    .formatted(thermalWatts / 1e6, (thermalWatts - stationWatts) / 1e6));
            if (!stores.isEmpty()) {
                warnings.add(localStorage
                        ? "Nadwyżki uranu trafiają do skrzyń przy reaktorach, bez zewnętrznego wyjścia. Opróżniaj je przed zapełnieniem."
                        : "Nadwyżki uranu trafiają do skrzyń w bloku atomowym, bez zewnętrznego wyjścia. Opróżniaj je przed zapełnieniem.");
                for (BufferCapacity buffer : buffers) {
                    warnings.add("Magazyn " + buffer.item() + " mieści " + buffer.items() + " szt. (liczba skrzyń "
                            + buffer.chests() + "). " + storageEstimate(buffer.items(), buffer.perSecond()));
                }
            }
            if (wasteStored > 0) {
                warnings.add("Nieprzetworzone ogniwa trafiają do skrzyń. Wygeneruj świeży schemat z recyklingiem albo okresowo je odbieraj.");
            }
        }
        warnings.add("Wbudowany test przepływu fabryki nie symuluje jeszcze produkcji energii i rozruchu elektrowni. Sprawdź pracę w grze.");
        return new Placement(new CompactBuilder.Result(complete, List.copyOf(finalPorts), factory.stations(), factory.scarce()),
                warnings, localStorage);
    }

    private void feed(List<Port> needs, List<Port> makes, PlantBelts router, List<Port> open, List<String> warnings, boolean alternateRouting) {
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
            if (needs.size() > 2 && !alternateRouting) candidates = candidates.sorted(Comparator.comparingInt(p ->
                    Math.abs(p.x() - target.x()) + Math.abs(p.y() - target.y())));
            Port source = candidates.filter(p -> router.connect(p, target, belt)).findFirst().orElseThrow(() -> cannotConnect(target.itemId()));
            available.remove(source);
            open.remove(source);
            open.remove(target);
        }
    }

    /** Only unrequested isotopes are waste: a material needed outside the power district retains its output. */
    private boolean isIncidentalUranium(Port port, CalculationResult calculation) {
        String item = port.itemId();
        if (port.isInput() || !ISOTOPES.contains(item)) return false;
        // A zero-rate Kovarex overflow is storage only, even when another line supplies an explicit goal.
        if (port.perSecond() <= 1e-9) return true;
        if (plan.targets().stream().anyMatch(t -> t.itemId().equals(item))) return false;
        return calculation.flows().stream().noneMatch(f -> item.equals(f.itemId()) && f.sourceRecipeId() != null
                && f.targetRecipeId() != null && !FUEL_RECIPES.contains(f.targetRecipeId()) && f.perSecond() > 1e-9);
    }

    private record SurplusStore(Tile chest, String item, double perSecond, boolean nearReactor) {}
    private record BufferCapacity(String item, int chests, long items, double perSecond) {}

    static String storageEstimate(long capacity, double perSecond) {
        if (perSecond <= 0) return "Plan nie przewiduje stałej nadwyżki. Sprawdzaj stan skrzyń po rozruchu.";
        double hours = capacity / perSecond / 3600;
        if (hours >= STORAGE_HOURS) {
            return "Przy planowanej nadwyżce wystarczy na co najmniej " + STORAGE_HOURS
                    + " h. Losowe nadwyżki mogą zapełnić skrzynie wcześniej.";
        }
        long minutes = (long) (hours * 60);
        String time = minutes == 0 ? "mniej niż minutę" : "około " + minutes + " min";
        return "Przy planowanej nadwyżce wystarczy na " + time + ". Zapewnij regularny odbiór.";
    }

    /** Before the first cell burns, no spent cells can enter the reprocessing centrifuges.
     * Their standby draw remains; every other electric load is still counted at its actual peak. */
    static double startupWatts(GameDataset dataset, List<PlacedEntity> entities) {
        var performance = new MachinePerformanceCalculator(dataset);
        return entities.stream().mapToDouble(e -> {
            if (e.details() instanceof PlacedEntity.MachineWork work && work.recipeId().equals(NuclearRecycling.REPROCESS)) {
                return dataset.machine(e.name()).energy().drainWatts();
            }
            return placedWatts(dataset, performance, e);
        }).sum();
    }

    /** Size a finite overflow reserve; a zero planned overflow can still receive stochastic coproducts. */
    static int surplusChests(String item, double rate, int stackSize) {
        long capacity = (long) STEEL_CHEST_SLOTS * Math.max(1, stackSize);
        double planned = Math.ceil(Math.max(0, rate) * STORAGE_HOURS * 3600 / capacity) + 1;
        return (int) Math.min(MAX_SURPLUS_CHESTS, Math.max(item.equals(NuclearRecycling.RECOVERED) ? 3 : 1, planned));
    }

    /** Add local chest-to-chest overflow capacity without rerouting or reserving any new external port.
     * The last chest fills first. If nearby service space is exhausted, retain the connected prefix and
     * disclose the actual capacity, rather than displacing pipelines or a reactor connection. */
    private BufferCapacity expandSurplus(BuildingSite site, SurplusStore store, List<Port> open, List<PlacedEntity> arms) {
        int stackSize = Math.max(1, dataset.item(store.item()).stackSize());
        int wanted = surplusChests(store.item(), store.perSecond(), stackSize);
        Tile end = store.chest();
        var steps = SurplusStorage.steps(end, wanted, STORAGE_REACH,
                tile -> available(site, null, open, List.of(tile)));
        for (Direction next : steps) {
            Tile armTile = end.next(next);
            end = armTile.next(next);
            PlacedEntity arm = PlacedEntity.small("fast-inserter", armTile, next.opposite(), PlacedEntity.PLAIN);
            site.add(arm);
            arms.add(arm);
            site.add("steel-chest", end, Direction.NORTH, PlacedEntity.PLAIN);
        }
        int chests = 1 + steps.size();
        long capacity = (long) chests * STEEL_CHEST_SLOTS * stackSize;
        return new BufferCapacity(store.item(), chests, capacity, store.perSecond());
    }

    /** A terminal belt, an inserter pointing into the chest, and the chest itself. */
    private record StorePosition(Tile chest, Direction travel, int reactorDistance) {
        Tile arm() { return chest.next(travel.opposite()); }
        Tile inlet() { return arm().next(travel.opposite()); }
        List<Tile> tiles() { return List.of(chest, arm(), inlet()); }
    }

    /** Put storage in the reactor's service area first. It is never a public port, even when it fills up. */
    private SurplusStore storeSurplus(BuildingSite site, Port source, List<Port> open, List<PlacedEntity> arms, PlantBelts router) {
        List<PlacedEntity> reactors = site.entities().stream().filter(e -> e.name().equals("nuclear-reactor")).toList();
        List<StorePosition> candidates = new ArrayList<>();
        Set<Tile> checked = new HashSet<>();
        for (PlacedEntity r : reactors) {
            for (int x = r.left() - STORAGE_REACH; x < r.left() + r.width() + STORAGE_REACH; x++) {
                for (int y = r.top() - STORAGE_REACH; y < r.top() + r.height() + STORAGE_REACH; y++) {
                    Tile chest = new Tile(x, y);
                    if (!checked.add(chest) || !site.isFree(chest)) continue;
                    int distance = reactors.stream().mapToInt(e -> distanceTo(chest, e)).min().orElseThrow();
                    if (distance < 2 || distance > STORAGE_REACH) continue;
                    for (Direction travel : Direction.values()) {
                        StorePosition pos = new StorePosition(chest, travel, distance);
                        if (available(site, source, open, pos.tiles())
                                && site.isFree(pos.inlet().next(travel.opposite()))
                                && labelPosition(site, source, open, pos) != null) candidates.add(pos);
                    }
                }
            }
        }
        candidates.sort(Comparator.comparingInt(StorePosition::reactorDistance)
                .thenComparingInt(p -> Math.abs(p.inlet().x() - source.x()) + Math.abs(p.inlet().y() - source.y())));
        // The closest tiles to the reactor often lie behind its heat and water
        // manifolds. Try a second, source-facing set of positions before giving
        // up and leaving surplus at the fuel machinery.
        Comparator<StorePosition> sourceDistance = Comparator.comparingInt(p ->
                Math.abs(p.inlet().x() - source.x()) + Math.abs(p.inlet().y() - source.y()));
        List<StorePosition> attempts = java.util.stream.Stream.concat(
                candidates.stream().limit(STORAGE_ATTEMPTS),
                candidates.stream().sorted(sourceDistance.thenComparingInt(StorePosition::reactorDistance))
                        .limit(STORAGE_ATTEMPTS)).distinct().toList();
        for (StorePosition pos : attempts) {
            Port inlet = new Port(source.itemId(), true, source.perSecond(), pos.inlet().x(), pos.inlet().y(),
                    ConstructedFactory.Edge.values()[pos.travel().opposite().ordinal()]);
            site.beltTile(belt, pos.inlet(), pos.travel());
            PlacedEntity beltEnd = site.at(pos.inlet()).orElseThrow();
            PlacedEntity arm = PlacedEntity.small("fast-inserter", pos.arm(), pos.travel().opposite(), PlacedEntity.PLAIN);
            PlacedEntity chest = PlacedEntity.small("steel-chest", pos.chest(), Direction.NORTH, PlacedEntity.PLAIN);
            Tile label = labelPosition(site, source, open, pos);
            if (label == null) {
                site.remove(beltEnd);
                continue;
            }
            site.add(arm);
            site.add(chest);
            PlacedEntity panel = panel(label, source.itemId());
            if (!dataset.content().gameVersion().startsWith("1.")) site.add(panel);
            if (router.connect(source, inlet, belt)) {
                arms.add(arm);
                open.remove(source);
                return new SurplusStore(pos.chest(), source.itemId(), source.perSecond(), true);
            }
            if (!dataset.content().gameVersion().startsWith("1.")) site.remove(panel);
            site.remove(chest);
            site.remove(arm);
            site.remove(beltEnd);
        }
        // If every service corridor is occupied, terminate the original overflow beside the fuel
        // machinery. Never extend the overflow through the main factory or its defence ring.
        Direction out = Direction.values()[source.edge().ordinal()];
        for (int distance = 1; distance <= 10; distance++) {
            Tile inlet = source.ahead(distance);
            List<Tile> route = java.util.stream.IntStream.rangeClosed(1, distance).mapToObj(source::ahead).toList();
            if (!available(site, source, open, route)) break;
            for (Direction travel : List.of(out, out.turned(1), out.turned(-1))) {
                Tile armTile = inlet.next(travel);
                Tile chest = armTile.next(travel);
                if (!available(site, source, open, List.of(armTile, chest))) continue;
                route.forEach(t -> site.beltTile(belt, t, out));
                PlacedEntity arm = PlacedEntity.small("fast-inserter", armTile, travel.opposite(), PlacedEntity.PLAIN);
                site.add(arm);
                arms.add(arm);
                site.add("steel-chest", chest, Direction.NORTH, PlacedEntity.PLAIN);
                open.remove(source);
                SurplusStore store = new SurplusStore(chest, source.itemId(), source.perSecond(), reactors.stream().anyMatch(e -> distanceTo(chest, e) <= STORAGE_REACH));
                if (!dataset.content().gameVersion().startsWith("1.")) labelStore(site, open, store);
                return store;
            }
        }
        throw cannotConnect(source.itemId());
    }

    private static int distanceTo(Tile tile, PlacedEntity e) {
        return Math.max(0, Math.max(e.left() - tile.x(), tile.x() - e.left() - e.width() + 1))
                + Math.max(0, Math.max(e.top() - tile.y(), tile.y() - e.top() - e.height() + 1));
    }

    private static boolean available(BuildingSite site, Port source, List<Port> open, List<Tile> tiles) {
        return tiles.stream().allMatch(site::isFree)
                && open.stream().filter(p -> !p.equals(source)).noneMatch(p -> p.wayOut(3).anyMatch(tiles::contains));
    }

    private static Tile labelPosition(BuildingSite site, Port source, List<Port> open, StorePosition position) {
        return Arrays.stream(Direction.values()).map(position.chest()::next)
                .filter(tile -> !position.tiles().contains(tile))
                .filter(tile -> available(site, source, open, List.of(tile))).findFirst().orElse(null);
    }

    private static PlacedEntity panel(Tile label, String item) {
        return PlacedEntity.small(PlacedEntity.SIGN, label, Direction.NORTH,
                new PlacedEntity.Sign(item, false, "Magazyn nadwyżki [item=" + item + "]"));
    }

    private static void labelStore(BuildingSite site, List<Port> open, SurplusStore store) {
        for (Direction direction : Direction.values()) {
            Tile label = store.chest().next(direction);
            if (site.isFree(label) && open.stream().noneMatch(p -> p.wayOut(3).anyMatch(label::equals))) {
                site.add(panel(label, store.item()));
                return;
            }
        }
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
