package com.factorioplanner.construction;

import com.factorioplanner.calculation.Process;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.machine.Machine;
import com.factorioplanner.recipe.Ingredient;
import com.factorioplanner.recipe.Product;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the machines of one element of the plan have to do.
 *
 * @param machines    how many to place
 * @param utilization share of time they are planned to work
 * @param inputs      solid items one machine takes per second when working without a break
 * @param outputs     solid items one machine makes per second when working without a break
 * @param belts       belt tier by item
 */
record RowTask(String nodeId, Process process, int machines, double utilization, Map<String, Double> inputs,
               Map<String, Double> outputs, List<Fluid> fluids, Map<String, Belt> belts) {

    /**
     * Machines beyond the planned work. Without them those that are busy all the time never catch up with what the belts
     * and the other machines keep in stock, and for hours the factory makes a tenth less than planned.
     */
    static final double SPARE = 0.05;

    /** Part of a rocket: the silo keeps it inside, no inserter can take it out. */
    private static final String KEPT_IN_SILO = "rocket-part";

    /** @param port number of the machine's connection for this direction, from 0 */
    record Fluid(String item, boolean isOutput, int port) {
    }

    static RowTask create(String nodeId, Process process, int machines, double utilization, GameDataset dataset) {
        double crafts = process.performance().craftsPerSecond();
        List<Fluid> fluids = new ArrayList<>();
        Machine machine = process.performance().machine();
        assignPorts(process.recipe().ingredients().stream().filter(i -> dataset.item(i.item()).isFluid())
                .collect(LinkedHashMap::new, (map, i) -> map.put(i.item(), port(i)), Map::putAll), false, machine.fluidInputs().size(), fluids);
        assignPorts(process.recipe().products().stream().filter(p -> dataset.item(p.item()).isFluid())
                .collect(LinkedHashMap::new, (map, p) -> map.put(p.item(), port(p)), Map::putAll), true, machine.fluidOutputs().size(), fluids);
        return new RowTask(nodeId, process, machines, utilization, solids(process.consumption(), crafts, dataset),
                solids(process.production(), crafts, dataset), fluids, new LinkedHashMap<>());
    }

    private static int port(Ingredient ingredient) {
        return ingredient.fluidPort() == null ? 0 : ingredient.fluidPort();
    }

    private static int port(Product product) {
        return product.fluidPort() == null ? 0 : product.fluidPort();
    }

    /**
     * Fluids with a reserved connection keep it, the others take the free ones in the order of the recipe. Without
     * reservations the game shares spare connections out: of three, the first fluid gets two and the second one gets one.
     */
    private static void assignPorts(Map<String, Integer> reserved, boolean isOutput, int connections, List<Fluid> fluids) {
        if (reserved.values().stream().allMatch(p -> p == 0) && connections >= reserved.size()) {
            int number = 0;
            for (String fluid : reserved.keySet()) {
                fluids.add(new Fluid(fluid, isOutput, Math.ceilDiv(number++ * connections, reserved.size())));
            }
            return;
        }
        int next = 1;
        for (Map.Entry<String, Integer> fluid : reserved.entrySet()) {
            int port = fluid.getValue();
            if (port == 0) {
                while (reserved.containsValue(next)) {
                    next++;
                }
                port = next++;
            }
            fluids.add(new Fluid(fluid.getKey(), isOutput, port - 1));
        }
    }

    private static Map<String, Double> solids(Map<String, Double> perCraft, double crafts, GameDataset dataset) {
        Map<String, Double> rates = new LinkedHashMap<>();
        perCraft.forEach((item, amount) -> {
            if (dataset.item(item).isSolid() && !item.equals(KEPT_IN_SILO)) {
                rates.put(item, amount * crafts);
            }
        });
        return rates;
    }

    /** Some of these machines. */
    RowTask part(String id, int count, double share) {
        return new RowTask(id, process, count, share, inputs, outputs, fluids, belts);
    }

    /** What one of several equal factories has to do. It needs whole machines, so together there may be a few more. */
    RowTask share(int parts) {
        int count = Math.ceilDiv(machines, parts);
        return part(nodeId, count, utilization * machines / (parts * count));
    }

    /** The same work with {@link #SPARE} machines, unless rounding up has already left some. */
    RowTask withSpare() {
        return withSpare(SPARE);
    }

    RowTask withSpare(double share) {
        int count = Math.max(machines, (int) Math.ceil(machines * utilization * (1 + share) - 1e-6));
        return part(nodeId, count, utilization * machines / count);
    }

    /** The same work with more machines, however little they have to do. */
    RowTask reinforced(double share) {
        int count = (int) Math.ceil(machines * (1 + share) - 1e-6);
        return count == machines ? this : part(nodeId, count, utilization * machines / count);
    }

    Machine machine() {
        return process.performance().machine();
    }

    int width() {
        return machine().size().get(0);
    }

    int height() {
        return machine().size().get(1);
    }

    double fullRate(String item, boolean isOutput) {
        return (isOutput ? outputs : inputs).getOrDefault(item, 0.0);
    }

    /** Of all machines together when none of them stops. */
    double peakRate(String item, boolean isOutput) {
        return fullRate(item, isOutput) * machines;
    }

    double plannedRate(String item, boolean isOutput) {
        return fullRate(item, isOutput) * utilization;
    }
}
