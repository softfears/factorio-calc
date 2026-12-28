package com.factorioplanner.item;

/** Anything that can be produced or consumed, including fluids, energy in MJ and units of research. */
public record Item(
        String id,
        String name,
        ItemType type,
        String group,
        Integer stackSize,
        Fuel fuel,
        Double spoilSeconds,
        IconPosition icon) {

    public boolean isFluid() {
        return type == ItemType.FLUID;
    }

    /** Travels on belts, as opposed to pipes and wires. */
    public boolean isSolid() {
        return type == ItemType.ITEM;
    }

    public boolean isEnergy() {
        return type == ItemType.ENERGY;
    }

    public boolean isResearch() {
        return type == ItemType.RESEARCH;
    }
}
