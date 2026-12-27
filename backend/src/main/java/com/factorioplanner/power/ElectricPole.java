package com.factorioplanner.power;

import com.factorioplanner.item.IconPosition;

/**
 * @param size           side in tiles
 * @param wireReach      longest wire to another pole of the same kind, between centres
 * @param supplyDistance reach of the powered square from the centre
 */
public record ElectricPole(String id, String name, int size, double wireReach, double supplyDistance, IconPosition icon) {
}
