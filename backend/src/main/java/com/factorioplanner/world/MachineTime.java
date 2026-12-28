package com.factorioplanner.world;

import com.factorioplanner.world.WorldCensus.SeenMachine;

import java.util.Map;

/**
 * How one machine spent its time, as shares that add up to 1.
 *
 * @param blocked    its output was full
 * @param starved    an ingredient was missing
 * @param noPower    no electricity, or the part lost to low power
 * @param noFuel     burner machine without fuel
 * @param idle       switched off by the player or a circuit, or nothing to research
 * @param unprepared no recipe
 * @param depleted   a drill without ore
 */
record MachineTime(double working, double blocked, double starved, double noPower, double noFuel, double idle, double unprepared, double depleted) {

    static MachineTime of(SeenMachine machine) {
        double all = machine.status().values().stream().mapToInt(Integer::intValue).sum();
        if (all == 0) {
            return new MachineTime(0, 0, 0, 0, 0, 1, 0, 0);
        }
        double[] time = new double[8];
        for (Map.Entry<String, Integer> entry : machine.status().entrySet()) {
            double share = entry.getValue() / all;
            switch (entry.getKey()) {
                case "full_output", "waiting_for_space_in_destination", "full_burnt_result_output", "not_enough_space_in_output",
                     "waiting_to_launch_rocket", "waiting_for_space_in_platform_hub" -> time[1] += share;
                case "item_ingredient_shortage", "fluid_ingredient_shortage", "no_ingredients", "missing_science_packs", "missing_required_fluid",
                     "low_input_fluid", "no_input_fluid" -> time[2] += share;
                case "no_power", "not_plugged_in_electric_network", "frozen" -> time[3] += share;
                case "low_power" -> {
                    double satisfaction = machine.satisfaction() == null ? 0.5 : Math.clamp(machine.satisfaction(), 0, 1);
                    time[0] += share * satisfaction;
                    time[3] += share * (1 - satisfaction);
                }
                case "no_fuel" -> time[4] += share;
                case "disabled", "disabled_by_control_behavior", "disabled_by_script", "marked_for_deconstruction", "no_research_in_progress",
                     "recipe_not_researched", "recipe_is_parameter", "paused", "waiting_for_upgrade" -> time[5] += share;
                case "no_recipe" -> time[6] += share;
                case "no_minable_resources" -> time[7] += share;
                // Everything else is a stage of normal work, such as preparing a rocket.
                default -> time[0] += share;
            }
        }
        return new MachineTime(time[0], time[1], time[2], time[3], time[4], time[5], time[6], time[7]);
    }

    /** The largest part, for a color on the map. */
    String mostly() {
        double unpowered = noPower + noFuel;
        double unused = idle + unprepared + depleted;
        double most = Math.max(Math.max(working, blocked), Math.max(starved, Math.max(unpowered, unused)));
        return most == working ? "working" : most == unpowered ? "noPower" : most == starved ? "starved" : most == blocked ? "blocked" : "idle";
    }

    /** A machine that is mostly full loses nothing when an ingredient comes late from time to time. */
    boolean losesToShortage() {
        return starved > blocked;
    }
}
