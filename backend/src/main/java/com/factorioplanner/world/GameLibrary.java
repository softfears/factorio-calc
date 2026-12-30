package com.factorioplanner.world;

import com.factorioplanner.common.InvalidRequestException;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Finds a Factorio that can open a save: the one set by the user, a server downloaded earlier or a new one from
 * factorio.com. The server for Linux is free to download; on Windows and macOS only an installed game will do.
 */
@Component
public class GameLibrary {

    private static final Logger log = LoggerFactory.getLogger(GameLibrary.class);
    private static final String SITE = "https://www.factorio.com";
    private static final Pattern NEWEST = Pattern.compile("\"headless\"\\s*:\\s*\"([0-9.]+)\"");
    private static final Path INSIDE = Path.of("factorio", "bin", "x64", "factorio");
    private static final List<String> USUAL_PLACES = List.of(
            "C:/Program Files (x86)/Steam/steamapps/common/Factorio/bin/x64/factorio.exe",
            "C:/Program Files/Steam/steamapps/common/Factorio/bin/x64/factorio.exe",
            "D:/Steam/steamapps/common/Factorio/bin/x64/factorio.exe",
            "D:/SteamLibrary/steamapps/common/Factorio/bin/x64/factorio.exe",
            "E:/SteamLibrary/steamapps/common/Factorio/bin/x64/factorio.exe",
            "C:/Program Files/Factorio/bin/x64/factorio.exe",
            "/Applications/factorio.app/Contents/MacOS/factorio");

    private final WorldProperties properties;
    private final HttpClient http = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(20)).build();

    private final ReentrantLock downloading = new ReentrantLock();

    GameLibrary(WorldProperties properties) {
        this.properties = properties;
    }

    /** @param onDownload called when a game has to be downloaded first, which takes a while */
    public Path find(GameVersion version, Runnable onDownload) throws IOException, InterruptedException {
        if (properties.executable() != null && !properties.executable().isBlank()) {
            Path chosen = Path.of(properties.executable());
            if (!Files.isRegularFile(chosen)) {
                throw new InvalidRequestException("Nie ma pliku Factorio podanego w FACTORIO_EXECUTABLE: " + chosen + ".", List.of());
            }
            return chosen;
        }
        if (!canRunServer()) {
            return USUAL_PLACES.stream().map(Path::of).filter(Files::isRegularFile).findFirst()
                    .orElseThrow(() -> new InvalidRequestException("Nie znalazłem Factorio na tym komputerze. Podaj ścieżkę do pliku factorio.exe "
                            + "w zmiennej FACTORIO_EXECUTABLE albo uruchom program w Dockerze, który pobierze darmowy serwer gry sam. "
                            + "Możesz też wgrać plik z moda eksportującego.", List.of()));
        }
        Optional<Path> kept = kept(version);
        if (kept.isPresent()) {
            return kept.get();
        }
        onDownload.run();
        // A world and a trial may ask for the same game at once.
        downloading.lockInterruptibly();
        try {
            return fetch(version);
        } finally {
            downloading.unlock();
        }
    }

    private Path fetch(GameVersion version) throws IOException, InterruptedException {
        if (kept(version).isPresent() || download(version)) {
            return executable(version);
        }
        // Not every version stays on the site, but a newer game opens older saves.
        GameVersion newest = newest().filter(v -> v.major() == version.major() && v.compareTo(version) >= 0).orElse(null);
        if (newest != null && (kept(newest).isPresent() || download(newest))) {
            return executable(newest);
        }
        throw new InvalidRequestException("Na factorio.com nie ma serwera, który otworzy zapis z wersji " + version + ".", List.of());
    }

    private static boolean canRunServer() {
        String system = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        return system.contains("linux") && List.of("amd64", "x86_64").contains(System.getProperty("os.arch"));
    }

    private Path root() {
        return Path.of(properties.directory());
    }

    private Path executable(GameVersion version) {
        return root().resolve(version.toString()).resolve(INSIDE);
    }

    private Optional<Path> kept(GameVersion version) {
        return Optional.of(executable(version)).filter(Files::isRegularFile);
    }

    private Optional<GameVersion> newest() throws IOException, InterruptedException {
        HttpResponse<String> response = http.send(request("/api/latest-releases"), HttpResponse.BodyHandlers.ofString());
        Matcher matcher = NEWEST.matcher(response.body());
        return response.statusCode() == 200
                ? matcher.results().flatMap(r -> GameVersion.find(r.group(1)).stream()).max(GameVersion::compareTo)
                : Optional.empty();
    }

    private static HttpRequest request(String path) {
        return HttpRequest.newBuilder(URI.create(SITE + path)).timeout(Duration.ofMinutes(10)).build();
    }

    /** @return whether the site has this version */
    private boolean download(GameVersion version) throws IOException, InterruptedException {
        log.info("Downloading the Factorio {} server", version);
        Files.createDirectories(root());
        HttpResponse<InputStream> response = http.send(request("/get-download/" + version + "/headless/linux64"), HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream body = response.body()) {
            if (response.statusCode() == 404) {
                return false;
            }
            if (response.statusCode() != 200) {
                throw new IOException("factorio.com answered " + response.statusCode());
            }
            // Unpacked aside, so that a broken download never looks like a game.
            Path unpacked = Files.createTempDirectory(root(), "download-");
            try {
                unpack(body, unpacked);
                Files.move(unpacked, root().resolve(version.toString()));
            } finally {
                delete(unpacked);
            }
        }
        return true;
    }

    private static void unpack(InputStream archive, Path target) throws IOException {
        try (TarArchiveInputStream tar = new TarArchiveInputStream(new XZCompressorInputStream(new BufferedInputStream(archive, 1 << 16)))) {
            for (TarArchiveEntry entry = tar.getNextEntry(); entry != null; entry = tar.getNextEntry()) {
                Path path = target.resolve(entry.getName()).normalize();
                if (!path.startsWith(target)) {
                    throw new IOException("Unexpected path in the archive: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(path);
                } else if (entry.isFile()) {
                    Files.createDirectories(path.getParent());
                    Files.copy(tar, path);
                    if ((entry.getMode() & 0100) != 0 && !path.toFile().setExecutable(true)) {
                        throw new IOException("Cannot make " + path + " executable");
                    }
                }
            }
        }
    }

    static void delete(Path folder) throws IOException {
        if (!Files.exists(folder)) {
            return;
        }
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path path : files.sorted((a, b) -> b.compareTo(a)).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }
}
