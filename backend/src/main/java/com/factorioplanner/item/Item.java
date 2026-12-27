package com.factorioplanner.item;

/** Anything that can be produced or consumed, including fluids. */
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
}
