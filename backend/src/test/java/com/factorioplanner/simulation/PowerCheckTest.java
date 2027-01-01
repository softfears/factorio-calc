package com.factorioplanner.simulation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static com.factorioplanner.support.Datasets.VANILLA_2;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PowerCheckTest {
    private static JsonNode blueprint(String wires) throws Exception {
        return new ObjectMapper().readTree("""
                {"entities":[
                  {"entity_number":1,"name":"medium-electric-pole","position":{"x":0.5,"y":0.5}},
                  {"entity_number":2,"name":"power-switch","position":{"x":3,"y":1}},
                  {"entity_number":3,"name":"medium-electric-pole","position":{"x":6.5,"y":0.5}}
                ],"wires":%s}
                """.formatted(wires));
    }

    private static void check(JsonNode blueprint) {
        new PowerCheck(VANILLA_2, new BlueprintGrid(VANILLA_2, blueprint, 4)).run(blueprint);
    }

    @Test
    void startupSwitchCanConnectBothGrids() throws Exception {
        JsonNode blueprint = blueprint("[[1,5,2,5],[2,6,3,5]]");
        assertThatCode(() -> check(blueprint)).doesNotThrowAnyException();
    }

    @Test
    void circuitWireCannotReplaceCopper() throws Exception {
        JsonNode blueprint = blueprint("[[1,5,2,5],[2,1,3,1]]");
        assertThatThrownBy(() -> check(blueprint)).isInstanceOf(BrokenBlueprintException.class)
                .hasMessageContaining("missing copper");
    }
}
