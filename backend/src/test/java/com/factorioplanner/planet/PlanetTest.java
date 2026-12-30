package com.factorioplanner.planet;

import com.factorioplanner.calculation.CalculationResult;
import com.factorioplanner.calculation.CalculationResult.ItemBalance;
import com.factorioplanner.calculation.CalculationResult.Step;
import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.item.Item;
import com.factorioplanner.production.RecipeSelector;
import com.factorioplanner.support.Plans;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static com.factorioplanner.support.Datasets.SPACE_AGE;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;

class PlanetTest {

    private static CalculationResult on(String planet, String item) {
        return calculate(plan(SPACE_AGE).on(planet).perMinute(item, 60));
    }

    private static CalculationResult calculate(Plans plan) {
        return new ProductionCalculator().calculate(SPACE_AGE, plan.build());
    }

    private static List<String> recipes(CalculationResult result) {
        return result.steps().stream().map(Step::recipeId).toList();
    }

    private static List<String> deliveries(CalculationResult result) {
        return result.items().stream().filter(i -> i.imported() > 0).map(ItemBalance::itemId).toList();
    }

    @Test
    void metalsOfVulcanusComeFromLava() {
        CalculationResult result = on("vulcanus", "metallurgic-science-pack");
        assertThat(recipes(result)).contains("pump:lava", "molten-copper-from-lava").doesNotContain("mine:iron-ore");
        assertThat(deliveries(result)).isEmpty();
    }

    @Test
    void fulgoraLivesOnScrap() {
        CalculationResult result = on("fulgora", "electromagnetic-science-pack");
        assertThat(recipes(result)).contains("mine:scrap", "scrap-recycling");
        assertThat(deliveries(result)).isEmpty();
    }

    @Test
    void glebaGrowsItsMetals() {
        CalculationResult result = on("gleba", "iron-plate");
        assertThat(recipes(result)).contains("iron-bacteria-cultivation", "spoil:iron-bacteria");
        assertThat(deliveries(result)).isEmpty();
    }

    @Test
    void woodOnNauvisComesFromTreesAndNotFromAFarm() {
        CalculationResult result = on("nauvis", "small-electric-pole");
        assertThat(deliveries(result)).containsExactly("wood");
        assertThat(result.steps()).extracting(Step::machineId).doesNotContain("agricultural-tower", "biochamber");
        assertThat(result.notices()).extracting(CalculationResult.Notice::code).doesNotContain("OFF_PLANET_SUPPLY");
    }

    @Test
    void machineFromAnotherPlanetIsUsedOnlyWhenChosen() {
        Plans seeds = plan(SPACE_AGE).on("nauvis").perMinute("tree-seed", 60);
        assertThat(calculate(seeds).steps()).extracting(Step::machineId).contains("assembling-machine-2").doesNotContain("biochamber");
        assertThat(calculate(seeds.machine("organic", "biochamber")).steps()).extracting(Step::machineId).contains("biochamber");
        assertThat(on("gleba", "jelly").steps()).extracting(Step::machineId).contains("biochamber");
    }

    /** Except for what only a machine from elsewhere can make, which someone has to ask for by name. */
    @Test
    void nothingOnNauvisNeedsMachinesFromOtherPlanetsByItself() {
        Set<String> foreign = Set.of("agricultural-tower", "big-mining-drill", "biochamber", "captive-biter-spawner", "cryogenic-plant",
                "electromagnetic-plant", "foundry", "recycler");
        Planet nauvis = SPACE_AGE.findPlanet("nauvis").orElseThrow();
        RecipeSelector recipes = new RecipeSelector(SPACE_AGE, plan(SPACE_AGE).on("nauvis").build());
        List<String> needing = SPACE_AGE.content().items().stream().map(Item::id)
                .filter(i -> !nauvis.imports().contains(i) && recipes.recipeFor(i, false) != null)
                .filter(i -> on("nauvis", i).steps().stream().anyMatch(s -> foreign.contains(s.machineId()))).toList();
        assertThat(needing).containsExactlyInAnyOrder("biter-egg", "productivity-module-3");
    }

    @Test
    void aquiloTakesFinishedMetalsInsteadOfOre() {
        CalculationResult result = on("aquilo", "cryogenic-science-pack");
        assertThat(recipes(result)).contains("cryogenic-science-pack", "lithium");
        assertThat(deliveries(result)).containsExactly("holmium-plate");
        assertThat(result.notices()).extracting(CalculationResult.Notice::code).contains("OFF_PLANET_SUPPLY");
    }

    @Test
    void platformSmeltsAsteroidsInElectricFurnaces() {
        CalculationResult result = on("shattered-planet", "iron-plate");
        assertThat(deliveries(result)).containsExactly("metallic-asteroid-chunk");
        assertThat(result.steps()).filteredOn(s -> s.recipeId().equals("iron-plate")).singleElement()
                .extracting(Step::machineId).isEqualTo("electric-furnace");
        assertThat(result.notices()).extracting(CalculationResult.Notice::code).doesNotContain("OFF_PLANET_SUPPLY");
    }

    @Test
    void recipeChosenForTheWrongPlanetIsReported() {
        CalculationResult result = calculate(plan(SPACE_AGE).on("vulcanus").perMinute("iron-ore", 60).recipe("iron-ore", "mine:iron-ore"));
        assertThat(result.notices()).extracting(CalculationResult.Notice::code).contains("WRONG_PLANET");
    }

    @Test
    void planWithoutAPlanetMixesAllOfThem() {
        assertThat(recipes(calculate(plan(SPACE_AGE).perMinute("tungsten-plate", 60)))).contains("mine:tungsten-ore", "mine:iron-ore");
    }
}
