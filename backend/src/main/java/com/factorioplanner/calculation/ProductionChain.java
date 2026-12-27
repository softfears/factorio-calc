package com.factorioplanner.calculation;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * All processes a plan may use, before their rates are known.
 *
 * @param processes in order of discovery, from the targets towards raw resources
 * @param raw       items that come from outside: raw resources and items the user imports
 * @param depth     distance of an item from the targets
 */
public record ProductionChain(List<Process> processes, Set<String> raw, Map<String, Integer> depth) {

    public Set<String> items() {
        return depth.keySet();
    }
}
