package com.factorioplanner.factory;

import com.factorioplanner.common.Violation;

import java.util.List;

/**
 * A layout after an automatic change.
 *
 * @param addedNodeIds elements that were not there before; the client gives them positions
 * @param conflicts    locked values and targets that could not be kept, with the element's id as the path
 */
public record LayoutChange(FactoryLayout layout, List<String> addedNodeIds, List<Violation> conflicts) {
}
