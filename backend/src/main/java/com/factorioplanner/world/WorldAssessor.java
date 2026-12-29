package com.factorioplanner.world;

import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.machine.Machine;
import com.factorioplanner.planet.Planet;
import com.factorioplanner.recipe.Recipe;
import com.factorioplanner.world.ShortageTracer.Cause;
import com.factorioplanner.world.ShortageTracer.Effects;
import com.factorioplanner.world.SurfaceState.Worker;
import com.factorioplanner.world.WorldCensus.Fault;
import com.factorioplanner.world.WorldCensus.Place;
import com.factorioplanner.world.WorldReview.Count;
import com.factorioplanner.world.WorldReview.Finding;
import com.factorioplanner.world.WorldReview.FindingKind;
import com.factorioplanner.world.WorldReview.Group;
import com.factorioplanner.world.WorldReview.ItemFlow;
import com.factorioplanner.world.WorldReview.Mark;
import com.factorioplanner.world.WorldReview.OreField;
import com.factorioplanner.world.WorldReview.Power;
import com.factorioplanner.world.WorldReview.Severity;
import com.factorioplanner.world.WorldReview.Share;
import com.factorioplanner.world.WorldReview.Step;
import com.factorioplanner.world.WorldReview.Subject;
import com.factorioplanner.world.WorldReview.SurfaceReview;
import com.factorioplanner.world.WorldReview.Upgrade;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/** Judges a factory by what its machines did: gives marks, finds the causes of trouble and says what to build. */
public final class WorldAssessor {

    /** Without electricity nothing else can be judged, so it goes first. */
    private static final Set<FindingKind> POWER = Set.of(FindingKind.NO_POWER, FindingKind.LOW_POWER, FindingKind.GENERATORS_STARVED);
    private static final int PLACES = 40;
    private static final double LONG_ENOUGH_HOURS = 10;
    private static final double SHORT_HOURS = 2;
    private static final double NEAR_LIMIT = 0.85;
    /** A solar panel gives this part of its power on average on Nauvis, day and night together. */
    private static final double SOLAR_AVERAGE = 0.7;
    /** One hopeless mark must not hide the others. */
    private static final double LOWEST_MARK = 0.05;
    /** Machines without electricity are supplied perfectly, because they use nothing. That must not save the score. */
    private static final int POWER_LIMIT = 2;
    private static final int MANY = 10;
    private static final double MOSTLY = 0.5;
    private static final double ALWAYS = 0.8;
    /** Written by the export mod, the game has no such state. */
    private static final String NO_MODULES = "no_modules";

    public WorldReview assess(GameDataset dataset, WorldCensus census, List<String> missingMods) {
        List<SurfaceReview> surfaces = IntStream.range(0, census.surfaces().size())
                .mapToObj(i -> new SurfaceAssessment(dataset, census, i).review())
                .sorted(Comparator.comparingInt(SurfaceReview::machines).reversed()).toList();
        double machines = surfaces.stream().filter(s -> s.score() != null).mapToInt(SurfaceReview::machines).sum();
        Integer score = machines == 0 ? null : (int) Math.round(surfaces.stream().filter(s -> s.score() != null)
                .mapToDouble(s -> s.score() * s.machines()).sum() / machines);
        return new WorldReview(dataset.id(), census.gameVersion(), missingMods, census.playedSeconds() / 3600, census.seconds() / 60, score,
                surfaces, census.research().current(), census.research().progress(), census.trains().count());
    }

    private static final class SurfaceAssessment {

        private final GameDataset dataset;
        private final WorldCensus census;
        private final SurfaceState state;
        private final Set<String> unlocked;
        private final List<Finding> findings = new ArrayList<>();
        private final List<OreField> ores;
        private final Power power;
        private final ResearchBalance research;

        SurfaceAssessment(GameDataset dataset, WorldCensus census, int index) {
            this.dataset = dataset;
            this.census = census;
            this.state = new SurfaceState(census, index);
            this.unlocked = new HashSet<>(census.research().recipes());
            this.ores = OreFields.find(state, census.seconds() / 3600);
            this.power = power();
            this.research = ResearchBalance.of(state);
        }

