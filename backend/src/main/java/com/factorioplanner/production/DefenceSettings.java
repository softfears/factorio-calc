package com.factorioplanner.production;

import com.factorioplanner.common.Lists;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Defence built around an exported factory.
 *
 * @param buildingIds turrets, mines and walls; without any the factory stays undefended
 * @param strength    how close together they stand
 * @param margin      free tiles between the factory and the defence, for example for a power plant
 */
public record DefenceSettings(@NotNull @Size(max = 50) List<String> buildingIds, Strength strength, @Min(MINIMUM_MARGIN) @Max(100) Integer margin) {

    /** A belt or a pipe has to come up from under the defence before it reaches the factory. */
    public static final int MINIMUM_MARGIN = 3;

    /** Room for a roboport. */
    private static final int DEFAULT_MARGIN = 6;

    /** @see #overlap */
    public enum Strength {
        LIGHT(2), NORMAL(3), HEAVY(5);

        private final int overlap;

        Strength(int overlap) {
            this.overlap = overlap;
        }

        /** How many turrets of one kind stand within the length of their range. */
        public int overlap() {
            return overlap;
        }
    }

    public DefenceSettings {
        buildingIds = Lists.copyOrEmpty(buildingIds);
        strength = strength == null ? Strength.NORMAL : strength;
        margin = margin == null ? DEFAULT_MARGIN : margin;
    }
}
