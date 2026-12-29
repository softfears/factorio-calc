package com.factorioplanner.world;

import com.factorioplanner.common.InvalidRequestException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.DoubleConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Opens a copy of a save in Factorio, lets it run for a few minutes of game time and collects what the mod wrote. */
@Component
class GameRunner {

    private static final Logger log = LoggerFactory.getLogger(GameRunner.class);
    private static final Pattern PARTIAL = Pattern.compile("partial-(\\d+)\\.json");

    private final WorldProperties properties;

    GameRunner(WorldProperties properties) {
        this.properties = properties;
    }

    /** @param onProgress gets the part of the work that is done, from 0 to 1 */
    WorldCensus run(Path game, SaveFile header, Path save, DoubleConsumer onProgress) throws IOException, InterruptedException {
        try (GameSession session = new GameSession(game)) {
            ExportMod.install(session.mods(), header.version(), properties.watchedMinutes());
            // Mods of the save that do not come with the game are left out; the game then removes their buildings from its copy.
            session.enable(List.of(ExportMod.NAME), header::has);
            String output = session.play(save, ExportMod.ticks(properties.watchedMinutes()), properties.timeLimit(), onProgress, () -> false);
            Optional<Path> result = result(session.output().resolve("factory-planner"));
            if (result.isEmpty()) {
                throw failure(output, header);
            }
            try (InputStream input = Files.newInputStream(result.get())) {
                return CensusFile.read(input);
            }
        }
    }

    /** The complete file, or the newest partial one that was written to the end. */
    private static Optional<Path> result(Path folder) throws IOException {
        if (!Files.isDirectory(folder)) {
            return Optional.empty();
        }
        Path complete = folder.resolve("world.json");
        if (GameSession.isFinished(complete)) {
            return Optional.of(complete);
        }
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(f -> PARTIAL.matcher(f.getFileName().toString()).matches() && GameSession.isFinished(f))
                    .max((a, b) -> Integer.compare(ticksOf(a), ticksOf(b)));
        }
    }

    private static int ticksOf(Path partial) {
        Matcher matcher = PARTIAL.matcher(partial.getFileName().toString());
        return matcher.matches() ? Integer.parseInt(matcher.group(1)) : 0;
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
