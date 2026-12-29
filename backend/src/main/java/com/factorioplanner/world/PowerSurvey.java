package com.factorioplanner.world;

import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.machine.EnergyType;
import com.factorioplanner.machine.Machine;
import com.factorioplanner.planet.Planet;
import com.factorioplanner.power.Daylight;
import com.factorioplanner.power.PowerSource;
import com.factorioplanner.production.MachinePerformanceCalculator;
import com.factorioplanner.world.PowerNeed.Consumer;
import com.factorioplanner.world.PowerNeed.PlaceNeed;
import com.factorioplanner.world.PowerNeed.Source;
import com.factorioplanner.world.WorldCensus.Capacity;
import com.factorioplanner.world.WorldCensus.Network;
import com.factorioplanner.world.WorldCensus.SeenMachine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/** Adds up what all buildings of a world need, from the installed power and not only from what they use now. */
public final class PowerSurvey {

    /** Buildings without which the player cannot build a power plant of this source. */
    private static final Map<String, List<String>> NEEDED = Map.of(
            "steam", List.of("steam-engine"),
            "solar", List.of("solar-panel", "accumulator"),
            "nuclear", List.of("nuclear-reactor", "steam-turbine"),
            "heating-tower", List.of("heating-tower", "steam-turbine"),
            "acid-steam", List.of("steam-turbine"),
            "fusion", List.of("fusion-reactor", "fusion-generator"),
            "lightning-collector", List.of("lightning-collector", "accumulator"),
            "lightning-rod", List.of("lightning-rod", "accumulator"));
    /** Part of the time in which inserters of working machines move, as measured in the game. */
    private static final double BUSY_INSERTERS = 0.2;
    /** Part of a power plant: what it uses lowers what the plant gives. */
    private static final String FUSION_REACTOR = "fusion-reactor";

    public PowerNeed read(GameDataset dataset, WorldCensus census) {
        boolean isEstimated = census.networks().stream().allMatch(n -> n.consumers().isEmpty());
        return new PowerNeed(dataset.id(), isEstimated, IntStream.range(0, census.surfaces().size())
                .mapToObj(i -> place(dataset, census, i, isEstimated)).toList());
    }

    private static PlaceNeed place(GameDataset dataset, WorldCensus census, int index, boolean isEstimated) {
        WorldCensus.Surface surface = census.surfaces().get(index);
        List<Network> networks = census.networks().stream().filter(n -> n.surface() == index).toList();
        String planetId = WorldPlan.planet(dataset, surface);
        Planet planet = dataset.planetOrHome(planetId);

        Map<String, Double> used = new HashMap<>();
        networks.forEach(n -> n.used().forEach((name, joules) -> {
            // What goes into accumulators comes out later.
            if (!n.capacity().containsKey(name) || !"accumulator".equals(n.capacity().get(name).type())) {
                used.merge(name, joules / Math.max(1, census.seconds()), Double::sum);
            }
        }));
        double satisfaction = satisfaction(census, index);
        List<Consumer> consumers = (isEstimated ? estimated(dataset, census, index, used) : counted(networks, satisfaction)).stream()
                .sorted(Comparator.comparingDouble(Consumer::watts).reversed()).toList();
        List<Source> sources = sources(dataset, planet, networks);
        double ownUse = consumers.stream().filter(c -> c.id().equals(FUSION_REACTOR)).mapToDouble(Consumer::watts).sum();
        consumers = consumers.stream().filter(c -> !c.id().equals(FUSION_REACTOR)).toList();
        double full = consumers.stream().mapToDouble(Consumer::watts).sum();
        return new PlaceNeed(index, surface.name(), planetId, surface.platform(),
                used.values().stream().mapToDouble(Double::doubleValue).sum(),
                isEstimated ? null : networks.stream().mapToDouble(Network::busiest).sum(), full,
                Math.max(0, sources.stream().mapToDouble(Source::watts).sum() - ownUse), satisfaction, consumers, sources,
                networks.stream().flatMap(n -> n.capacity().values().stream()).anyMatch(PowerSurvey::isCheat),
                locked(dataset, census));
    }

