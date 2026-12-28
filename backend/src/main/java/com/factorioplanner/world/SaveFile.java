package com.factorioplanner.world;

import com.factorioplanner.common.InvalidRequestException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.zip.InflaterInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * What the beginning of a save says without starting the game: the version that wrote it and its mods. The game does not
 * document the format; the version is the first four 16-bit numbers and the list of mods starts with {@code base}.
 *
 * @param mods names of all mods, with those that come with the game
 */
record SaveFile(GameVersion version, List<String> mods) {

    private static final int HEADER = 64 * 1024;
    private static final byte[] BASE = "\u0004base".getBytes(StandardCharsets.ISO_8859_1);
    private static final Set<String> OFFICIAL = Set.of("base", "elevated-rails", "quality", "recycler", "space-age");

    static SaveFile read(Path file) {
        try (ZipFile zip = new ZipFile(file.toFile())) {
            // Newer games split the map into level.dat0, level.dat1 and so on; the first part holds the header.
            ZipEntry level = zip.stream().filter(e -> e.getName().matches("[^/]+/level\\.dat0")).findFirst()
                    .orElseThrow(() -> notASave("W tym pliku nie ma mapy Factorio. Wybierz plik .zip z folderu saves. Zapisy sprzed wersji 1.1 nie są obsługiwane."));
            try (InputStream input = new InflaterInputStream(zip.getInputStream(level))) {
                return parse(input.readNBytes(HEADER));
            }
        } catch (IOException e) {
            throw notASave("Nie można odczytać tego pliku. Wybierz zapis gry (.zip) z folderu saves.");
        }
    }

    static SaveFile parse(byte[] header) {
        if (header.length < 100) {
            throw notASave("Ten zapis gry jest uszkodzony.");
        }
        GameVersion version = new GameVersion(number(header, 0), number(header, 2), number(header, 4));
        if (version.compareTo(new GameVersion(1, 1, 0)) < 0 || version.major() > 9) {
            throw notASave("Ten zapis pochodzi z Factorio " + version + ". Obsługiwane są wersje od 1.1. Otwórz go w nowszej grze i zapisz jeszcze raz.");
        }
        return new SaveFile(version, mods(header));
    }

    private static InvalidRequestException notASave(String message) {
        return new InvalidRequestException(message, List.of());
    }

    boolean hasSpaceAge() {
        return mods.contains("space-age");
    }

    boolean has(String mod) {
        return mods.contains(mod);
    }

    List<String> otherMods() {
        return mods.stream().filter(m -> !OFFICIAL.contains(m)).toList();
    }

    private static int number(byte[] bytes, int at) {
        return (bytes[at] & 0xff) | (bytes[at + 1] & 0xff) << 8;
    }

    /** The first "base" names the campaign; the second one opens the list, right after the number of mods. */
    private static List<String> mods(byte[] header) {
        int first = find(header, 0);
        int start = first < 0 ? -1 : find(header, first + BASE.length);
        if (start < 1) {
            return List.of("base");
        }
        // A number that does not fit in a byte is written as 255 and two more bytes.
        boolean isLong = start >= 3 && (header[start - 3] & 0xff) == 0xff && number(header, start - 2) >= 0xff;
        int count = isLong ? number(header, start - 2) : header[start - 1] & 0xff;
        List<String> mods = new ArrayList<>();
        int at = start;
        for (int i = 0; i < count && at < header.length; i++) {
            int length = header[at++] & 0xff;
            if (at + length > header.length) {
                break;
            }
            mods.add(new String(header, at, length, StandardCharsets.UTF_8));
            at += length;
            for (int part = 0; part < 3 && at < header.length; part++) {
                at += (header[at] & 0xff) == 0xff ? 3 : 1;
            }
            at += 4; // checksum
        }
        return List.copyOf(mods);
    }

    private static int find(byte[] bytes, int from) {
        for (int i = from; i <= bytes.length - BASE.length; i++) {
            int same = 0;
            while (same < BASE.length && bytes[i + same] == BASE[same]) {
                same++;
            }
            if (same == BASE.length) {
                return i;
            }
        }
        return -1;
    }
}
