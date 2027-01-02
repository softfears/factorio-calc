package com.factorioplanner.simulation;

import com.factorioplanner.calculation.Process;
import com.factorioplanner.calculation.ProcessFactory;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.machine.Machine;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.recipe.Recipe;
import com.factorioplanner.recipe.RecipeKind;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.factorioplanner.simulation.BrokenBlueprintException.require;

/** One machine with what it holds. */
final class Works {

    /** What a machine keeps lasts at least this long, and one craft more. */
    private static final double LEAST_SUPPLY_SECONDS = 1.166;
    private static final double LEAST_PRODUCTS = 4;
    private static final double LEAST_INGREDIENTS = 2;
    private static final double IDLE = -1;
    /** Leaves with the rocket, so it never fills the silo. */
    private static final String ROCKET_PART = "rocket-part";

    final Building building;
    BeltTile ejection;

    /** A recycler ejects slightly left of its centre, relative to the direction it faces. */
    Tile discharge() {
        int x = building.left(), y = building.top();
        return switch (building.direction()) {
            case Tile.NORTH -> new Tile(x, y - 1);
            case Tile.EAST -> new Tile(x + building.width(), y);
            case Tile.SOUTH -> new Tile(x + 1, y + building.height());
            default -> new Tile(x - 1, y + 1);
        };
    }
    final Machine machine;
    private final GameDataset dataset;
    private final ProcessFactory processes;
    private final MachineSetup setup;
    /** {@code null} for a machine that takes what it gets, such as a furnace, until something arrives. */
    private Process process;
    /** Of one craft, kept because the process adds them up anew for every question. */
    private Map<String, Double> consumption;
    private Map<String, Double> production;
    private double craftsPerSecond;

    private final Map<String, Double> stock = new HashMap<>();
    /** Carried by inserters on their way to the machine. */
    private final Map<String, Double> coming = new HashMap<>();
    private final Map<String, Double> products = new HashMap<>();
    final Map<String, PipeNetwork> pipesIn = new HashMap<>();
    final Map<String, PipeNetwork> pipesOut = new HashMap<>();
    /** Where the pipes of its ingredients begin. */
    final Map<String, Tile> inlets = new HashMap<>();
    /** Seconds until the craft is done. */
    private double remaining = IDLE;
    private int crafts;
    /** Since the start, unlike {@link #crafts}. */
    private boolean hasWorked;

    Works(Building building, Machine machine, MachineSetup setup, GameDataset dataset, ProcessFactory processes) {
        this.building = building;
        this.machine = machine;
        this.setup = setup;
        this.dataset = dataset;
        this.processes = processes;
    }

    void setRecipe(Recipe recipe) {
        require(machine.canRun(recipe), machine.id() + " cannot run " + recipe.id());
        process = processes.create(recipe, setup, 0);
        consumption = process.consumption();
        production = process.production();
        craftsPerSecond = process.performance().craftsPerSecond();
    }

    Process process() {
        return process;
    }

    boolean makes(String recipeId) {
        return process != null && process.recipe().id().equals(recipeId);
    }

    boolean isLaboratory() {
        return process != null && process.recipe().kind() == RecipeKind.RESEARCH;
    }

    /** Since the warm-up. */
    int crafts() {
        return crafts;
    }

    boolean hasWorked() {
        return hasWorked;
    }

    /** Puts items in, as a player does to start a closed loop. */
    void stockUp(String item, int amount) {
        if (process != null && consumption.containsKey(item)) {
            stock.merge(item, (double) amount, Double::sum);
        }
    }

    /** Ingredients for which the next craft waits. */
    List<String> missing() {
        return consumption.entrySet().stream().filter(need -> !isThere(need.getKey(), need.getValue())).map(Map.Entry::getKey).sorted().toList();
    }

    private boolean isThere(String item, double needed) {
        PipeNetwork pipe = pipesIn.get(item);
        return pipe != null ? pipe.has(needed) : stock.getOrDefault(item, 0.0) >= needed - 1e-9;
    }

    void step(Surroundings outside) {
        if (process == null) {
            return;
        }
        if (ejection != null) {
            for (var entry : products.entrySet()) {
                if (entry.getValue() >= 1 && ejection.drop(BeltTile.LEFT, entry.getKey())) {
                    entry.setValue(entry.getValue() - 1);
                    break;
                }
            }
        }
        if (remaining > 0) {
            remaining -= 1 / GameSimulation.STEPS_PER_SECOND;
        }
        if (remaining <= 0 && remaining > IDLE) {
            finish(outside);
            double late = remaining;
            remaining = IDLE;
            if (canStart()) {
                start(outside);
                remaining = 1 / craftsPerSecond + late;
            }
        } else if (remaining <= IDLE && canStart()) {
            start(outside);
            remaining = 1 / craftsPerSecond;
        }
    }

    private void finish(Surroundings outside) {
        production.forEach((item, amount) -> {
            PipeNetwork pipe = pipesOut.get(item);
            if (pipe != null) {
                pipe.amount += amount;
            } else if (isLaboratory()) {
                outside.count(item, amount);
            } else {
                products.merge(item, amount, Double::sum);
            }
        });
    }

    private boolean canStart() {
        for (Map.Entry<String, Double> need : consumption.entrySet()) {
            if (!isThere(need.getKey(), need.getValue())) {
                return false;
            }
        }
        for (Map.Entry<String, Double> product : production.entrySet()) {
            PipeNetwork pipe = pipesOut.get(product.getKey());
            double room = Math.max(LEAST_PRODUCTS, craftsInAdvance() * product.getValue());
            if (pipe != null ? pipe.isFull() : !product.getKey().equals(ROCKET_PART) && products.getOrDefault(product.getKey(), 0.0) >= room) {
                return false;
            }
        }
        return true;
    }

    private void start(Surroundings outside) {
        crafts += outside.isCounting() ? 1 : 0;
        hasWorked = true;
        consumption.forEach((item, amount) -> {
            PipeNetwork pipe = pipesIn.get(item);
            if (pipe != null) {
                pipe.take(amount);
            } else {
                stock.merge(item, -amount, Double::sum);
            }
        });
    }

    /** Fast machines keep more ingredients and products, so that slow inserters do not hold them up. Measured in the game. */
    private int craftsInAdvance() {
        return (int) Math.ceil(LEAST_SUPPLY_SECONDS * craftsPerSecond) + 1;
    }

    /** What an inserter may bring now. The first ingredient decides what a furnace makes. */
    boolean accepts(String item) {
        if (process == null) {
            dataset.recipes().stream().filter(r -> machine.canRun(r) && r.consumes(item)).findFirst().ifPresent(this::setRecipe);
            if (process == null) {
                return false;
            }
        }
        Double need = consumption.get(item);
        return need != null && stock.getOrDefault(item, 0.0) + coming.getOrDefault(item, 0.0) < Math.max(LEAST_INGREDIENTS, craftsInAdvance() * need);
    }

    void expect(String item) {
        coming.merge(item, 1.0, Double::sum);
    }

    void receive(String item) {
        coming.merge(item, -1.0, Double::sum);
        stock.merge(item, 1.0, Double::sum);
    }

    /** What an inserter can take out. Between laboratories these are the packs that wait in the first one. */
    Map<String, Double> offers(Works target) {
        return isLaboratory() && target != null && target.isLaboratory() ? stock : products;
    }
}
