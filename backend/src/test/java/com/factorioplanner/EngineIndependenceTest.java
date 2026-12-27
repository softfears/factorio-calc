package com.factorioplanner;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** The engine must stay usable without the application around it. Only REST controllers know Spring. */
class EngineIndependenceTest {

    @ParameterizedTest
    @ValueSource(strings = {"production", "calculation", "logistics", "factory", "blueprint", "construction"})
    void engineDoesNotImportFrameworks(String module) throws IOException {
        try (Stream<Path> files = Files.walk(Path.of("src/main/java/com/factorioplanner", module))) {
            List<String> imports = files.filter(p -> p.toString().endsWith(".java") && !p.toString().endsWith("Controller.java")).flatMap(EngineIndependenceTest::lines)
                    .filter(l -> l.startsWith("import org.springframework") || l.startsWith("import jakarta.persistence")
                            || l.startsWith("import org.hibernate")).toList();
            assertThat(imports).isEmpty();
        }
    }

    private static Stream<String> lines(Path file) {
        try {
            return Files.readAllLines(file).stream();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
