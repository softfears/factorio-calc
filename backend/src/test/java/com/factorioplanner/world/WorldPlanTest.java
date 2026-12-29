package com.factorioplanner.world;

import com.factorioplanner.blueprint.BlueprintImporter;
import com.factorioplanner.factory.LayoutAnalyzer;
import com.factorioplanner.factory.LayoutNode;
import com.factorioplanner.world.WorldPlan.PlannedWorld;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.factorioplanner.support.Datasets.VANILLA_2;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

class WorldPlanTest {

    private static final Map<String, Integer> WORKS = Map.of("working", 100);
    private final WorldPlan planner = new WorldPlan(new BlueprintImporter(new LayoutAnalyzer()));
    private final WorldCensus census = new Worlds().machines(3, "assembling-machine-2", "iron-gear-wheel", WORKS, Map.of())
            .machines(8, "stone-furnace", "iron-plate", WORKS, Map.of()).machines(2, "assembling-machine-2", "from-a-mod", WORKS, Map.of())
            .unlocked("transport-belt", "fast-transport-belt", "inserter", "assembling-machine-1", "assembling-machine-2").level("mining-productivity-2", 2).build();

    @Test
    void takesWhatThePlayerHasUnlocked() {
        PlannedWorld planned = planner.settings(VANILLA_2, census, 0);
        assertThat(planned.plan().logistics().beltId()).isEqualTo("fast-transport-belt");
        assertThat(planned.plan().logistics().inserterId()).isEqualTo("inserter");
        assertThat(planned.plan().researchLevels()).containsEntry("mining-productivity", 2);
        assertThat(planned.plan().researchLevels()).as("not researched").containsEntry("lab-research-speed", 0);
        assertThat(planned.plan().machineChoices()).containsEntry("crafting", "assembling-machine-2");
        assertThat(planned.layout()).isNull();
    }

    @Test
    void drawsMachinesByRecipeAndConnectsThem() {
        PlannedWorld planned = planner.draw(VANILLA_2, census, 0);
        assertThat(planned.layout().nodes()).filteredOn(n -> n.recipeId() != null).extracting(LayoutNode::recipeId, LayoutNode::machineCount)
                .containsExactlyInAnyOrder(tuple("iron-gear-wheel", 3), tuple("iron-plate", 8));
        assertThat(planned.layout().edges()).anyMatch(e -> "iron-plate".equals(e.itemId()));
        assertThat(planned.warnings()).isEqualTo(List.of("Pominięto maszyny, których receptur nie ma w danych gry: 2."));
    }
}
