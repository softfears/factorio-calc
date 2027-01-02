package com.factorioplanner.blueprint;

import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.production.BeaconSelection;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.production.ModuleSelection;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.factorioplanner.support.Datasets.SPACE_AGE;
import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;

class ProductionBlockTest {
    @Test
    void platformRequestsOnlyApplyToSpaceAgeSilos() {
        for (var dataset : List.of(SPACE_AGE, VANILLA_2)) {
            var plan = plan(dataset).perMinute("rocket-part", 20)
                    .imported("low-density-structure", "rocket-fuel", "processing-unit").build();
            var export = ExportedGames.export(dataset, plan, FactoryPart.ALL, FactoryStyle.MAIN_BUS);
            var silos = ExportedGames.json(export).path("entities").valueStream()
                    .filter(e -> e.path("name").asText().equals("rocket-silo")).toList();
            assertThat(silos).isNotEmpty().allMatch(e -> e.path("use_transitional_requests").asBoolean(false) == (dataset == SPACE_AGE));
        }
    }

    @Test
    void buildsPoweredBeaconWithRequestedModules() {
        var beacon = new BeaconSelection("beacon", null, 1, 1, List.of(new ModuleSelection("speed-module-3", null, 2)));
        var plan = plan(SPACE_AGE).perMinute("iron-gear-wheel", 20).imported("iron-plate")
                .recipeSetup("iron-gear-wheel", new MachineSetup("assembling-machine-3", null, null, List.of(beacon))).build();
        var export = ExportedGames.export(SPACE_AGE, plan, FactoryPart.ALL, FactoryStyle.MAIN_BUS);
        var beacons = ExportedGames.json(export).path("entities").valueStream()
                .filter(e -> e.path("name").asText().equals("beacon")).toList();
        assertThat(beacons).singleElement().satisfies(e -> assertThat(e.at("/items/0/id/name").asText()).isEqualTo("speed-module-3"));
        var check = ConnectionCheck.of(SPACE_AGE, plan, export, new BlueprintDecoder().raw(export.text()));
        assertThat(check.state()).as(check.toString()).isEqualTo(ConnectionCheck.State.FINE);
    }
}