        SurfaceReview review() {
            findShortages();
            findPowerTrouble();
            findStoppedMachines();
            findOreTrouble();
            findFaults();
            findEmptySlots();
            findEmptyBeacons();
            findings.sort(Comparator.comparing(Finding::severity).thenComparing(f -> !POWER.contains(f.kind())).thenComparing(f -> !f.stopsScience())
                    .thenComparing(Comparator.comparingDouble((Finding f) -> f.lost() == null ? 0 : f.lost()).reversed()));
            List<Mark> marks = marks();
            double weights = marks.stream().mapToInt(Mark::weight).sum();
            // A geometric mean: a factory without power is not half good because its ore will last.
            double mean = 100 * Math.exp(marks.stream()
                    .mapToDouble(m -> m.weight() * Math.log(Math.max(LOWEST_MARK, m.value() / 100.0))).sum() / weights);
            int limit = marks.stream().filter(m -> m.subject() == Subject.POWER).mapToInt(m -> POWER_LIMIT * m.value()).findFirst().orElse(100);
            Integer score = marks.isEmpty() ? null : (int) Math.round(Math.min(limit, mean));
            WorldCensus.Surface surface = state.surface;
            return new SurfaceReview(state.index, surface.name(), planetId(), surface.platform(), score, marks, List.copyOf(findings), groups(),
                    items(), power, ores, researchPerMinute(), state.workers.size(), surface.ghosts());
        }

        private String planetId() {
            String place = state.surface.platform() ? "space-platform" : state.surface.planet() == null ? state.surface.name() : state.surface.planet();
            return dataset.content().planets().stream().filter(p -> place.equals(p.surface())).map(Planet::id).findFirst().orElse(null);
        }

        // Shortages

        private void findShortages() {
            Map<Cause, Effects> causes = new ShortageTracer(state, this::isFluid).trace();
            Map<Cause, Effects> undelivered = new LinkedHashMap<>();
            causes.forEach((cause, effects) -> {
                if (cause.kind() == FindingKind.NOT_PRODUCED) {
                    undelivered.put(cause, effects);
                } else if (cause.kind() != FindingKind.TOO_FEW_MACHINES || !research.isTooFast() || !research.supplied().containsKey(cause.item())) {
                    findings.add(shortage(cause, effects));
                }
            });
            joinUndelivered();
            if (research.isTooFast()) {
                findings.add(tooFastLaboratories());
            }
            if (!undelivered.isEmpty()) {
                findings.add(notProduced(undelivered));
            }
        }

        private Finding tooFastLaboratories() {
            List<Worker> labs = research.laboratories().workers();
            int spare = labs.size() - (int) Math.ceil(labs.size() * research.enough() - 1e-6);
            List<String> packs = research.supplied().entrySet().stream().sorted(Map.Entry.comparingByValue()).map(Map.Entry::getKey).toList();
            return new Finding(FindingKind.LABS_TOO_FAST, Severity.INFO, packs, null, null, null, labs.size(), (double) spare, state.capacity(packs.getFirst()),
                    false, List.of(), List.of(), List.of(), null, null, null, null, places(labs, w -> true).stream().limit(PLACES).toList());
        }

        private boolean isFluid(String name) {
            return dataset.findItem(name).map(i -> !i.isSolid()).orElse(false);
        }

        /** Several items that fail to reach the same machines are one broken connection. */
        private void joinUndelivered() {
            Map<List<Place>, Finding> joined = new LinkedHashMap<>();
            findings.stream().filter(f -> f.kind() == FindingKind.NOT_DELIVERED).forEach(f -> joined.merge(f.places(), f, (a, b) -> new Finding(
                    a.kind(), a.severity().compareTo(b.severity()) <= 0 ? a.severity() : b.severity(), Stream.concat(a.items().stream(), b.items().stream()).toList(),
                    null, null, null, a.count(), Math.max(a.lost(), b.lost()), a.perMinute(), a.stopsScience() || b.stopsScience(),
                    Stream.concat(a.affected().stream(), b.affected().stream()).distinct().toList(), List.of(), List.of(), null, null, null, null, a.places())));
            findings.removeIf(f -> f.kind() == FindingKind.NOT_DELIVERED);
            findings.addAll(joined.values());
        }

        private Severity severity(double lost, boolean stopsScience) {
            return stopsScience || lost >= Math.max(3, 0.03 * state.workers.size()) ? Severity.CRITICAL : Severity.WARNING;
        }

