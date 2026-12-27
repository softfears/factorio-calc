package com.factorioplanner.gamedata;

import com.factorioplanner.common.NotFoundException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Datasets shipped with the application plus those found in the configured folder. */
@Component
public class DatasetRegistry {

    private static final Logger log = LoggerFactory.getLogger(DatasetRegistry.class);
    private static final String BUILT_IN = "classpath:/datasets/*/dataset.json";

    private final Map<String, GameDataset> datasets;
    private final Map<String, Resource> icons = new LinkedHashMap<>();

    public DatasetRegistry(DatasetProperties properties, ObjectMapper mapper) throws IOException {
        Map<String, JsonNode> files = new LinkedHashMap<>();
        for (Resource resource : resources(properties)) {
            try (InputStream in = resource.getInputStream()) {
                JsonNode content = mapper.readTree(in);
                String id = content.path("id").asText();
                if (id.isEmpty() || files.put(id, content) != null) {
                    throw new InvalidDatasetException("Brakujące lub powtórzone id zestawu danych: " + resource.getDescription());
                }
                Resource sheet = resource.createRelative("icons.webp");
                if (sheet.exists()) {
                    icons.put(id, sheet);
                }
            }
        }
        this.datasets = new DatasetReader().read(files);
        // A mod without its own sprite sheet uses the one of its base.
        files.forEach((id, content) -> {
            for (String base = id; base != null && !icons.containsKey(id); base = files.get(base).path("extends").asText(null)) {
                if (icons.containsKey(base)) {
                    icons.put(id, icons.get(base));
                }
            }
        });
        log.info("Loaded datasets: {}", datasets.keySet());
    }

    private static List<Resource> resources(DatasetProperties properties) throws IOException {
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        List<Resource> resources = new ArrayList<>(Arrays.asList(resolver.getResources(BUILT_IN)));
        if (properties.directory() != null && !properties.directory().isBlank()) {
            Path directory = Path.of(properties.directory());
            if (!Files.isDirectory(directory)) {
                throw new InvalidDatasetException("Folder zestawów danych nie istnieje: " + directory);
            }
            resources.addAll(Arrays.asList(resolver.getResources(directory.toUri() + "*/dataset.json")));
        }
        return resources;
    }

    public Collection<GameDataset> all() {
        return datasets.values();
    }

    public GameDataset get(String id) {
        GameDataset dataset = datasets.get(id);
        if (dataset == null) {
            throw new NotFoundException("Nie ma zestawu danych: " + id);
        }
        return dataset;
    }

    public Resource icons(String id) {
        get(id);
        Resource sheet = icons.get(id);
        if (sheet == null) {
            throw new NotFoundException("Zestaw danych nie ma ikon: " + id);
        }
        return sheet;
    }
}
