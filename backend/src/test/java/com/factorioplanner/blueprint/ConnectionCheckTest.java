package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.blueprint.ConnectionCheck.State;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.simulation.ConnectionFault;
import com.factorioplanner.simulation.ConnectionFault.Kind;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;

class ConnectionCheckTest {

    private static final ProductionPlan PLAN = plan(VANILLA_2).machine("crafting", "assembling-machine-2").perMinute("automation-science-pack", 30).build();
    private static final ExportedBlueprint EXPORTED = ExportedGames.compact(VANILLA_2, PLAN);

    @Test
    void aFactoryThatIsConnectedIsFine() {
        ConnectionCheck check = ConnectionCheck.of(VANILLA_2, PLAN, EXPORTED, ExportedGames.json(EXPORTED));

        assertThat(check.state()).isEqualTo(State.FINE);
        assertThat(check.faults()).isEmpty();
        assertThat(check.machines()).isEqualTo(EXPORTED.content().machines().stream().mapToInt(BlueprintContent.MachineGroup::count).sum());
    }

    @Test
    void machinesWithoutAnIngredientAreFoundWhereThePreviewShowsThem() {
        JsonNode blueprint = ExportedGames.json(EXPORTED);
        blueprint.path("entities").forEach(e -> {
            if (e.path("recipe").asText().equals("iron-gear-wheel")) {
                ((ObjectNode) e).put("recipe", "pipe");
            }
        });

        ConnectionCheck check = ConnectionCheck.of(VANILLA_2, PLAN, EXPORTED, blueprint);

        assertThat(check.state()).isEqualTo(State.FAULTY);
        assertThat(check.faults()).extracting(ConnectionFault::kind).containsOnly(Kind.LACKS_INGREDIENTS);
        assertThat(check.faults()).allSatisfy(f -> {
            assertThat(f.recipeId()).isEqualTo("automation-science-pack");
            assertThat(f.items()).containsExactly("iron-gear-wheel");
            assertThat(EXPORTED.content().drawing()).anySatisfy(e -> {
                assertThat(e.name()).isEqualTo(f.machineId());
                assertThat((int) e.x()).isEqualTo(f.x());
                assertThat((int) e.y()).isEqualTo(f.y());
            });
        });
    }

    /** Checked in Factorio 2.1.28: 320 tiles in a row work, 321 do not. */
    @Test
    void aPipeThatIsTooLongIsFound() {
        assertThat(ConnectionCheck.of(VANILLA_2, PLAN, EXPORTED, withPipe(320)).state()).isEqualTo(State.FINE);

        ConnectionCheck check = ConnectionCheck.of(VANILLA_2, PLAN, EXPORTED, withPipe(321));

        assertThat(check.state()).isEqualTo(State.FAULTY);
        assertThat(check.faults()).extracting(ConnectionFault::kind).containsExactly(Kind.PIPE_TOO_LONG);
    }

    private static JsonNode withPipe(int length) {
        JsonNode blueprint = ExportedGames.json(EXPORTED);
        for (int i = 0; i < length; i++) {
            ((ArrayNode) blueprint.path("entities")).addObject().put("name", "pipe").putObject("position").put("x", 500.5 + i).put("y", 500.5);
        }
        return blueprint;
    }

    /** The export must not fail because of the check. */
    @Test
    void overlappingBuildingsAreFaultyWithADiagnostic() {
        JsonNode blueprint = ExportedGames.json(EXPORTED);
        ((ArrayNode) blueprint.path("entities")).add(((ObjectNode) blueprint.path("entities").get(0)).deepCopy());

        ConnectionCheck check = ConnectionCheck.of(VANILLA_2, PLAN, EXPORTED, blueprint);
        assertThat(check.state()).isEqualTo(State.FAULTY);
        assertThat(check.diagnostic()).contains("overlap");
        assertThat(check.machines()).isPositive();
    }

    @Test
    void internalChestBufferRequiresRealGameVerification() {
        JsonNode blueprint = ExportedGames.json(EXPORTED);
        ArrayNode entities = (ArrayNode) blueprint.path("entities");
        entities.addObject().put("name", "steel-chest").putObject("position").put("x", 500.5).put("y", 500.5);
        entities.addObject().put("name", "fast-inserter").put("direction", 4)
                .putObject("position").put("x", 501.5).put("y", 500.5);
        entities.addObject().put("name", "steel-chest").putObject("position").put("x", 502.5).put("y", 500.5);

        ConnectionCheck check = ConnectionCheck.of(VANILLA_2, PLAN, EXPORTED, blueprint);
        assertThat(check.state()).isEqualTo(State.UNKNOWN);
        assertThat(check.diagnostic()).contains("bufor skrzyni");

        // The same unsupported chest cannot conceal a genuinely absent building.
        entities.remove(entities.size() - 3);
        assertThat(ConnectionCheck.of(VANILLA_2, PLAN, EXPORTED, blueprint).state()).isEqualTo(State.FAULTY);
    }

    @Test
    void beaconsWithoutModulesAreCounted() {
        JsonNode blueprint = ExportedGames.json(EXPORTED);
        ((ArrayNode) blueprint.path("entities")).addObject().put("name", "beacon").putObject("position").put("x", 500.5).put("y", 500.5);

        assertThat(ConnectionCheck.of(VANILLA_2, PLAN, EXPORTED, blueprint).emptyBeacons()).isEqualTo(1);
    }
}