        private Finding shortage(Cause cause, Effects effects) {
            String item = cause.item();
            double need = state.need(item);
            // Nobody waits for what these machines make, so it is only a flaw.
            boolean isHarmless = need <= 0 && !effects.stopsScience;
            double missing = need > 0 ? need : state.shortage(item);
            // More than the other packs reach would only move the shortage to the next one.
            if (research.supplied().containsKey(item) && research.lag(item) > 0) {
                missing = Math.min(missing, research.lag(item));
            }
            List<Worker> makers = state.producers(item).stream().flatMap(g -> g.workers().stream()).toList();
            List<Step> steps = List.of();
            List<String> spare = List.of();
            Upgrade upgrade = null;
            String recipeId = null;
            List<Place> places;
            if (cause.kind() == FindingKind.TOO_FEW_MACHINES) {
                Expansion expansion = new Expansion(state).more(item, missing);
                steps = expansion.steps();
                spare = expansion.spare();
                recipeId = steps.isEmpty() ? null : steps.getFirst().recipeId();
                upgrade = steps.isEmpty() ? null : upgrade(recipeId, item, missing);
                places = places(makers, w -> true);
            } else if (cause.kind() == FindingKind.NOT_DELIVERED) {
                // The interesting end is where the items do not arrive.
                places = places(waitingFor(item), w -> true);
            } else {
                places = places(makers, w -> w.time().working() < MOSTLY);
            }
            return new Finding(cause.kind(), isHarmless ? Severity.INFO : severity(effects.lost, effects.stopsScience), List.of(item), recipeId, null, null, places.size(), effects.lost, missing,
                    effects.stopsScience, List.copyOf(effects.recipes), steps, spare, upgrade, null, null, null, places.stream().limit(PLACES).toList());
        }

        private List<Worker> waitingFor(String item) {
            return state.consumers(item).stream().flatMap(g -> g.workers().stream()).filter(w -> w.time().losesToShortage() && w.misses(item) >= 0.1).toList();
        }

        private Finding notProduced(Map<Cause, Effects> causes) {
            Effects all = new Effects();
            causes.values().forEach(e -> {
                all.stopsScience |= e.stopsScience;
                all.recipes.addAll(e.recipes);
            });
            List<String> items = causes.entrySet().stream().sorted(Comparator.comparingDouble((Map.Entry<Cause, Effects> e) -> e.getValue().lost).reversed())
                    .map(e -> e.getKey().item()).toList();
            Set<Worker> waiting = new LinkedHashSet<>();
            items.forEach(i -> waiting.addAll(waitingFor(i)));
            // One machine may miss several items at once and still stands only once.
            all.lost = waiting.stream().mapToDouble(w -> w.time().starved()).sum();
            return new Finding(FindingKind.NOT_PRODUCED, severity(all.lost, all.stopsScience), items, null, null, null, waiting.size(), all.lost,
                    state.shortage(items.getFirst()), all.stopsScience, List.copyOf(all.recipes), List.of(), List.of(), null, null, null, null,
                    places(List.copyOf(waiting), w -> true).stream().limit(PLACES).toList());
        }

        /** The slowest unlocked machine that is faster than the present one and covers the shortage without new places. */
        private Upgrade upgrade(String recipeId, String item, double missing) {
            Recipe recipe = dataset.findRecipe(recipeId).orElse(null);
            SurfaceState.Group group = state.producers(item).stream().filter(g -> g.recipeId().equals(recipeId)).findFirst().orElse(null);
            Machine present = group == null ? null : dataset.findMachine(group.typical().seen().name()).orElse(null);
            if (recipe == null || present == null) {
                return null;
            }
            List<Worker> old = group.workers().stream().filter(w -> w.seen().name().equals(present.id())).toList();
            double each = old.stream().mapToDouble(w -> w.makes(item)).average().orElse(0);
            return dataset.machinesFor(recipe).stream()
                    .filter(m -> m.speed() > present.speed() && unlocked.contains(m.id()))
                    .sorted(Comparator.comparingDouble(Machine::speed))
                    .map(m -> new Upgrade(m.id(), (int) Math.ceil(missing / (each * (m.speed() / present.speed() - 1)) - 1e-6)))
                    .filter(u -> each > 0 && u.count() <= old.size()).findFirst().orElse(null);
        }

        // Electricity

