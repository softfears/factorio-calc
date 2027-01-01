package com.factorioplanner.world;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** With a shell script in place of the game. */
@DisabledOnOs(OS.WINDOWS)
class GameSessionTest {

    @TempDir
    private Path installed;

    private Path game(String script) throws IOException {
        Files.createDirectories(installed.resolve("data"));
        Path game = Files.createDirectories(installed.resolve("bin/x64")).resolve("factorio");
        Files.writeString(game, "#!/bin/sh\n" + script);
        assertThat(game.toFile().setExecutable(true)).isTrue();
        return game;
    }

    private static String run(GameSession session, Duration limit) throws IOException, InterruptedException {
        return session.run(List.of(), limit, updates -> { }, () -> false);
    }

    /** A save has scripts of its own, so it must not see passwords, whatever their names are. */
    @Test
    void theGameGetsOnlyTheVariablesItNeeds() throws Exception {
        try (GameSession session = new GameSession(game("env"))) {
            List<String> names = run(session, Duration.ofSeconds(20)).lines().map(l -> l.replaceFirst("=.*", "")).toList();
            assertThat(names).contains("PATH", "SteamAppId", "HOME", "TMPDIR", "XDG_DATA_HOME");
            assertThat(run(session, Duration.ofSeconds(20))).contains(
                    "HOME=" + session.folder().resolve("home"),
                    "TMPDIR=" + session.folder().resolve("tmp"),
                    "XDG_CONFIG_HOME=" + session.folder().resolve("home/config"));
            // Set by Java, Maven or the test run; a server would have DB_PASSWORD here.
            assertThat(names).doesNotContain("JAVA_HOME", "MAVEN_CMD_LINE_ARGS", "MAVEN_PROJECTBASEDIR").noneMatch(n -> n.startsWith("DB_"));
        }
    }

    @Test
    void outputFromAFastExitIsNotLost() throws Exception {
        try (GameSession session = new GameSession(game("printf 'Version: 2.1.28\\n'"))) {
            for (int i = 0; i < 30; i++) {
                assertThat(run(session, Duration.ofSeconds(5))).isEqualTo("Version: 2.1.28\n");
            }
        }
    }

    @Test
    void aGameThatNeverEndsIsClosedAtItsLimitAndLeavesNoFiles() throws Exception {
        Path folder;
        try (GameSession session = new GameSession(game("echo begun; exec sleep 60"))) {
            folder = session.folder();
            long start = System.nanoTime();
            assertThat(run(session, Duration.ofSeconds(1))).isEqualTo("begun\n");
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(20));
        }
        assertThat(folder).doesNotExist();
    }

    @Test
    void aChildHoldingTheOutputOpenCannotBlockShutdown() throws Exception {
        try (GameSession session = new GameSession(game("sleep 60 & echo child-started; wait"))) {
            long start = System.nanoTime();
            assertThat(run(session, Duration.ofSeconds(1))).contains("child-started");
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
        }
    }

    @Test
    void endlessOutputDoesNotFillTheMemory() throws Exception {
        try (GameSession session = new GameSession(game("head -c 9000000 /dev/zero | tr '\\0' 'x' | fold -w 100"))) {
            assertThat(run(session, Duration.ofSeconds(30)).length()).isBetween(4_000_000, 4_000_200);
        }
    }
}
