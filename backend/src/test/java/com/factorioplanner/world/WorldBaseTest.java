package com.factorioplanner.world;

import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.world.WorldBase.BaseSummary;
import com.factorioplanner.world.WorldBase.PackOutput;
import com.factorioplanner.world.WorldBase.Placement;
import com.factorioplanner.world.WorldBase.SpareItem;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.factorioplanner.blueprint.BlueprintTextTest.blueprint;
import static com.factorioplanner.blueprint.BlueprintTextTest.decode;
import static com.factorioplanner.blueprint.BlueprintTextTest.entity;
import static com.factorioplanner.blueprint.BlueprintTextTest.places;
import static com.factorioplanner.support.Datasets.VANILLA_2;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorldBaseTest {

    private static final Map<String, Integer> WORKS = Map.of("working", 100);
    private static final Map<String, Integer> FULL = Map.of("full_output", 100);
    private static final String BASE = blueprint(entity(1, "transport-belt", 0.5, 0.5) + "," + entity(2, "car", 5, 5), "");
    private static final String FACTORY = blueprint(entity(1, "lab", 1.5, 1.5) + "," + entity(2, "lab", 21.5, 9.5), "");
    private static final String[] MEADOW = {"..........", "..........", "..........", "..........", "..........", ".........."};

    private static WorldBase base(Worlds world) {
        return new WorldBase(VANILLA_2, world.build(), 0);
    }

    @Test
    void saysWhatTheBaseGivesAndWhatItCouldGive() {
        BaseSummary summary = base(new Worlds().recipe("automation-science-pack", 5, List.of("iron-gear-wheel"), List.of("automation-science-pack"))
                .recipe("iron-gear-wheel", 0.5, List.of("iron-plate"), List.of("iron-gear-wheel"))
                .machines(5, "assembling-machine-1", "automation-science-pack", WORKS, Map.of())
                .machines(1, "assembling-machine-1", "iron-gear-wheel", FULL, Map.of())
                .labs(2, null, WORKS, Map.of())
                .unlocked("automation-science-pack", "logistic-science-pack", "assembling-machine-1", "assembling-machine-2")).summary();
        assertThat(summary.packs()).containsExactly(new PackOutput("automation-science-pack", 60, true), new PackOutput("logistic-science-pack", 0, true));
        assertThat(summary.spare()).containsExactly(new SpareItem("iron-gear-wheel", 120));
        assertThat(summary.laboratories()).isEqualTo(2);
        assertThat(summary.assemblerId()).isEqualTo("assembling-machine-2");
        assertThat(summary.hasBlueprint()).isFalse();
        assertThat(summary.hasTerrain()).isFalse();
    }

    @Test
    void givesTheBaseWithoutCarsAndPavesAroundBuildings() {
        WorldBase base = base(new Worlds().blueprint(1, 2, BASE));
        JsonNode bare = decode(base.blueprint("Baza", null).text()).path("blueprint");
        assertThat(bare.path("entities")).hasSize(1);
        assertThat(bare.has("tiles")).isFalse();
        // The belt covers one tile, and two more are paved on every side.
        assertThat(decode(base.blueprint("Baza", "concrete").text()).at("/blueprint/tiles")).hasSize(25);
    }

    @Test
    void leavesTheShoreUnderOffshorePumpsBare() {
        WorldBase base = base(new Worlds().blueprint(1, 2, BASE).building("offshore-pump", "offshore-pump", 3, 2, 1, 2));
        // The pump keeps three tiles around it bare, from x = 0.
        assertThat(decode(base.blueprint("Baza", "concrete").text()).at("/blueprint/tiles")).hasSize(5);
    }

    @Test
    void putsTheFactoryOnFreeLandExactlyWhereItSays() {
        WorldBase base = base(new Worlds().machines(1, "assembling-machine-1", null, WORKS, Map.of()).blueprint(1, 2, BASE).terrain(-40, -24, MEADOW));
        Placement placed = base.place("Nowa", FACTORY, false, null, null);
        assertThat(placed.isFree()).isTrue();
        assertThat(placed.width()).isEqualTo(21);
        assertThat(places(decode(placed.blueprint().text()).path("blueprint")))
                .containsExactly("lab " + (placed.x() + 0.5) + " " + (placed.y() + 0.5), "lab " + (placed.x() + 20.5) + " " + (placed.y() + 8.5));

        Placement both = base.place("Nowa", FACTORY, true, null, new WorldCensus.Place(12, 13));
        assertThat(places(decode(both.blueprint().text()).path("blueprint"))).containsExactly("transport-belt 1.5 2.5", "lab 12.5 13.5", "lab 32.5 21.5");
        assertThat(both.blueprint().buildings()).isEqualTo(3);
    }

    @Test
    void explainsWhatIsMissing() {
        assertThatThrownBy(() -> base(new Worlds()).blueprint("Baza", null)).isInstanceOf(InvalidRequestException.class).hasMessageContaining("Wgraj go jeszcze raz");
        assertThatThrownBy(() -> base(new Worlds()).place("x", FACTORY, false, null, null)).isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Wgraj go jeszcze raz");
        assertThatThrownBy(() -> base(new Worlds().terrain(0, 0, "ww", "ww")).place("x", FACTORY, false, null, null))
                .isInstanceOf(InvalidRequestException.class).hasMessageContaining("wolnego miejsca");
    }
}