        private Power power() {
            double used = 0;
            double capacity = 0;
            double joules = 0;
            double charge = 0;
            int networks = 0;
            Map<String, Integer> sources = new HashMap<>();
            for (WorldCensus.Network network : census.networks()) {
                if (network.surface() != state.index) {
                    continue;
                }
                // The buffers of accumulators are not use: what goes in comes out later.
                used += network.used().entrySet().stream().filter(e -> !isAccumulator(network, e.getKey())).mapToDouble(Map.Entry::getValue).sum()
                        / Math.max(1, census.seconds());
                charge += network.charge();
                networks++;
                for (Map.Entry<String, WorldCensus.Capacity> source : network.capacity().entrySet()) {
                    joules += source.getValue().joules();
                    capacity += source.getValue().watts() * (source.getValue().type().equals("solar-panel") ? SOLAR_AVERAGE : 1);
                    sources.merge(source.getKey(), source.getValue().count(), Integer::sum);
                }
            }
            double low = 0;
            double satisfied = 0;
            for (Worker worker : state.workers) {
                int samples = worker.seen().status().getOrDefault("low_power", 0);
                low += samples;
                satisfied += samples * (worker.seen().satisfaction() == null ? 0.5 : worker.seen().satisfaction());
            }
            return new Power(used, capacity, low == 0 ? 1 : satisfied / low, networks,
                    sources.entrySet().stream().map(e -> new Count(e.getKey(), e.getValue())).sorted(Comparator.comparingInt(Count::count).reversed()).toList(),
                    joules, charge);
        }

        private static boolean isAccumulator(WorldCensus.Network network, String name) {
            WorldCensus.Capacity capacity = network.capacity().get(name);
            return capacity != null && "accumulator".equals(capacity.type());
        }

        private void findPowerTrouble() {
            List<Worker> slow = state.workers.stream().filter(w -> w.seen().status().getOrDefault("low_power", 0) > 0.01 * census.samples()).toList();
            double used = power.usedWatts();
            double capacity = power.capacityWatts();
            if (!slow.isEmpty()) {
                double needed = used / Math.max(0.05, power.satisfaction());
                boolean isBigEnough = capacity > needed;
                double lost = slow.stream().mapToDouble(w -> w.time().noPower()).sum();
                findings.add(new Finding(isBigEnough ? FindingKind.GENERATORS_STARVED : FindingKind.LOW_POWER, Severity.CRITICAL, List.of(), null, null,
                        null, slow.size(), lost, null, true, List.of(), isBigEnough ? List.of() : generators(needed / NEAR_LIMIT - capacity), List.of(), null,
                        null, needed, capacity, places(slow, w -> true).stream().limit(PLACES).toList()));
            } else if (capacity > 0 && used > NEAR_LIMIT * capacity) {
                findings.add(new Finding(FindingKind.POWER_NEAR_LIMIT, Severity.WARNING, List.of(), null, null, null, null, null, null, false, List.of(),
                        generators(used / 0.7 - capacity), List.of(), null, null, used, capacity, List.of()));
            }
            findDark(slow);
        }

        /** Machines without any electricity: either their power plant stands still or no power plant is connected. */
        private void findDark(List<Worker> slow) {
            Map<Long, Double> plants = census.networks().stream().filter(n -> n.surface() == state.index).collect(Collectors.toMap(WorldCensus.Network::id,
                    n -> n.capacity().values().stream().mapToDouble(WorldCensus.Capacity::watts).sum(), Double::sum));
            List<Worker> dark = state.workers.stream().filter(w -> w.time().noPower() >= MOSTLY && !slow.contains(w)).toList();
            List<Worker> withPlant = dark.stream().filter(w -> w.seen().network() != null && plants.getOrDefault(w.seen().network(), 0.0) > 0).toList();
            boolean stopsScience = findings.stream().anyMatch(f -> f.kind() == FindingKind.NO_POWER && f.stopsScience());
            findings.removeIf(f -> f.kind() == FindingKind.NO_POWER);
            if (!withPlant.isEmpty() && findings.stream().noneMatch(f -> f.kind() == FindingKind.GENERATORS_STARVED)) {
                addStopped(FindingKind.GENERATORS_STARVED, withPlant, MachineTime::noPower, stopsScience);
            }
            addStopped(FindingKind.NO_POWER, dark.stream().filter(w -> !withPlant.contains(w)).toList(), MachineTime::noPower, stopsScience);
        }

