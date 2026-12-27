package com.factorioplanner;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
        change.putObject("settings").put("rateUnit", "PER_SECOND");
        send(put(url), change.toString()).andExpect(status().isOk());
        mvc.perform(get(url)).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Nowa nazwa"))
                .andExpect(jsonPath("$.settings.rateUnit").value("PER_SECOND"))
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

        send(post("/api/v1/projects/import"), file.toString().replace("\"formatVersion\":1", "\"formatVersion\":99"))
                .andExpect(status().isBadRequest());
        mvc.perform(delete(url));
        mvc.perform(delete("/api/v1/projects/" + imported.get("id").asText()));
    }

    @Test
    void documentsItself() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/projects/{id}/export']").exists());
    }
}
