package com.factorioplanner.logistics;

/**
 * @param load      used share of capacity; above 1 the element cannot keep up
 * @param elementId id of the item, recipe, or diagram element concerned
 */
public record Bottleneck(Type type, Severity severity, String elementId, double load, String message) {

    public enum Type {
        BELT, PIPE, INSERTER, MACHINE, SUPPLY, BLOCKED_OUTPUT
    }

    public enum Severity {
        INFO, WARNING, CRITICAL
    }
}
