package com.factorioplanner.simulation;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;

/** What trains do according to a blueprint: which stations they load at, where they unload, and where they get fuel. */
final class TrainStations {

    enum Kind {
        LOAD, UNLOAD, FUEL
    }

    /** What a train stands beside is up to so many tiles behind the station. */
    private static final int TRAIN = 22;

    private static final Set<String> STOCK = Set.of("locomotive", "cargo-wagon", "fluid-wagon");

    /**
     * @param item    what is loaded or unloaded; {@code null} at a station for fuel
     * @param lot     what one train brings
     * @param room    where trains unload: one is ordered while its whole load is missing to this many items
     * @param urgency where trains unload: priority for every missing item
     */
    record Station(String name, Kind kind, String item, int left, int top, int direction, int lot, int room, double urgency) {

        Station with(int room, double urgency) {
            return new Station(name, kind, item, left, top, direction, lot, room, urgency);
        }

        /** Whether a building at this tile serves the train at the station. The track is to the left of the station. */
        boolean serves(int x, int y) {
            boolean isEastward = direction == 1;
            int behind = isEastward ? left - x : x - left - 1;
            int beside = isEastward ? y - top : top + 1 - y;
            return behind > 0 && behind <= TRAIN && beside >= 0 && beside < 5;
        }
    }

    final List<Station> stations = new ArrayList<>();

    TrainStations(JsonNode blueprint, int directionsPerTurn) {
        Map<String, String> loaded = new HashMap<>();
        Map<String, String> unloaded = new HashMap<>();
        Set<String> refuelling = new HashSet<>();
        Map<String, Integer> lots = new HashMap<>();
        for (JsonNode entry : blueprint.path("schedules")) {
            JsonNode records = entry.path("schedule").path("records");
            String item = records.path(0).at("/wait_conditions/0/condition/first_signal/name").asText();
            loaded.put(records.path(0).path("station").asText(), item);
            unloaded.put(records.path(1).path("station").asText(), item);
            lots.put(item, records.path(0).at("/wait_conditions/0/condition/constant").asInt());
            entry.at("/schedule/interrupts").forEach(i -> i.path("targets").forEach(t -> refuelling.add(t.path("station").asText())));
        }
        Set<String> served = new HashSet<>();
        for (JsonNode entity : blueprint.path("entities")) {
            if (!entity.path("name").asText().equals("train-stop")) {
                continue;
            }
            String name = entity.path("station").asText();
            Kind kind = loaded.containsKey(name) ? Kind.LOAD : unloaded.containsKey(name) ? Kind.UNLOAD : Kind.FUEL;
            if (kind == Kind.FUEL && !refuelling.contains(name)) {
                throw new BrokenBlueprintException("no train goes to the station " + name);
            }
            served.add(name);
            stations.add(new Station(name, kind, kind == Kind.LOAD ? loaded.get(name) : unloaded.get(name), entity.path("position").path("x").asInt() - 1,
                    entity.path("position").path("y").asInt() - 1, entity.path("direction").asInt() / directionsPerTurn,
                    kind == Kind.FUEL ? 0 : lots.get(kind == Kind.LOAD ? loaded.get(name) : unloaded.get(name)), 0, 0));
        }
        readOrders(blueprint);
        for (Set<String> wanted : List.of(loaded.keySet(), unloaded.keySet(), refuelling)) {
            for (String name : wanted) {
                if (!served.contains(name)) {
                    throw new BrokenBlueprintException("trains go to the station " + name + ", which does not exist");
                }
            }
        }
    }

    /** Combinators beside a station tell how much it wants and how urgently. */
    private void readOrders(JsonNode blueprint) {
        Map<Station, Integer> rooms = new HashMap<>();
        Map<Station, Double> urgencies = new HashMap<>();
        for (JsonNode entity : blueprint.path("entities")) {
            if (entity.path("name").asText().equals("arithmetic-combinator")) {
                JsonNode work = entity.at("/control_behavior/arithmetic_conditions");
                Station station = at((int) Math.floor(entity.at("/position/x").asDouble()), (int) Math.floor(entity.at("/position/y").asDouble()));
                if (station == null) {
                    throw new BrokenBlueprintException("combinator belongs to no station");
                }
                double constant = work.path("second_constant").asDouble();
                if (work.path("operation").asText().equals("-")) {
                    rooms.put(station, (int) constant);
                } else if (work.at("/output_signal/name").asText().equals("signal-P")) {
                    urgencies.put(station, work.path("operation").asText().equals("*") ? -constant : -1 / constant);
                }
            }
        }
        stations.replaceAll(s -> {
            if (s.kind() != Kind.UNLOAD) {
                return s;
            }
            if (!rooms.containsKey(s) || !urgencies.containsKey(s)) {
                throw new BrokenBlueprintException("nothing tells trains when to come to the station " + s.name());
            }
            return s.with(rooms.get(s), urgencies.get(s));
        });
    }

    /** Tracks lie across each other, and trains stand on them. */
    static boolean isTrackOrTrain(String name) {
        return STOCK.contains(name) || name.endsWith("-rail") || name.startsWith("curved-rail") || name.startsWith("half-diagonal-rail");
    }

    /** {@code null} for a building that has nothing to do with trains. */
    Station at(int x, int y) {
        return stations.stream().filter(s -> s.serves(x, y)).findFirst().orElse(null);
    }
}
