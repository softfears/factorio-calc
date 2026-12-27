package com.factorioplanner.factory;

import com.factorioplanner.calculation.CalculationResult.Amount;
import com.factorioplanner.common.Violation;
import com.factorioplanner.logistics.Bottleneck;
import com.factorioplanner.production.MachineSetup;

import java.util.List;

/**
 * How the drawn factory really works: limited by its machines, belts, supplies and outlets.
 *
 * @param inserterWatts  part of the peak taken by inserters
 * @param generatedWatts what all drawn generators give when working without a break, on average over a day
 * @param accumulators   accumulators that solar panels and lightning collectors need to work around the clock
 */
public record LayoutAnalysis(
        List<NodeState> nodes,
        List<EdgeState> edges,
        List<TargetState> targets,
        List<Bottleneck> bottlenecks,
        List<Violation> violations,
        double averageElectricWatts,
        double peakElectricWatts,
        double inserterWatts,
        double generatedWatts,
        int accumulators,
        int machines) {

    public enum Status {
        /** Works within its limits. */
        OK,
        /** Works at full capacity while a target is missed. */
        BOTTLENECK,
        /** An input has no supply. */
        STARVED,
        /** A product has no outlet, which stops the machine. */
        BLOCKED,
        /** Nothing flows. */
        IDLE
    }

    /**
     * @param workingMachines machines busy on average
     * @param utilization     share of capacity in use
     * @param fullInputs      what all placed machines would take when working without a break
     * @param fullOutputs     what all placed machines would make when working without a break
     * @param accumulators    accumulators that these generators need, or zero
     * @param setup           equipment after filling in the plan's defaults; {@code null} without a machine
     */
    public record NodeState(
            String id, Status status, double workingMachines, double utilization, String machineId, double speed,
            double productivity, List<Amount> inputs, List<Amount> outputs, List<Amount> fullInputs, List<Amount> fullOutputs,
            double averageElectricWatts, int accumulators, MachineSetup setup) {
    }

    public record EdgeState(String id, double perSecond, double capacity, double utilization, Status status) {
    }

    public record TargetState(String nodeId, String itemId, double demanded, double delivered) {
    }
}
