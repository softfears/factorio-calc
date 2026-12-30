package com.factorioplanner.world;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** A folder of its own for one use of Factorio, with separate mods and settings, so nothing of the player's game changes. */
public final class GameSession implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(GameSession.class);
    private static final Pattern PROGRESS = Pattern.compile("Running update (\\d+)");
    private static final List<String> PARTS_OF_THE_GAME = List.of("elevated-rails", "quality", "recycler", "space-age");
    private static final String STEAM_ID = "427520";
    private static final long CHECK_EVERY_MS = 500;
    /** A save can have a script that prints without end. */
    private static final int LONGEST_OUTPUT = 4_000_000;
    /** What programs need to find their folders, libraries, language and screen. */
    private static final Pattern NEEDED_VARIABLE = Pattern.compile("""
            PATH|PATHEXT|HOME|USER|LOGNAME|SHELL|LANG|LANGUAGE|LC_.*|TZ|TMPDIR|TMP|TEMP|LD_LIBRARY_PATH|DYLD_.*|DISPLAY|WAYLAND_DISPLAY|XAUTHORITY|XDG_.*|\
            SYSTEMROOT|SYSTEMDRIVE|WINDIR|COMSPEC|OS|USERNAME|USERPROFILE|USERDOMAIN|HOMEDRIVE|HOMEPATH|APPDATA|LOCALAPPDATA|PUBLIC|ALLUSERSPROFILE|\
            PROGRAMDATA|PROGRAMFILES.*|PROGRAMW6432|COMMONPROGRAM.*|COMPUTERNAME|NUMBER_OF_PROCESSORS|PROCESSOR_.*""", Pattern.CASE_INSENSITIVE);

    private final Path game;
    private final Path folder;

    public GameSession(Path game) throws IOException {
        this.game = game.toAbsolutePath();
        this.folder = Files.createTempDirectory("factorio-world-");
        try {
            Files.createDirectories(mods());
            Files.writeString(folder.resolve("config.ini"), "[path]%nread-data=%s%nwrite-data=%s%n".formatted(data(), folder));
            Files.writeString(folder.resolve("steam_appid.txt"), STEAM_ID);
        } catch (IOException | RuntimeException e) {
            close();
            throw e;
        }
    }

    public Path mods() {
        return folder.resolve("mods");
    }

    public Path folder() {
        return folder;
    }

    /** What the mods have written. */
    public Path output() {
        return folder.resolve("script-output");
    }

    /** Whether this copy of the game has the part, such as {@code space-age}. */
    public boolean has(String part) {
        return Files.isDirectory(data().resolve(part));
    }

    /**
     * @param own    mods put into {@link #mods()}
     * @param isUsed which parts of the game to turn on; the others are turned off
     */
    public void enable(List<String> own, Predicate<String> isUsed) throws IOException {
        Files.writeString(mods().resolve("mod-list.json"), Stream.concat(Stream.concat(Stream.of("base"), own.stream()), PARTS_OF_THE_GAME.stream().filter(this::has))
                .map(mod -> "{\"name\": \"%s\", \"enabled\": %b}".formatted(mod, !PARTS_OF_THE_GAME.contains(mod) || isUsed.test(mod)))
                .collect(Collectors.joining(", ", "{\"mods\": [", "]}")));
    }

    /** {@code bin/x64/factorio} stands next to {@code data}; on macOS the program is one level higher. */
    private Path data() {
        Path bin = game.getParent();
        Path near = bin.resolveSibling("data");
        return Files.isDirectory(near) ? near : bin.getParent().resolveSibling("data");
    }

    /**
     * Plays a save as fast as the computer can.
     *
     * @param isEnough asked now and then; the game is closed when it says so
     */
    public String play(Path save, int ticks, Duration limit, DoubleConsumer onProgress, BooleanSupplier isEnough) throws IOException, InterruptedException {
        return run(List.of("--benchmark", save.toAbsolutePath().toString(), "--benchmark-ticks", String.valueOf(ticks + 1), "--benchmark-runs", "1"),
                limit, updates -> onProgress.accept(Math.min(1, updates / ticks)), isEnough);
    }

    /** @return what the game printed, without its progress */
    public String run(List<String> arguments, Duration limit, DoubleConsumer onUpdates, BooleanSupplier isEnough) throws IOException, InterruptedException {
        ProcessBuilder builder = new ProcessBuilder(Stream.concat(Stream.of(game.toString(),
                "--config", folder.resolve("config.ini").toString(), "--mod-directory", mods().toString()), arguments.stream()).toList())
                .directory(folder.toFile()).redirectErrorStream(true);
        // Saves and blueprints come from outside, so the game does not get passwords and other settings of the server.
        Map<String, String> environment = builder.environment();
        environment.keySet().removeIf(name -> !NEEDED_VARIABLE.matcher(name).matches());
        // Without it a game from Steam closes and asks Steam to open it again, without these arguments.
        environment.put("SteamAppId", STEAM_ID);

        Process process = builder.start();
        StringBuffer output = new StringBuffer();
        Thread reader = Thread.ofVirtual().start(() -> follow(process, output, onUpdates));
        try {
            long end = System.nanoTime() + limit.toNanos();
            while (!process.waitFor(CHECK_EVERY_MS, TimeUnit.MILLISECONDS) && !isEnough.getAsBoolean()) {
                if (System.nanoTime() > end) {
                    log.info("The game ran out of time, using what it has written so far");
                    break;
                }
            }
            if (!process.isAlive()) {
                // Closing the process also closes its output, so the rest is read first.
                reader.join();
            }
        } finally {
            process.destroyForcibly().waitFor();
            reader.join();
        }
        return output.toString();
    }

    private static void follow(Process process, StringBuffer output, DoubleConsumer onUpdates) {
        try (BufferedReader lines = process.inputReader()) {
            for (String line = lines.readLine(); line != null; line = lines.readLine()) {
                Matcher progress = PROGRESS.matcher(line);
                if (progress.find()) {
                    onUpdates.accept(Double.parseDouble(progress.group(1)));
                } else if (output.length() < LONGEST_OUTPUT) {
                    output.append(line).append('\n');
                }
            }
        } catch (IOException e) {
            log.debug("The game closed its output", e);
        }
    }

    /** Whether the game has written the whole file. */
    public static boolean isFinished(Path file) {
        if (!Files.isRegularFile(file)) {
            return false;
        }
        try (var channel = Files.newByteChannel(file)) {
            if (channel.size() == 0) {
                return false;
            }
            var last = java.nio.ByteBuffer.allocate(1);
            channel.position(channel.size() - 1).read(last);
            return last.get(0) == '}';
        } catch (IOException e) {
            return false;
        }
    }

    @Override
    public void close() throws IOException {
        GameLibrary.delete(folder);
    }
}
