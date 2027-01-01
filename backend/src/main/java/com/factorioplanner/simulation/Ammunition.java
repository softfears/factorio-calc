package com.factorioplanner.simulation;

import com.factorioplanner.defence.Defence;
import com.factorioplanner.gamedata.GameDataset;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import static com.factorioplanner.simulation.BrokenBlueprintException.require;

/**
 * Supplies that take no part in the production: ammunition and fuel for turrets, and what robots bring to a workshop. Nothing
 * of it moves here, as neither the player nor robots fill the chests. Only the ways are checked.
 */
final class Ammunition {

    private final GameDataset dataset;
    /** Turrets with a chest of their own. */
    private final Set<Building> supplied = new HashSet<>();
    private final Map<Building, BeltTile> fedFrom = new HashMap<>();
    /** Belt tiles on which ammunition is put. */
    private final Set<BeltTile> loaded = new HashSet<>();
    private final Set<Works> servedByRobots = new HashSet<>();

    Ammunition(GameDataset dataset) {
        this.dataset = dataset;
    }

    /** @return whether an inserter between these two brings such a supply */
    boolean brings(Building from, Building to, BeltTile fromBelt, BeltTile toBelt, Works target) {
        boolean isOrdering = from != null && from.name().contains("requester");
        if (isOrdering && target != null) {
            servedByRobots.add(target);
            return true;
        }
        boolean isChest = from != null && (isOrdering || from.name().equals("steel-chest"));
        if (to != null && dataset.findDefence(to.name()).isPresent()) {
            require(isChest || fromBelt != null, "turret at " + to.left() + "," + to.top() + " gets ammunition from nothing");
            if (isChest) {
                supplied.add(to);
            } else {
                fedFrom.put(to, fromBelt);
            }
            return true;
        }
        if (isChest && toBelt != null) {
            loaded.add(toBelt);
            return true;
        }
        // A steel chest may be an internal production buffer instead of an ammunition source.
        // Leave those inserters to the general simulation, which can distinguish a missing endpoint.
        return false;
    }

    boolean isServedByRobots(Works works) {
        return servedByRobots.contains(works);
    }

    /** Belts from which turrets take. */
    Set<BeltTile> emptied() {
        return new HashSet<>(fedFrom.values());
    }

    /** Every turret has to get its ammunition or fuel. */
    void check(List<Building> buildings, Plumbing plumbing) {
        Set<BeltTile> reached = new HashSet<>();
        for (BeltTile start : loaded) {
            for (BeltTile at = start; at != null && reached.add(at); at = at.next) {
                require(!at.isExit && !at.isEntrance, "ammunition goes underground at " + at.at);
            }
        }
        Set<PipeNetwork> fuelled = new HashSet<>();
        for (Building building : buildings) {
            Defence defence = dataset.findDefence(building.name()).orElse(null);
            if (defence == null) {
                continue;
            }
            if (defence.ammoId() != null) {
                require(supplied.contains(building) || reached.contains(fedFrom.get(building)),
                        "no ammunition for " + building.name() + " at " + building.left() + "," + building.top());
            }
            if (defence.fluidId() != null) {
                fuelled.add(fuelPipe(building, plumbing).orElseThrow(
                        () -> new BrokenBlueprintException("no fuel for the turret at " + building.left() + "," + building.top())));
            }
        }
        require(fuelled.size() <= 1, "turrets get fuel from different pipes");
        fuelled.forEach(p -> {
            require(p.fluid == null, "the fuel of turrets mixes with " + p.fluid);
            p.fluid = dataset.content().defences().stream().map(Defence::fluidId).filter(Objects::nonNull).findFirst().orElseThrow();
        });
    }

    /** Openings are on both sides of the row that is farthest from the enemy. */
    private static Optional<PipeNetwork> fuelPipe(Building turret, Plumbing plumbing) {
        Tile first;
        Tile second;
        int towardsFirst;
        if (turret.direction() % 2 == 0) {
            int row = turret.direction() == Tile.NORTH ? turret.top() + turret.height() - 1 : turret.top();
            first = new Tile(turret.left() - 1, row);
            second = new Tile(turret.left() + turret.width(), row);
            towardsFirst = Tile.WEST;
        } else {
            int column = turret.direction() == Tile.EAST ? turret.left() : turret.left() + turret.width() - 1;
            first = new Tile(column, turret.top() - 1);
            second = new Tile(column, turret.top() + turret.height());
            towardsFirst = Tile.NORTH;
        }
        if (plumbing.opens(first, Tile.opposite(towardsFirst))) {
            return Optional.ofNullable(plumbing.at(first));
        }
        return plumbing.opens(second, towardsFirst) ? Optional.ofNullable(plumbing.at(second)) : Optional.empty();
    }
}
