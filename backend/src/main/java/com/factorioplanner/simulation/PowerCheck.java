package com.factorioplanner.simulation;

import com.factorioplanner.defence.Defence;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.power.ElectricPole;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.factorioplanner.simulation.BrokenBlueprintException.require;

/** All poles have to be one network that reaches everything electric. */
final class PowerCheck {

    /** What each level of quality adds to the reach of a wire. The supplied area grows by one tile a level. */
    private static final int WIRE_PER_LEVEL = 2;

    private record Pole(Building building, ElectricPole kind, int level) {

        double wireReach() {
            return kind.wireReach() + WIRE_PER_LEVEL * level;
        }

        boolean powers(Building other) {
            double reach = kind.supplyDistance() + level;
            return other.isWithin(building.centerX() - reach, building.centerY() - reach, building.centerX() + reach, building.centerY() + reach);
        }
    }

    private final GameDataset dataset;
    private final BlueprintGrid grid;
    /** By number of the entity, which wires refer to. */
    private final Map<Integer, Pole> poles = new LinkedHashMap<>();
    private final Map<Integer, Building> switches = new LinkedHashMap<>();
    /** Another pole of the same network, or the pole itself when it stands for the network. */
    private final Map<Integer, Integer> network = new HashMap<>();

    PowerCheck(GameDataset dataset, BlueprintGrid grid) {
        this.dataset = dataset;
        this.grid = grid;
        int index = 0;
        for (Building building : grid.buildings()) {
            index++;
            int number = building.json().path("entity_number").asInt(index);
            if (building.name().equals("power-switch")) switches.put(number, building);
            ElectricPole kind = grid.findPole(building.name()).orElse(null);
            if (kind != null) {
                poles.put(number, new Pole(building, kind, dataset.quality(building.quality()).level()));
                network.put(number, number);
            }
        }
    }

    void run(JsonNode blueprint) {
        for (int[] wire : wires(blueprint)) {
            Pole a = poles.get(wire[0]);
            Pole b = poles.get(wire[1]);
            double length = Math.hypot(a.building.centerX() - b.building.centerX(), a.building.centerY() - b.building.centerY());
            require(length <= Math.min(a.wireReach(), b.wireReach()) + 1e-9, "wire is too long");
            network.put(networkOf(wire[0]), networkOf(wire[1]));
        }
        connectSwitches(blueprint);
        require(poles.keySet().stream().map(this::networkOf).distinct().count() <= 1, "poles are not one network");
        for (Building building : grid.buildings()) {
            if (needsPower(building.name()) && poles.values().stream().noneMatch(p -> p.powers(building))) {
                throw new BrokenBlueprintException("no power for " + building.name() + " at " + building.left() + "," + building.top());
            }
        }
    }

    /** Since 2.0 in a list for the whole blueprint, before at every pole. */
    private List<int[]> wires(JsonNode blueprint) {
        List<int[]> wires = new ArrayList<>();
        // Red and green wires do not carry power.
        blueprint.path("wires").forEach(w -> {
            if (w.get(1).asInt() == 5 && w.get(3).asInt() == 5
                    && poles.containsKey(w.get(0).asInt()) && poles.containsKey(w.get(2).asInt())) {
                wires.add(new int[]{w.get(0).asInt(), w.get(2).asInt()});
            }
        });
        poles.forEach((number, pole) -> pole.building.json().path("neighbours").forEach(n -> wires.add(new int[]{number, n.asInt()})));
        return wires;
    }

    /** Steady-state connectivity: a correctly connected startup switch can close.
     * Do not interpret circuit wiring as copper or require the two sides to be permanently shorted. */
    private void connectSwitches(JsonNode blueprint) {
        for (var entry : switches.entrySet()) {
            List<Integer> left = new ArrayList<>();
            List<Integer> right = new ArrayList<>();
            for (JsonNode wire : blueprint.path("wires")) {
                int a = wire.get(0).asInt(), ac = wire.get(1).asInt();
                int b = wire.get(2).asInt(), bc = wire.get(3).asInt();
                if (b == entry.getKey()) {
                    int swap = a;
                    a = b;
                    b = swap;
                    swap = ac;
                    ac = bc;
                    bc = swap;
                }
                if (a != entry.getKey() || bc != 5 || !poles.containsKey(b) || (ac != 5 && ac != 6)) continue;
                Pole pole = poles.get(b);
                Building control = entry.getValue();
                double length = Math.hypot(pole.building.centerX() - control.centerX(), pole.building.centerY() - control.centerY());
                require(length <= Math.min(9, pole.wireReach()) + 1e-9, "power-switch wire is too long");
                (ac == 5 ? left : right).add(b);
            }
            require(!left.isEmpty() && !right.isEmpty(), "power-switch has a missing copper connection");
            int first = left.getFirst();
            for (int connected : left) network.put(networkOf(connected), networkOf(first));
            for (int connected : right) network.put(networkOf(connected), networkOf(first));
        }
    }

    private int networkOf(int pole) {
        int at = pole;
        while (network.get(at) != at) {
            // Shortens the way for the next question.
            network.put(at, network.get(network.get(at)));
            at = network.get(at);
        }
        return at;
    }

    private boolean needsPower(String name) {
        return name.equals("pump") || name.endsWith("-combinator") || dataset.findInserter(name).isPresent() || dataset.findBeacon(name).isPresent()
                || dataset.findDefence(name).filter(Defence::electric).isPresent()
                || dataset.findMachine(name).filter(m -> m.energy().activeWatts() > 0 && m.energy().fuelCategories().isEmpty()).isPresent();
    }
}
