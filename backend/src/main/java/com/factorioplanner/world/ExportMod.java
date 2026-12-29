package com.factorioplanner.world;

import org.springframework.core.io.ClassPathResource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** The mod that reads a factory from inside the game. */
public final class ExportMod {

    public static final String NAME = "factory-planner-export";
    private static final String VERSION = "1.1.0";
    private static final int TICKS_PER_MINUTE = 3600;
    /** The state of machines is read every two seconds of game time. */
    private static final int SAMPLE_TICKS = 120;

    private ExportMod() {
    }

    static int ticks(int minutes) {
        return minutes * TICKS_PER_MINUTE;
    }

    /** For the server, which gets partial results every two minutes in case it runs out of time. */
    static void install(Path mods, GameVersion version, int minutes) throws IOException {
        write(mods, files(version.series(), minutes, 2, false, false));
    }

    /** For another mod, which says when the watching begins. The result comes only at the end. */
    public static void installWaiting(Path mods, GameVersion version, int minutes) throws IOException {
        write(mods, files(version.series(), minutes, minutes, false, true));
    }

    private static void write(Path mods, Map<String, String> files) throws IOException {
        Path folder = Files.createDirectories(mods.resolve(NAME));
        for (Map.Entry<String, String> file : files.entrySet()) {
            Path path = folder.resolve(file.getKey());
            Files.createDirectories(path.getParent());
            Files.writeString(path, file.getValue());
        }
    }

    /** For the player's own game, in the form in which mods are installed. */
    static byte[] zip(String series, int minutes) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (Map.Entry<String, String> file : files(series, minutes, minutes, true, false).entrySet()) {
                zip.putNextEntry(new ZipEntry(NAME + "_" + VERSION + "/" + file.getKey()));
                zip.write(file.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    static String zipName() {
        return NAME + "_" + VERSION + ".zip";
    }

    private static Map<String, String> files(String series, int minutes, int reportMinutes, boolean announce, boolean waits) {
        Map<String, String> files = new LinkedHashMap<>();
        files.put("info.json", """
                {"name": "%s", "version": "%s", "title": "Factory Planner: export", "author": "Factory Planner",
                 "factorio_version": "%s", "dependencies": ["base"], "description": "Zapisuje stan fabryki do oceny w Factory Planner."}
                """.formatted(NAME, VERSION, series));
        files.put("options.lua", "return {sample_ticks = %d, report_ticks = %d, total_ticks = %d, announce = %b, waits = %b}%n"
                .formatted(SAMPLE_TICKS, ticks(reportMinutes), ticks(minutes), announce, waits));
        files.put("control.lua", resource("control.lua"));
        files.put("locale/en/locale.cfg", resource("en.cfg"));
        files.put("locale/pl/locale.cfg", resource("pl.cfg"));
        return files;
    }

    private static String resource(String name) {
        try {
            return new ClassPathResource("world-export/" + name).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
