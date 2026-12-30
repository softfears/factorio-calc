package com.factorioplanner.world;

import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GameOutputTest {

    @Test
    void keepsTheOutputBoundedEvenWhenASingleLineExceedsTheLimit() throws Exception {
        StringBuffer output = new StringBuffer();
        List<Double> progress = new ArrayList<>();
        String log = "x".repeat(GameOutput.LIMIT * 2) + "\nRunning update 12\nmore log\n";

        GameOutput.read(new StringReader(log), output, progress::add);

        assertThat(output.length()).isEqualTo(GameOutput.LIMIT);
        assertThat(output.toString()).isEqualTo("x".repeat(GameOutput.LIMIT));
        assertThat(progress).containsExactly(12.0);
    }

    @Test
    void readsProgressAndNormalizesLineEndings() throws Exception {
        StringBuffer output = new StringBuffer();
        List<Double> progress = new ArrayList<>();

        GameOutput.read(new StringReader("first\r\nRunning update 42\rsecond\nlast"), output, progress::add);

        assertThat(output.toString()).isEqualTo("first\nsecond\nlast\n");
        assertThat(progress).containsExactly(42.0);
    }
}
