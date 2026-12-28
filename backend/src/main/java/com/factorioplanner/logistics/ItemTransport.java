package com.factorioplanner.logistics;

/**
 * What it takes to move one item stream.
 *
 * @param kind         belt for items, pipe for fluids, wire for electricity, heat and research
 * @param beltId       {@code null} for pipes and wires
 * @param unitCapacity throughput of one belt or pipeline per second
 * @param required     theoretical number of belts or pipelines
 * @param built        number to place
 */
public record ItemTransport(Kind kind, String beltId, double unitCapacity, double required, int built) {

    public enum Kind {
        BELT, PIPE, WIRE
    }

    public double utilization() {
        return built == 0 ? 0 : required / built;
    }
}