        private void addStopped(FindingKind kind, List<Worker> affected, ToDoubleFunction<MachineTime> part, boolean stopsMore) {
            if (!affected.isEmpty()) {
                boolean stopsScience = stopsMore || affected.stream().anyMatch(w -> w.seen().type().equals("lab"));
                double lost = affected.stream().mapToDouble(w -> part.applyAsDouble(w.time())).sum();
                findings.add(simple(kind, severity(lost, stopsScience), affected, lost, stopsScience));
            }
        }

        /** More of the source that gives most of the power now. */
        private List<Step> generators(double watts) {
            Map<String, double[]> sources = new HashMap<>();
            for (WorldCensus.Network network : census.networks()) {
                if (network.surface() == state.index) {
                    network.capacity().forEach((name, c) -> {
                        double[] sum = sources.computeIfAbsent(name, n -> new double[2]);
                        sum[0] += c.watts() * (c.type().equals("solar-panel") ? SOLAR_AVERAGE : 1);
                        sum[1] += c.count();
                    });
                }
            }
            return sources.entrySet().stream().filter(e -> e.getValue()[0] > 0).max(Comparator.comparingDouble(e -> e.getValue()[0]))
                    .map(e -> new Step(null, e.getKey(), (int) Math.ceil(watts / (e.getValue()[0] / e.getValue()[1])), 0))
                    .filter(s -> s.count() > 0).map(List::of).orElse(List.of());
        }

        // Machines that do nothing

        private void findStoppedMachines() {
            boolean fuelStopsScience = findings.stream().anyMatch(f -> f.kind() == FindingKind.NO_FUEL && f.stopsScience());
            findings.removeIf(f -> f.kind() == FindingKind.NO_FUEL);
            addStopped(FindingKind.NO_FUEL, state.workers.stream().filter(w -> w.time().noFuel() >= MOSTLY).toList(), MachineTime::noFuel, fuelStopsScience);
            addUnused(FindingKind.NO_RECIPE, MachineTime::unprepared);
            List<Worker> resting = state.workers.stream()
                    .filter(w -> w.seen().status().getOrDefault("no_research_in_progress", 0) > MOSTLY * census.samples()).toList();
            if (!resting.isEmpty()) {
                findings.add(simple(FindingKind.NO_RESEARCH, Severity.WARNING, resting, (double) resting.size(), true));
            }
        }

        private void addUnused(FindingKind kind, ToDoubleFunction<MachineTime> part) {
            List<Worker> unused = state.workers.stream().filter(w -> part.applyAsDouble(w.time()) >= MOSTLY).toList();
            if (!unused.isEmpty()) {
                findings.add(simple(kind, Severity.INFO, unused, null, false));
            }
        }

        private Finding simple(FindingKind kind, Severity severity, List<Worker> affected, Double lost, boolean stopsScience) {
            List<String> recipes = affected.stream().map(w -> w.seen().recipe()).filter(r -> r != null).distinct().toList();
            String building = affected.stream().map(w -> w.seen().name()).distinct().count() == 1 ? affected.getFirst().seen().name() : null;
            return new Finding(kind, severity, List.of(), null, building, null, affected.size(), lost, null, stopsScience, recipes, List.of(), List.of(), null,
                    null, null, null, places(affected, w -> true).stream().limit(PLACES).toList());
        }

        // Ore

        private void findOreTrouble() {
            addUnused(FindingKind.ORE_DEPLETED, MachineTime::depleted);
            for (OreField field : ores) {
                if (field.hoursLeft() != null && field.hoursLeft() < LONG_ENOUGH_HOURS) {
                    List<String> items = state.groups.stream().filter(g -> field.recipeId().equals(g.recipeId())).flatMap(g -> g.recipe().products().stream())
                            .map(WorldCensus.Amount::name).distinct().toList();
                    findings.add(new Finding(FindingKind.ORE_RUNNING_OUT, field.hoursLeft() < SHORT_HOURS ? Severity.CRITICAL : Severity.WARNING, items,
                            field.recipeId(), null, null, field.drills(), null, field.minedPerMinute(), false, List.of(), List.of(), List.of(), null,
                            field.hoursLeft(), null, null, List.of(field.place())));
                }
            }
        }

        // Everything else

