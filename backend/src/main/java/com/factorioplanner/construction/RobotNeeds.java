package com.factorioplanner.construction;

import com.factorioplanner.logistics.Roboport;

import java.util.function.ToIntFunction;

/**
 * What a squeezed factory has to have room for besides its machines and belts.
 *
 * @param roboport stands everywhere in the factory
 * @param offers   how many kinds of items a factory has room to offer to the robots; the more, the better
 */
record RobotNeeds(Roboport roboport, ToIntFunction<CompactBuilder.Result> offers) {
}
