package com.factorioplanner.construction;

import com.factorioplanner.logistics.Inserter;

/**
 * An inserter beside every machine of a row.
 *
 * @param offset   tile along the machine, from its left edge
 * @param filterId the only item it may take, or {@code null}
 */
record RowInserter(Inserter inserter, RowSide side, int offset, boolean isOutput, String filterId) {
}