        private void findFaults() {
            boolean isDark = findings.stream().anyMatch(f -> f.kind() == FindingKind.LOW_POWER || POWER.contains(f.kind()) && f.count() >= MANY);
            for (Fault fault : census.faults()) {
                if (fault.status().equals(NO_MODULES)) {
                    continue;
                }
                if (isDark && !Set.of("no_fuel", "no_ammo").contains(fault.status())) {
                    continue; // Inserters beside machines without power are the same trouble.
                }
                // A power plant with too little steam and slow inserters are already told as low power.
                if (fault.surface() == state.index && !fault.status().equals("low_power")) {
                    Severity severity = fault.type().equals("ammo-turret") || fault.type().equals("inserter") ? Severity.WARNING : Severity.INFO;
                    findings.add(new Finding(FindingKind.BUILDING_FAULT, severity, List.of(), null, fault.name(), fault.status(), fault.count(), null, null, false,
                            List.of(), List.of(), List.of(), null, null, null, null, fault.places()));
                }
            }
            if (state.index == 0 && !census.trains().noPath().isEmpty()) {
                List<Place> places = census.trains().noPath();
                findings.add(new Finding(FindingKind.TRAINS_LOST, Severity.WARNING, List.of(), null, null, null, places.size(), null, null, false,
                        List.of(), List.of(), List.of(), null, null, null, null, places));
            }
            if (state.surface.ghosts() > 0) {
                findings.add(new Finding(FindingKind.GHOSTS, Severity.INFO, List.of(), null, null, null, state.surface.ghosts(), null, null, false,
                        List.of(), List.of(), List.of(), null, null, null, null, List.of()));
            }
        }

        private void findEmptyBeacons() {
            for (Fault fault : census.faults()) {
                if (fault.surface() == state.index && fault.status().equals(NO_MODULES)) {
                    findings.add(new Finding(FindingKind.EMPTY_BEACONS, Severity.WARNING, List.of(), null, fault.name(), null, fault.count(), null, null, false,
                            List.of(), List.of(), List.of(), null, null, wattsOf(fault), null, fault.places()));
                }
            }
        }

        /** Electricity taken by these buildings, as a part of what all of the same name take. */
        private double wattsOf(Fault fault) {
            double joules = census.networks().stream().filter(n -> n.surface() == state.index).mapToDouble(n -> n.used().getOrDefault(fault.name(), 0.0)).sum();
            long all = census.drawing().stream().filter(d -> d[0] == state.index && census.names().get((int) d[1]).name().equals(fault.name())).count();
            return joules / Math.max(1, census.seconds()) * fault.count() / Math.max(fault.count(), all);
        }

        /** Modules help most where machines never rest. A few busy ones in a line that waits for buyers need no help. */
        private void findEmptySlots() {
            boolean hasModules = dataset.content().modules().stream().anyMatch(m -> m.id().contains("speed") && unlocked.contains(m.id()));
            List<Worker> busy = state.groups.stream().filter(g -> g.share(MachineTime::working) >= ALWAYS).flatMap(g -> g.workers().stream()).filter(w -> w.time().working() >= ALWAYS && !w.seen().type().equals("mining-drill") && emptySlots(w) > 0).toList();
            if (hasModules && !busy.isEmpty()) {
                List<String> recipes = busy.stream().map(w -> w.seen().recipe()).filter(r -> r != null).distinct().toList();
                findings.add(new Finding(FindingKind.EMPTY_MODULE_SLOTS, Severity.INFO, List.of(), null, null, null, busy.stream().mapToInt(SurfaceAssessment::emptySlots).sum(),
                        null, null, false, recipes, List.of(), List.of(), null, null, null, null, places(busy, w -> true).stream().limit(PLACES).toList()));
            }
        }

        private static int emptySlots(Worker worker) {
            return Math.max(0, worker.seen().slots() - worker.seen().modules().stream().mapToInt(WorldCensus.SeenModule::count).sum());
        }

        private static List<Place> places(List<Worker> workers, Predicate<Worker> filter) {
            return workers.stream().filter(filter).map(w -> new Place(w.seen().centreX(), w.seen().centreY())).toList();
        }

        // Marks and tables

