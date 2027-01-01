package com.factorioplanner;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;

import static com.factorioplanner.blueprint.BlueprintTextTest.blueprint;
import static com.factorioplanner.blueprint.BlueprintTextTest.entity;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The whole application against a real PostgreSQL (DB_* variables, database created beforehand). */
@SpringBootTest
@AutoConfigureMockMvc
class PlannerApiIT {

    private static final String PLAN = """
            {"datasetId": "vanilla-2.1", "targets": [{"itemId": "electronic-circuit", "amount": 60, "unit": "PER_MINUTE"}]}""";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper json;

    private ResultActions send(MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private JsonNode read(ResultActions actions) throws Exception {
        return json.readTree(actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private JsonNode createProject(String name) throws Exception {
        return read(send(post("/api/v1/projects"), "{\"name\": \"" + name + "\", \"plan\": " + PLAN + "}").andExpect(status().isCreated()));
    }

    @Test
    void servesGameData() throws Exception {
        mvc.perform(get("/api/v1/datasets")).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem("space-age-2.1"))).andExpect(jsonPath("$", hasSize(3)));
        mvc.perform(get("/api/v1/datasets/space-age-2.1/icons")).andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/webp"));
        mvc.perform(get("/api/v1/datasets/vanilla-2.1/recipes/mine:iron-ore")).andExpect(status().isOk())
                .andExpect(jsonPath("$.machines", hasSize(2)));
        mvc.perform(get("/api/v1/datasets/vanilla-2.1/items/petroleum-gas")).andExpect(status().isOk())
                .andExpect(jsonPath("$.producedBy[*].id", hasItem("light-oil-cracking")));
        mvc.perform(get("/api/v1/datasets/vanilla-2.1/items/nothing")).andExpect(status().isNotFound());
    }

    @Test
    void calculatesAndAnalyzes() throws Exception {
        send(post("/api/v1/calculations"), PLAN).andExpect(status().isOk())
                .andExpect(jsonPath("$.steps[0].recipeId").value("electronic-circuit"))
                .andExpect(jsonPath("$.steps[0].machinesRequired", closeTo(0.6667, 0.0001)))
                .andExpect(jsonPath("$.steps[0].machinesBuilt").value(1));

        JsonNode layout = read(send(post("/api/v1/factory-layouts/generate"), PLAN).andExpect(status().isOk()));
        send(post("/api/v1/factory-layouts/analyze"), "{\"plan\": " + PLAN + ", \"layout\": " + layout + "}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.targets[0].delivered", closeTo(1, 1e-6)));
        send(post("/api/v1/factory-layouts/belts"), "{\"plan\": " + PLAN + ", \"layout\": " + layout + ", \"beltId\": \"fast-transport-belt\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.edges[0].beltId").value("fast-transport-belt"));
    }

    @Test
    void completesAndBalancesADrawing() throws Exception {
        String single = """
                {"nodes": [{"id": "a", "type": "MACHINES", "recipeId": "electronic-circuit", "machineCount": 2,
                  "lock": {}, "x": 0, "y": 0}], "edges": []}""";
        JsonNode completed = read(send(post("/api/v1/factory-layouts/complete"),
                "{\"plan\": " + PLAN + ", \"layout\": " + single + ", \"nodeIds\": [\"a\"], \"reuse\": true}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.layout.nodes[*].recipeId", hasItem("copper-cable"))));
        assertThat(completed.get("addedNodeIds")).isNotEmpty();

        send(post("/api/v1/factory-layouts/balance"), "{\"plan\": " + PLAN + ", \"layout\": " + completed.get("layout") + "}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.conflicts").isEmpty())
                .andExpect(jsonPath("$.layout.nodes[0].machineCount").value(2));

        send(post("/api/v1/factory-layouts/optimize"), "{\"plan\": " + PLAN + ", \"layout\": " + single + "}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.conflicts").isEmpty())
                .andExpect(jsonPath("$.addedNodeIds").isNotEmpty())
                .andExpect(jsonPath("$.layout.nodes[0].machineCount").value(2));
    }

    @Test
    void reportsErrorsInOneFormat() throws Exception {
        send(post("/api/v1/calculations"), PLAN.replace("60", "-5")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[0].path").value("targets[0].amount"));
        send(post("/api/v1/calculations"), PLAN.replace("electronic-circuit", "nothing")).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.violations[0].message", containsString("nothing")));
        send(post("/api/v1/calculations"), "{nonsense").andExpect(status().isBadRequest());
        send(post("/api/v1/calculations"), PLAN.replace("vanilla-2.1", "missing")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/projects/not-a-uuid")).andExpect(status().isBadRequest());
    }

    @Test
    void projectLifecycle() throws Exception {
        JsonNode created = createProject("Zielone układy");
        String url = "/api/v1/projects/" + created.get("id").asText();

        ObjectNode change = json.createObjectNode();
        change.put("version", created.get("version").asLong()).put("name", "Nowa nazwa").put("description", "opis");
        change.set("plan", created.get("plan"));
        change.set("layout", read(send(post("/api/v1/factory-layouts/generate"), PLAN)));
        ObjectNode settings = change.putObject("settings").put("rateUnit", "PER_SECOND");
        settings.putObject("base").put("worldId", created.get("id").asText()).put("surface", 1);
        send(put(url), change.toString()).andExpect(status().isOk());
        mvc.perform(get(url)).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Nowa nazwa"))
                .andExpect(jsonPath("$.settings.rateUnit").value("PER_SECOND"))
                .andExpect(jsonPath("$.settings.base.worldId").value(created.get("id").asText()))
                .andExpect(jsonPath("$.settings.base.surface").value(1))
                .andExpect(jsonPath("$.layout.nodes[0].recipeId").value("electronic-circuit"));

        send(put(url), change.toString()).andExpect(status().isConflict());

        JsonNode copy = read(mvc.perform(post(url + "/duplicate")).andExpect(status().isCreated()));
        assertThat(copy.get("id")).isNotEqualTo(created.get("id"));
        assertThat(copy.get("name").asText()).isEqualTo("Nowa nazwa (kopia)");

        mvc.perform(delete(url)).andExpect(status().isNoContent());
        mvc.perform(get(url)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/projects")).andExpect(jsonPath("$[*].id", hasItem(copy.get("id").asText())));
        mvc.perform(delete("/api/v1/projects/" + copy.get("id").asText())).andExpect(status().isNoContent());
    }

    /** The list is read without the drawings, by a query of its own. */
    @Test
    void theListHasTheTargetsOfAllPlanets() throws Exception {
        String vulcanus = PLAN.replace("vanilla-2.1", "space-age-2.1").replace("electronic-circuit", "iron-plate")
                .replace("\"targets\"", "\"planetId\": \"vulcanus\", \"targets\"");
        JsonNode created = read(send(post("/api/v1/projects"), "{\"name\": \"Dwie planety\", \"plan\": " + PLAN.replace("vanilla-2.1", "space-age-2.1")
                + ", \"otherFactories\": [{\"plan\": " + vulcanus + "}]}").andExpect(status().isCreated()));
        String url = "/api/v1/projects/" + created.get("id").asText();

        JsonNode first = read(mvc.perform(get("/api/v1/projects")).andExpect(status().isOk())).get(0);
        assertThat(first.get("id")).isEqualTo(created.get("id"));
        assertThat(first.get("updatedAt")).isEqualTo(created.get("updatedAt"));
        assertThat(first.get("datasetId").asText()).isEqualTo("space-age-2.1");
        assertThat(first.get("targets")).hasSize(2);
        assertThat(first.get("targets").get(0)).isEqualTo(created.at("/plan/targets/0"));
        assertThat(first.get("targets").get(1)).isEqualTo(created.at("/otherFactories/0/plan/targets/0"));
        mvc.perform(delete(url)).andExpect(status().isNoContent());
    }

    @Test
    void exportedFileCanBeImported() throws Exception {
        JsonNode created = createProject("Eksport / test");
        String url = "/api/v1/projects/" + created.get("id").asText();
        ResultActions export = mvc.perform(get(url + "/export")).andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString("attachment")));
        JsonNode file = read(export);
        assertThat(file.has("id")).isFalse();

        JsonNode imported = read(send(post("/api/v1/projects/import"), file.toString()).andExpect(status().isCreated()));
        assertThat(imported.get("plan")).isEqualTo(created.get("plan"));

        send(post("/api/v1/projects/import"), file.toString().replace("\"formatVersion\":2", "\"formatVersion\":99"))
                .andExpect(status().isBadRequest());
        mvc.perform(delete(url));
        mvc.perform(delete("/api/v1/projects/" + imported.get("id").asText()));
    }

    @Test
    void drawsAndKeepsAMainBus() throws Exception {
        String plan = PLAN.replace("electronic-circuit", "logistic-science-pack");
        JsonNode layout = read(send(post("/api/v1/factory-layouts/generate").param("arrangement", "MAIN_BUS"), plan)
                .andExpect(status().isOk()).andExpect(jsonPath("$.nodes[?(@.type == 'BUS')].itemId", hasItem("iron-plate"))));
        send(post("/api/v1/factory-layouts/analyze"), "{\"plan\": " + plan + ", \"layout\": " + layout + "}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.targets[0].delivered", closeTo(1, 1e-6)));

        ObjectNode project = json.createObjectNode().put("name", "Main bus");
        project.set("plan", json.readTree(plan));
        project.set("layout", layout);
        JsonNode saved = read(send(post("/api/v1/projects"), project.toString()).andExpect(status().isCreated()));
        assertThat(saved.get("layout")).isEqualTo(layout);
        mvc.perform(delete("/api/v1/projects/" + saved.get("id").asText())).andExpect(status().isNoContent());

        send(post("/api/v1/factory-layouts/generate").param("arrangement", "SPIRAL"), plan).andExpect(status().isBadRequest());
    }

    @Test
    void placesABlueprintFromTheGame() throws Exception {
        String furnaces = """
                {"blueprint": {"label": "Piece", "entities": [
                  {"name": "stone-furnace", "position": {"x": 1, "y": 1}}, {"name": "stone-furnace", "position": {"x": 3, "y": 1}}]}}""";
        ObjectNode request = json.createObjectNode().put("datasetId", "vanilla-2.1").put("text", furnaces);
        JsonNode group = read(send(post("/api/v1/blueprints/read"), request.toString()).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].label").value("Piece"))).at("/0/machines/0");
        assertThat(group.get("count").asInt()).isEqualTo(2);

        ObjectNode place = json.createObjectNode().put("text", furnaces).put("index", 0);
        place.set("plan", json.readTree(PLAN));
        place.putObject("recipes").put(group.get("id").asText(), "iron-plate");
        send(post("/api/v1/blueprints/place"), place.toString()).andExpect(status().isOk())
                .andExpect(content().string(containsString("\"recipeId\":\"iron-plate\"")));

        send(post("/api/v1/blueprints/place"), place.put("index", 5).toString()).andExpect(status().isUnprocessableEntity());
        send(post("/api/v1/blueprints/read"), request.put("text", "0abc").toString()).andExpect(status().isUnprocessableEntity());
    }

    @Test
    void exportsTheDrawnFactoryToTheGame() throws Exception {
        ObjectNode request = json.createObjectNode().put("name", "Moja fabryka");
        request.set("plan", json.readTree(PLAN));
        request.set("layout", read(send(post("/api/v1/factory-layouts/generate"), PLAN)));
        JsonNode exported = read(send(post("/api/v1/blueprints/export"), request.toString()).andExpect(status().isOk())
                .andExpect(jsonPath("$.content.label").value("Moja fabryka"))
                .andExpect(jsonPath("$.ports[?(@.isInput == false)].itemId").value("electronic-circuit"))
                .andExpect(jsonPath("$.omissions[*].reason").value(hasItem("NEEDS_PLACE"))));

        ObjectNode back = json.createObjectNode().put("datasetId", "vanilla-2.1").put("text", exported.get("text").asText());
        send(post("/api/v1/blueprints/read"), back.toString()).andExpect(status().isOk()).andExpect(jsonPath("$[0].label").value("Moja fabryka"));

        send(post("/api/v1/blueprints/export"), request.put("part", "WITHOUT_SMELTING").toString()).andExpect(status().isOk())
                .andExpect(jsonPath("$.ports[?(@.isInput == true)].itemId").value(hasItem("iron-plate")));

        request.set("layout", json.readTree("{\"nodes\": [], \"edges\": []}"));
        send(post("/api/v1/blueprints/export"), request.toString()).andExpect(status().isUnprocessableEntity());
    }

    @Test
    void returnsEffectiveLayoutFromTheAutomaticExport() throws Exception {
        ObjectNode request = json.createObjectNode().put("name", "Automatyczny układ").put("optimizeLayout", true);
        request.set("plan", json.readTree(PLAN));
        request.set("layout", read(send(post("/api/v1/factory-layouts/generate"), PLAN)));
        JsonNode result = read(send(post("/api/v1/blueprints/export"), request.toString()).andExpect(status().isOk())
                .andExpect(jsonPath("$.layoutSearch.smelting").isString())
                .andExpect(jsonPath("$.layoutSearch.compactness").isString())
                .andExpect(jsonPath("$.ports[?(@.isInput == false)].itemId").value("electronic-circuit")));
        assertThat(result.path("layoutSearch").path("tried").asInt()).isGreaterThan(1);
        assertThat(result.path("check").path("state").asText()).isEqualTo("FINE");
    }

    @Test
    void exportsTheRequestedPowerPlantThroughTheApi() throws Exception {
        ObjectNode powered = (ObjectNode) json.readTree(PLAN);
        powered.putObject("power").put("sourceId", "nuclear").put("coverFactory", true);
        ObjectNode request = json.createObjectNode().put("name", "Fabryka z elektrownią").put("includePower", true);
        request.set("plan", powered);
        request.set("layout", read(send(post("/api/v1/factory-layouts/generate"), powered.toString())));
        send(post("/api/v1/blueprints/export"), request.toString()).andExpect(status().isOk())
                .andExpect(jsonPath("$.content.drawing[*].name").value(hasItem("nuclear-reactor")))
                .andExpect(jsonPath("$.content.drawing[*].name").value(hasItem("heat-exchanger")))
                .andExpect(jsonPath("$.content.drawing[*].name").value(hasItem("steam-turbine")));
        JsonNode without = read(send(post("/api/v1/blueprints/export"), request.put("includePower", false).toString())
                .andExpect(status().isOk()));
        assertThat(without.path("content").path("drawing").valueStream().map(e -> e.path("name").asText()).toList())
                .doesNotContain("nuclear-reactor");
        send(post("/api/v1/blueprints/export"), request.put("includePower", true).put("part", "SMELTING").toString())
                .andExpect(status().isUnprocessableEntity());
    }

    /** A drawing with a bus is built with one unless the player wants a compact factory. */
    @Test
    void drawingDecidesWhetherTheFactoryHasABus() throws Exception {
        ObjectNode request = json.createObjectNode().put("name", "Main bus");
        request.set("plan", json.readTree(PLAN));
        request.set("layout", read(send(post("/api/v1/factory-layouts/generate").param("arrangement", "MAIN_BUS"), PLAN)));

        String drawn = export(request);
        String compact = export(request.put("style", "COMPACT"));
        assertThat(drawn).isEqualTo(export(request.put("style", "MAIN_BUS"))).isNotEqualTo(compact);

        send(post("/api/v1/blueprints/export"), request.put("style", "ROUND").toString()).andExpect(status().isBadRequest());
    }

    private String export(ObjectNode request) throws Exception {
        return read(send(post("/api/v1/blueprints/export"), request.toString()).andExpect(status().isOk())).get("text").asText();
    }

    @Test
    void documentsItself() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/projects/{id}/export']").exists());
    }

    @Test
    void designsAPowerPlant() throws Exception {
        mvc.perform(get("/api/v1/power-plants/choices").param("datasetId", "space-age-2.1")).andExpect(jsonPath("$[0].sources[0].sourceId").value("steam"));
        String order = "{\"datasetId\": \"vanilla-2.1\", \"sourceId\": \"steam\", \"megawatts\": %s}";
        send(post("/api/v1/power-plants"), order.formatted(10)).andExpect(status().isOk())
                .andExpect(jsonPath("$.watts").value(10.8e6)).andExpect(jsonPath("$.blueprint.text", containsString("0e")));
        send(post("/api/v1/power-plants"), order.formatted(-1)).andExpect(status().isBadRequest());
    }

    @Test
    void exportsTheWholeNuclearHeatChain() throws Exception {
        send(post("/api/v1/power-plants"), """
                {"datasetId": "vanilla-2.1", "sourceId": "nuclear", "megawatts": 150}
                """).andExpect(status().isOk())
                .andExpect(jsonPath("$.blueprint.content.machines[*].machineId", hasItem("nuclear-reactor")))
                .andExpect(jsonPath("$.blueprint.content.others[*].name", hasItem("heat-pipe")))
                .andExpect(jsonPath("$.blueprint.content.machines[*].machineId", hasItem("heat-exchanger")))
                .andExpect(jsonPath("$.blueprint.content.machines[*].machineId", hasItem("steam-turbine")))
                .andExpect(jsonPath("$.blueprint.ports[*].itemId", hasItem("water")));
    }

    @Test
    void reviewsAWorldFromTheExportMod() throws Exception {
        String lamp = blueprint(entity(1, "small-lamp", 0.5, 0.5), "");
        String census = """
                {"blueprints": [{"surface": 0, "x": 10, "y": 10, "text": "%s", "vehicles": {}}],
                 "terrains": [{"surface": 0, "x": 0, "y": 0, "cell": 8, "rows": ["......", "......", "......", "......", "......", "......"]}], "format": 1, "gameVersion": "2.1.28", "mods": {"base": "2.1.28"}, "seconds": 600, "playedSeconds": 3600, "samples": 10,
                 "surfaces": [{"name": "nauvis", "planet": "nauvis"}], "names": {}, "drawing": {},
                 "recipes": {"iron-gear-wheel": {"seconds": 0.5, "ingredients": [{"name": "iron-plate", "amount": 2}], "products": [{"name": "iron-gear-wheel", "amount": 1}]}},
                 "machines": [{"surface": 0, "name": "assembling-machine-1", "type": "assembling-machine", "recipe": "iron-gear-wheel", "speed": 0.5,
                   "width": 3, "height": 3, "status": {"item_ingredient_shortage": 10}, "missing": {"iron-plate": 10}}]}""".formatted(lamp);
        JsonNode world = read(mvc.perform(multipart("/api/v1/worlds").file(new MockMultipartFile("file", "Mój świat.json", null, census.getBytes(StandardCharsets.UTF_8))))
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.stage").value("DONE")).andExpect(jsonPath("$.name").value("Mój świat")));
        String path = "/api/v1/worlds/" + world.get("id").asText();

        mvc.perform(get("/api/v1/worlds")).andExpect(jsonPath("$[*].id", hasItem(world.get("id").asText())));
        mvc.perform(get(path + "/review")).andExpect(status().isOk()).andExpect(jsonPath("$.datasetId").value("vanilla-2.1"))
                .andExpect(jsonPath("$.surfaces[0].findings[0].kind").value("NOT_PRODUCED"));
        mvc.perform(get(path + "/map")).andExpect(jsonPath("$.machines[0].state").value("starved"));
        mvc.perform(get(path + "/plan?surface=0")).andExpect(jsonPath("$.layout.nodes[*].recipeId", hasItem("iron-gear-wheel")));
        mvc.perform(get(path + "/plan?surface=1")).andExpect(status().isNotFound());
        mvc.perform(get(path + "/power")).andExpect(jsonPath("$.datasetId").value("vanilla-2.1")).andExpect(jsonPath("$.places[0].missingWatts").exists());
        mvc.perform(get(path + "/base?surface=0")).andExpect(jsonPath("$.hasBlueprint").value(true)).andExpect(jsonPath("$.hasTerrain").value(true));
        mvc.perform(get(path + "/base?surface=1")).andExpect(status().isNotFound());
        mvc.perform(get(path + "/blueprint?surface=0&flooring=concrete")).andExpect(jsonPath("$.buildings").value(1));
        String factory = json.createObjectNode().put("surface", 0).put("name", "Nowa").put("text", lamp).put("withBase", true).toString();
        send(post(path + "/placement"), factory).andExpect(status().isOk()).andExpect(jsonPath("$.isFree").value(true)).andExpect(jsonPath("$.blueprint.buildings").value(2));
        send(post(path + "/placement"), factory.replace(lamp, "broken")).andExpect(status().isUnprocessableEntity());
        mvc.perform(delete(path)).andExpect(status().isNoContent());
        mvc.perform(get(path + "/review")).andExpect(status().isNotFound());
        mvc.perform(multipart("/api/v1/worlds").file(new MockMultipartFile("file", "photo.zip", null, new byte[]{1, 2, 3})))
                .andExpect(status().isUnprocessableEntity());
    }
}