    private static List<Consumer> counted(List<Network> networks, double satisfaction) {
        Map<String, Consumer> sum = new HashMap<>();
        networks.forEach(n -> n.consumers().forEach((name, c) -> {
            // Turrets, roboports and inserters take a lot, but never all of them at once.
            boolean bursts = c.hour() != null;
            double watts = !bursts ? c.watts() : c.type().equals("inserter") ? inserters(c, satisfaction) : c.hour();
            sum.merge(name, new Consumer(name, c.count(), watts, bursts),
                    (a, b) -> new Consumer(name, a.count() + b.count(), a.watts() + b.watts(), a.bursts() || b.bursts()));
        }));
        return List.copyOf(sum.values());
    }

    /** Without enough power they were slower than they will be, and those of machines that stand now will move too. */
    private static double inserters(WorldCensus.Consumer inserters, double satisfaction) {
        double seen = inserters.hour() / Math.max(BUSY_INSERTERS, satisfaction);
        return Math.min(inserters.watts(), Math.max(seen, inserters.watts() * BUSY_INSERTERS));
    }

    /** Machines at full power by the game data, and everything else as much as it used while the factory was watched. */
    private static List<Consumer> estimated(GameDataset dataset, WorldCensus census, int surface, Map<String, Double> used) {
        Map<String, Consumer> sum = new HashMap<>();
        for (SeenMachine seen : census.machines()) {
            Machine machine = dataset.findMachine(seen.name()).orElse(null);
            if (seen.surface() != surface || seen.network() == null || machine == null || machine.energy().type() != EnergyType.ELECTRIC) {
                continue;
            }
            double consumption = new MachinePerformanceCalculator(dataset).consumption(WorldPlan.setup(dataset, seen));
            double watts = machine.energy().activeWatts() * consumption + machine.energy().drainWatts();
            sum.merge(seen.name(), new Consumer(seen.name(), 1, watts, false),
                    (a, b) -> new Consumer(a.id(), a.count() + b.count(), a.watts() + b.watts(), false));
        }
        List<Consumer> consumers = new ArrayList<>(sum.values());
        used.forEach((name, watts) -> {
            if (!sum.containsKey(name)) {
                consumers.add(new Consumer(name, 0, watts, true));
            }
        });
        return consumers;
    }

    private static List<Source> sources(GameDataset dataset, Planet planet, List<Network> networks) {
        Map<String, Source> sum = new HashMap<>();
        networks.forEach(n -> n.capacity().forEach((name, capacity) -> {
            if (!"accumulator".equals(capacity.type()) && !isCheat(capacity)) {
                sum.merge(name, new Source(name, capacity.count(), averageWatts(dataset, planet, name, capacity)),
                        (a, b) -> new Source(name, a.count() + b.count(), a.watts() + b.watts()));
            }
        }));
        return sum.values().stream().sorted(Comparator.comparingDouble(Source::watts).reversed()).toList();
    }

    /** A source from the editor or a sandbox gives any power for free, so it says nothing about the player's power plants. */
    private static boolean isCheat(Capacity capacity) {
        return "electric-energy-interface".equals(capacity.type());
    }

    private static double averageWatts(GameDataset dataset, Planet planet, String name, Capacity capacity) {
        return switch (capacity.type()) {
            case "solar-panel" -> capacity.watts() * Daylight.solarShare(planet);
            // The game does not say how much lightning a collector catches.
            case "lightning-attractor" -> capacity.count() * dataset.findRecipe("generate:" + name).stream().flatMap(r -> r.products().stream())
                    .filter(p -> p.item().equals(PowerSource.ELECTRICITY)).mapToDouble(p -> p.amount() * PowerSource.WATTS_PER_UNIT).sum();
            default -> capacity.watts();
        };
    }

    /** Samples without any power count as well, because such machines wait for a power plant too. */
    private static double satisfaction(WorldCensus census, int surface) {
        double low = 0;
        double satisfied = 0;
        for (SeenMachine machine : census.machines()) {
            if (machine.surface() == surface) {
                int slow = machine.status().getOrDefault("low_power", 0);
                low += slow + machine.status().getOrDefault("no_power", 0);
                satisfied += slow * (machine.satisfaction() == null ? 0.5 : machine.satisfaction());
            }
        }
        return low == 0 ? 1 : satisfied / low;
    }

    private static List<String> locked(GameDataset dataset, WorldCensus census) {
        List<String> unlocked = census.research().recipes();
        return unlocked.isEmpty() ? List.of() : dataset.content().powerSources().stream().map(PowerSource::id)
                .filter(id -> !unlocked.containsAll(NEEDED.getOrDefault(id, List.of()))).toList();
    }
}
