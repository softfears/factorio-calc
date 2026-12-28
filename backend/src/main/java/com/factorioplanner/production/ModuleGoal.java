package com.factorioplanner.production;

/** What the modules that the program chooses by itself are for. */
public enum ModuleGoal {
    /** Every machine gets what helps most in its place. */
    AUTO,
    /** Speed modules wherever they save a machine. */
    FEWER_MACHINES,
    /** Efficiency modules. */
    LESS_POWER,
    /** Productivity modules wherever the recipe allows them. */
    FEWER_RESOURCES
}
