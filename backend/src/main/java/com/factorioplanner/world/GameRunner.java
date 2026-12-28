package com.factorioplanner.world;

import com.factorioplanner.common.InvalidRequestException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.DoubleConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Opens a copy of a save in Factorio, lets it run for a few minutes of game time and collects what the mod wrote. */
@Component
class GameRunner {

    private static final Logger log = LoggerFactory.getLogger(GameRunner.class);
    private static final Pattern PROGRESS = Pattern.compile("Running update (\\d+)");
    private static final Pattern PARTIAL = Pattern.compile("partial-(\\d+)\\.json");
    private static final List<String> PARTS_OF_THE_GAME = List.of("elevated-rails", "quality", "recycler", "space-age");
    private static final String STEAM_ID = "427520";

    private final WorldProperties properties;

    GameRunner(WorldProperties properties) {
        this.properties = properties;
    }

    /** @param onProgress gets the part of the work that is done, from 0 to 1 */
    WorldCensus run(Path game, SaveFile header, Path save, DoubleConsumer onProgress) throws IOException, InterruptedException {
        Path folder = Files.createTempDirectory("factorio-world-");
        try {
            prepare(game, header, folder);
            String output = play(game, save, folder, onProgress);
            Optional<Path> result = result(folder.resolve("script-output").resolve("factory-planner"));
            if (result.isEmpty()) {
                throw failure(output, header);
            }
            try (InputStream input = Files.newInputStream(result.get())) {
                return CensusFile.read(input);
            }
        } finally {
            GameLibrary.delete(folder);
        }
    }

    private void prepare(Path game, SaveFile header, Path folder) throws IOException {
        Path mods = Files.createDirectories(folder.resolve("mods"));
        ExportMod.install(mods, header.version(), properties.watchedMinutes());
        // Mods of the save that do not come with the game are left out; the game then removes their buildings from its copy.
        String list = Stream.concat(Stream.of("base", ExportMod.NAME), PARTS_OF_THE_GAME.stream())
                .filter(mod -> !PARTS_OF_THE_GAME.contains(mod) || Files.isDirectory(data(game).resolve(mod)))
                .map(mod -> "{\"name\": \"%s\", \"enabled\": %b}".formatted(mod, !PARTS_OF_THE_GAME.contains(mod) || header.has(mod)))
                .collect(Collectors.joining(", ", "{\"mods\": [", "]}"));
        Files.writeString(mods.resolve("mod-list.json"), list);
        Files.writeString(folder.resolve("config.ini"), "[path]%nread-data=%s%nwrite-data=%s%n".formatted(data(game), folder));
        Files.writeString(folder.resolve("steam_appid.txt"), STEAM_ID);
    }

    /** {@code bin/x64/factorio} stands next to {@code data}; on macOS the program is one level higher. */
    private static Path data(Path game) {
        Path bin = game.toAbsolutePath().getParent();
        Path near = bin.resolveSibling("data");
        return Files.isDirectory(near) ? near : bin.getParent().resolveSibling("data");
    }

    private String play(Path game, Path save, Path folder, DoubleConsumer onProgress) throws IOException, InterruptedException {
        int ticks = ExportMod.ticks(properties.watchedMinutes());
        ProcessBuilder builder = new ProcessBuilder(game.toAbsolutePath().toString(),
                "--config", folder.resolve("config.ini").toString(), "--mod-directory", folder.resolve("mods").toString(),
                "--benchmark", save.toAbsolutePath().toString(), "--benchmark-ticks", String.valueOf(ticks + 1), "--benchmark-runs", "1")
                .directory(folder.toFile()).redirectErrorStream(true);
        // The save comes from outside, so the game does not get the settings of the server.
        Map<String, String> environment = builder.environment();
        environment.keySet().removeIf(name -> name.startsWith("DB_") || name.startsWith("SPRING_"));
        // Without it a game from Steam closes and asks Steam to open it again, without these arguments.
        environment.put("SteamAppId", STEAM_ID);

        Process process = builder.start();
        StringBuffer output = new StringBuffer();
        Thread reader = Thread.ofVirtual().start(() -> follow(process, output, ticks, onProgress));
        try {
            if (!process.waitFor(properties.timeLimit().toMillis(), TimeUnit.MILLISECONDS)) {
                log.info("The game ran out of time, using what it has written so far");
            }
        } finally {
            process.destroyForcibly().waitFor();
            reader.join();
        }
        return output.toString();
    }

    private static void follow(Process process, StringBuffer output, int ticks, DoubleConsumer onProgress) {
        try (BufferedReader lines = process.inputReader()) {
            for (String line = lines.readLine(); line != null; line = lines.readLine()) {
                Matcher progress = PROGRESS.matcher(line);
                if (progress.find()) {
                    onProgress.accept(Math.min(1, Double.parseDouble(progress.group(1)) / ticks));
                } else {
                    output.append(line).append('\n');
                }
            }
        } catch (IOException e) {
            log.debug("The game closed its output", e);
        }
    }

    /** The complete file, or the newest partial one that was written to the end. */
    private static Optional<Path> result(Path folder) throws IOException {
        if (!Files.isDirectory(folder)) {
            return Optional.empty();
        }
        Path complete = folder.resolve("world.json");
        if (isFinished(complete)) {
            return Optional.of(complete);
        }
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(f -> PARTIAL.matcher(f.getFileName().toString()).matches() && isFinished(f))
                    .max((a, b) -> Integer.compare(ticksOf(a), ticksOf(b)));
        }
    }

    private static int ticksOf(Path partial) {
        Matcher matcher = PARTIAL.matcher(partial.getFileName().toString());
        return matcher.matches() ? Integer.parseInt(matcher.group(1)) : 0;
    }

    private static boolean isFinished(Path file) {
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

    private InvalidRequestException failure(String output, SaveFile header) {
        log.warn("Factorio did not read the save:\n{}", output.substring(Math.max(0, output.length() - 4000)));
        if (output.contains("is higher than the game version")) {
            return new InvalidRequestException("Ten zapis pochodzi z nowszej wersji gry (" + header.version()
                    + ") niż zainstalowane Factorio. Zaktualizuj grę i spróbuj ponownie.", List.of());
        }
        if (!header.otherMods().isEmpty()) {
            return new InvalidRequestException("Gra nie otworzyła tego świata bez jego modów (" + String.join(", ", header.otherMods())
                    + "). Użyj moda eksportującego we własnej grze i wgraj plik, który zapisze.", List.of());
        }
        if (!output.contains("Loading level.dat")) {
            return new InvalidRequestException("Factorio nie uruchomiło się. Szczegóły są w logach backendu.", List.of());
        }
        String reason = output.lines().filter(l -> l.contains("Error")).reduce((a, b) -> b)
                .map(l -> " Komunikat gry: " + l.replaceFirst("^.*?Error\\s*", "")).orElse("");
        return new InvalidRequestException("Factorio nie otworzyło tego zapisu albo świat jest za duży, żeby zmierzyć go w "
                + properties.timeLimit().toMinutes() + " min." + reason, List.of());
    }
}
