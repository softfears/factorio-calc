package com.factorioplanner.blueprint;

import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.production.BusDirection;
import com.factorioplanner.production.LogisticsSettings;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.production.ModuleSelection;
import com.factorioplanner.production.ProductionPlan;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;

import static com.factorioplanner.support.Datasets.SPACE_AGE;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;

class RecyclingLineTest {
    private static MachineSetup quality(String machine) {
        return new MachineSetup(machine, null, List.of(new ModuleSelection("quality-module-3", null, 4)), List.of());
    }

    private static BlueprintExporter.ExportedBlueprint checked(ProductionPlan plan, FactoryStyle style) {
        var export = ExportedGames.export(SPACE_AGE, plan, FactoryPart.ALL, style);
        var check = ConnectionCheck.of(SPACE_AGE, plan, export, new BlueprintDecoder().raw(export.text()));
        assertThat(check.state()).as(check.toString()).isEqualTo(ConnectionCheck.State.FINE);
        assertThat(export.omissions()).noneMatch(o -> o.machineId().equals("recycler"));
        return export;
    }

    @ParameterizedTest
    @EnumSource(BusDirection.class)
    void feedsStoneAndHolmiumToChemistryAndKeepsOverflow(BusDirection direction) {
        var plan = plan(SPACE_AGE).on("fulgora").perMinute("holmium-solution", 12).imported("scrap", "water")
                .logistics(new LogisticsSettings(null, null, null, null, null, null, null, direction)).conversion().build();
        var export = checked(plan, FactoryStyle.MAIN_BUS);
        assertThat(export.ports()).filteredOn(p -> p.isInput()).extracting(p -> p.itemId())
                .containsExactlyInAnyOrder("scrap", "water");
        assertThat(export.ports()).filteredOn(p -> !p.isInput()).extracting(p -> p.itemId())
                .contains("stone", "holmium-ore", "holmium-solution");
    }

    @Test
    void exportsAScrapOnlyFactory() {
        var plan = plan(SPACE_AGE).on("fulgora").perMinute("holmium-ore", 3).imported("scrap").conversion().build();
        var export = checked(plan, FactoryStyle.COMPACT);
        var entities = ExportedGames.json(export).path("entities");
        assertThat(entities.valueStream().filter(e -> e.path("name").asText().equals("recycler")).count()).isEqualTo(2);
        assertThat(export.ports()).filteredOn(p -> !p.isInput()).hasSize(12);
        assertThat(entities.valueStream().filter(e -> e.path("name").asText().equals("passive-provider-chest")).count()).isEqualTo(12);
        var overflows = entities.valueStream().filter(e -> e.path("name").asText().equals("splitter") && !e.has("filter")).toList();
        assertThat(overflows).hasSize(12).allSatisfy(splitter -> {
            assertThat(splitter.path("direction").asInt()).isZero();
            assertThat(splitter.path("output_priority").asText()).isEqualTo("right");
            double x = splitter.at("/position/x").asDouble();
            double y = splitter.at("/position/y").asDouble();
            assertThat(entities.valueStream()).anyMatch(e -> e.path("name").asText().equals("passive-provider-chest")
                    && e.at("/position/x").asDouble() == x - 0.5 && e.at("/position/y").asDouble() == y - 3);
            assertThat(entities.valueStream()).anyMatch(e -> e.path("name").asText().equals("bulk-inserter")
                    && e.at("/position/x").asDouble() == x - 0.5 && e.at("/position/y").asDouble() == y - 4
                    && e.path("direction").asInt() == 8);
            assertThat(entities.valueStream()).anyMatch(e -> e.path("name").asText().equals("transport-belt")
                    && e.at("/position/x").asDouble() == x - 0.5 && e.at("/position/y").asDouble() == y - 5
                    && e.path("direction").asInt() == 4);
            assertThat(entities.valueStream()).anyMatch(e -> e.path("name").asText().equals("transport-belt")
                    && e.at("/position/x").asDouble() == x + 0.5 && e.at("/position/y").asDouble() == y - 5
                    && e.path("direction").asInt() == 0);
        });
    }

    @Test
    void splitsLargeScrapDemandAcrossCopies() {
        var plan = plan(SPACE_AGE).on("fulgora").perMinute("holmium-ore", 60).imported("scrap").conversion().build();
        var export = checked(plan, FactoryStyle.MAIN_BUS);
        assertThat(export.copies()).isGreaterThan(1);
        var scrap = export.ports().stream().filter(p -> p.isInput() && p.itemId().equals("scrap")).findFirst().orElseThrow();
        assertThat(scrap.perSecond()).isLessThanOrEqualTo(15);
        assertThat(scrap.perSecond() * export.copies()).isCloseTo(100, org.assertj.core.data.Offset.offset(1e-5));
    }

    @Test
    void recoversAllGradesWithoutMixingTheNormalExits() {
        var plan = plan(SPACE_AGE).on("fulgora").perMinute("holmium-ore", 1).imported("scrap").conversion()
                .recipeSetup("scrap-recycling", quality("recycler")).build();
        var entities = ExportedGames.json(checked(plan, FactoryStyle.MAIN_BUS)).path("entities");
        assertThat(entities.valueStream().filter(e -> e.has("filter")).count()).isEqualTo(60);
        assertThat(entities.valueStream().filter(e -> e.path("name").asText().equals("passive-provider-chest")).count()).isEqualTo(60);
    }

    @Test
    void separatesHigherGradesOnTheFinishedGoodsBelt() {
        var plan = plan(SPACE_AGE).perMinute("iron-gear-wheel", 10).recipeSetup("iron-gear-wheel", quality("assembling-machine-3"))
                .imported("iron-plate").build();
        var export = checked(plan, FactoryStyle.MAIN_BUS);
        var filters = ExportedGames.json(export).path("entities").valueStream().filter(e -> e.has("filter"))
                .map(e -> e.at("/filter/quality").asText()).toList();
        assertThat(filters).containsExactlyInAnyOrder("uncommon", "rare", "epic", "legendary");
        assertThat(export.ports()).anyMatch(p -> !p.isInput() && p.itemId().equals("iron-gear-wheel"));
    }
}
