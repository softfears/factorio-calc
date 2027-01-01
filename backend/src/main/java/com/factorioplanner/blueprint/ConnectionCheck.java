package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.machine.Beacon;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.simulation.BrokenBlueprintException;
import com.factorioplanner.simulation.ConnectionFault;
import com.factorioplanner.simulation.GameSimulation;
import com.factorioplanner.simulation.UnverifiedBlueprintException;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

/**
 * Whether every machine of an exported factory gets all it needs, worked out from the blueprint itself without playing.
 *
 * @param state        whether the check came to an end
 * @param machines     how many machines there are
 * @param faults       the first ones, with tiles counted from the corner of the preview like the ports
 * @param faultCount   all of them
 * @param emptyBeacons beacons without modules, which only take electricity
 */
public record ConnectionCheck(State state, int machines, List<ConnectionFault> faults, int faultCount, int emptyBeacons, String diagnostic) {

    public ConnectionCheck(State state, int machines, List<ConnectionFault> faults, int faultCount, int emptyBeacons) {
        this(state, machines, faults, faultCount, emptyBeacons, null);
    }

    private static final Logger log = LoggerFactory.getLogger(ConnectionCheck.class);
    private static final int SHOWN = 20;

    public enum State {
        FINE, FAULTY,
        /** The check could not run to completion for a reason other than a detected blueprint fault. */
        UNKNOWN
    }

    static ConnectionCheck of(GameDataset dataset, ProductionPlan plan, ExportedBlueprint exported, JsonNode blueprint) {
        int emptyBeacons = emptyBeacons(dataset, blueprint);
        if (blueprint.path("entities").isEmpty()) {
            return new ConnectionCheck(State.FINE, 0, List.of(), 0, 0);
        }
        try {
            GameSimulation game = new GameSimulation(dataset, plan, blueprint);
            int left = game.left();
            int top = game.top();
            for (Port port : exported.ports()) {
                if (port.isInput()) {
                    game.supply(port.itemId(), port.x() + left, port.y() + top);
                } else {
                    game.collect(port.itemId(), port.x() + left, port.y() + top);
                }
            }
            List<ConnectionFault> faults = game.brokenConnections();
            return new ConnectionCheck(faults.isEmpty() ? State.FINE : State.FAULTY, game.machines(), faults.stream().limit(SHOWN)
                    .map(f -> new ConnectionFault(f.kind(), f.recipeId(), f.machineId(), f.items(), f.x() - left, f.y() - top)).toList(), faults.size(), emptyBeacons);
        } catch (UnverifiedBlueprintException e) {
            int machines = exported.content().machines().stream().mapToInt(BlueprintContent.MachineGroup::count).sum();
            return new ConnectionCheck(State.UNKNOWN, machines, List.of(), 0, emptyBeacons, e.getMessage());
        } catch (BrokenBlueprintException e) {
            log.warn("The exported blueprint breaks a rule of the game: {}", e.getMessage());
            int machines = exported.content().machines().stream().mapToInt(BlueprintContent.MachineGroup::count).sum();
            return new ConnectionCheck(State.FAULTY, machines, List.of(), 1, emptyBeacons, e.getMessage());
        } catch (RuntimeException e) {
            // The player still gets the blueprint; the check only adds to it.
            log.warn("The exported blueprint could not be checked", e);
        }
        return new ConnectionCheck(State.UNKNOWN, 0, List.of(), 0, emptyBeacons);
    }

    private static int emptyBeacons(GameDataset dataset, JsonNode blueprint) {
        Set<String> beacons = dataset.content().beacons().stream().map(Beacon::id).collect(Collectors.toSet());
        return (int) StreamSupport.stream(blueprint.path("entities").spliterator(), false)
                .filter(e -> beacons.contains(e.path("name").asText()) && e.path("items").isEmpty()).count();
    }
}
