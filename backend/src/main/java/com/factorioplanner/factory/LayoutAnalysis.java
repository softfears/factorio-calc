package com.factorioplanner.factory;

import com.factorioplanner.calculation.CalculationResult.Amount;
import com.factorioplanner.common.Violation;
import com.factorioplanner.logistics.Bottleneck;

import java.util.List;

/** How the drawn factory really works: limited by its machines, belts, supplies and outlets. */
public record LayoutAnalysis(
        List<NodeState> nodes,
        List<EdgeState> edges,
        List<TargetState> targets,
        List<Bottleneck> bottlenecks,
        List<Violation> violations,
        double averageElectricWatts,
        double peakElectricWatts,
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
     */
    public record NodeState(
            String id, Status status, double workingMachines, double utilization, String machineId, double speed,
            double productivity, List<Amount> inputs, List<Amount> outputs, double averageElectricWatts) {
    }

    public record EdgeState(String id, double perSecond, double capacity, double utilization, Status status) {
    }

    public record TargetState(String nodeId, String itemId, double demanded, double delivered) {
    }
}
