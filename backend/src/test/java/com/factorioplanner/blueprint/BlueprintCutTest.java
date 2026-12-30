package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintCut.Square;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class BlueprintCutTest {

    /** Nothing stands in the middle of the second row. */
    private final BlueprintCut cut = new BlueprintCut(0, 0, BlueprintCut.SIZE,
            List.of(new Square(0, 0), new Square(1, 0), new Square(2, 0), new Square(0, 1), new Square(2, 1)), Map.of());

    @Test
    void everyPartSaysWhereItGoes() {
        assertThat(cut.squares()).extracting(cut::label).containsExactly("1 z 5: zacznij od tej części", "2 z 5: wklej na prawo od części 1",
                "3 z 5: wklej na prawo od części 2", "4 z 5: wklej pod częścią 1", "5 z 5: wklej pod częścią 3");
    }

    @Test
    void mapShowsAllParts() {
        assertThat(cut.map(new Square(2, 1))).isEqualTo("1  2  3\n4  -  [5]");
    }
}
