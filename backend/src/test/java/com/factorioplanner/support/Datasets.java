package com.factorioplanner.support;

import com.factorioplanner.gamedata.DatasetReader;
import com.factorioplanner.gamedata.GameDataset;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The real datasets shipped with the application, loaded without Spring. */
public final class Datasets {

    public static final GameDataset SPACE_AGE;
    public static final GameDataset VANILLA_2;
    public static final GameDataset VANILLA_1;

    static {
        Map<String, JsonNode> files = new LinkedHashMap<>();
        List.of("space-age-2.1", "vanilla-2.1", "vanilla-1.1").forEach(id -> files.put(id, file(id)));
        Map<String, GameDataset> datasets = new DatasetReader().read(files);
        SPACE_AGE = datasets.get("space-age-2.1");
        VANILLA_2 = datasets.get("vanilla-2.1");
        VANILLA_1 = datasets.get("vanilla-1.1");
    }

    private Datasets() {
    }

    public static JsonNode file(String id) {
        try (InputStream in = Datasets.class.getResourceAsStream("/datasets/" + id + "/dataset.json")) {
            return new ObjectMapper().readTree(in);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
