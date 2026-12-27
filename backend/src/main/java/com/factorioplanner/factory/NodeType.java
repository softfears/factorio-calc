package com.factorioplanner.factory;

/**
 * SOURCE delivers an item from outside, MACHINES run one recipe, SINK takes an item away. BUS is one item of a main
 * bus: parallel belts or pipes that everybody connected to them shares.
 */
public enum NodeType {
    SOURCE, MACHINES, SINK, BUS
}
