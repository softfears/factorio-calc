package com.factorioplanner.machine;

/** @param multiplier factor for crafting speed and for beneficial module effects */
public record Quality(String id, String name, int level, double multiplier, double beaconPowerMultiplier, String color) {
}