        private List<Mark> marks() {
            List<Mark> marks = new ArrayList<>();
            if (state.workers.isEmpty()) {
                return marks;
            }
            double working = sum(MachineTime::working);
            double starved = state.workers.stream().filter(w -> w.time().losesToShortage() && !(research.isTooFast() && w.seen().type().equals("lab"))).mapToDouble(w -> w.time().starved()).sum();
            double noPower = sum(MachineTime::noPower);
            double blocked = sum(MachineTime::blocked);
            // Machines that are full do nothing wrong, but tell nothing about supply either.
            if (working + starved > 0) {
                marks.add(mark(Subject.SUPPLY, working / (working + starved)));
            }
            if (working + starved + blocked + noPower > 0) {
                marks.add(mark(Subject.POWER, 1 - noPower / (working + starved + blocked + noPower)));
            }
            List<Worker> labs = state.workers.stream().filter(w -> w.seen().type().equals("lab")).toList();
            if (!labs.isEmpty()) {
                marks.add(mark(Subject.SCIENCE, labs.stream().mapToDouble(w -> w.time().working()).average().orElse(0)
                        / (research.isTooFast() ? research.enough() : 1)));
            }
            List<OreField> limited = ores.stream().filter(f -> f.hoursLeft() != null).toList();
            double drills = limited.stream().mapToInt(OreField::drills).sum();
            if (drills > 0) {
                marks.add(mark(Subject.ORE, limited.stream().mapToDouble(f -> f.drills() * Math.min(1, f.hoursLeft() / LONG_ENOUGH_HOURS)).sum() / drills));
            }
            marks.add(mark(Subject.ORDER, 1 - sum(t -> t.unprepared() + t.depleted() + t.noFuel()) / state.workers.size()));
            return marks;
        }

        private double sum(ToDoubleFunction<MachineTime> part) {
            return state.workers.stream().mapToDouble(w -> part.applyAsDouble(w.time())).sum();
        }

        private static Mark mark(Subject subject, double share) {
            return new Mark(subject, (int) Math.round(100 * Math.clamp(share, 0, 1)), subject.weight);
        }

        private List<Group> groups() {
            return state.groups.stream().map(g -> {
                Map<String, Integer> machines = g.workers().stream().collect(Collectors.toMap(w -> w.seen().name(), w -> 1, Integer::sum, LinkedHashMap::new));
                List<Share> missing = g.recipe() == null ? List.of() : g.recipe().ingredients().stream().map(WorldCensus.Amount::name).distinct()
                        .map(i -> new Share(i, g.sum(w -> w.misses(i)) / g.workers().size())).filter(s -> s.share() >= 0.01)
                        .sorted(Comparator.comparingDouble(Share::share).reversed()).toList();
                return new Group(g.recipeId(), machines.entrySet().stream().map(e -> new Count(e.getKey(), e.getValue()))
                        .sorted(Comparator.comparingInt(Count::count).reversed()).toList(), g.workers().size(),
                        g.share(MachineTime::working), g.share(MachineTime::blocked), g.share(MachineTime::starved), g.share(t -> t.noPower() + t.noFuel()),
                        g.share(t -> t.idle() + t.unprepared() + t.depleted()), missing, g.workers().stream().mapToInt(SurfaceAssessment::emptySlots).sum());
            }).sorted(Comparator.comparingInt(Group::count).reversed()).toList();
        }

        private List<ItemFlow> items() {
            WorldCensus.Surface surface = state.surface;
            Set<String> names = new LinkedHashSet<>();
            state.groups.stream().filter(g -> g.recipe() != null).forEach(g -> {
                g.recipe().products().forEach(p -> names.add(p.name()));
                g.recipe().ingredients().forEach(i -> names.add(i.name()));
            });
            names.addAll(surface.made().keySet());
            return names.stream().map(i -> new ItemFlow(i, state.made(i), state.used(i), state.capacity(i), state.demand(i),
                            surface.hourMade().getOrDefault(i, 0.0), surface.hourUsed().getOrDefault(i, 0.0), state.shortage(i)))
                    .filter(f -> f.made() > 0 || f.used() > 0 || f.capacity() > 0 || f.demand() > 0)
                    .sorted(Comparator.comparingDouble((ItemFlow f) -> Math.max(f.made(), f.used())).reversed()).toList();
        }

        /** Units of research, each taking one set of packs. */
        private double researchPerMinute() {
            return state.workers.stream().filter(w -> w.seen().type().equals("lab")).mapToDouble(w -> w.crafts() * w.time().working()).sum();
        }
    }

    /** The dataset closest to the game of the world. */
    static String datasetFor(WorldCensus census) {
        if (census.gameVersion().startsWith("1.")) {
            return "vanilla-1.1";
        }
        return census.mods().containsKey("space-age") ? "space-age-2.1" : "vanilla-2.1";
    }
}
