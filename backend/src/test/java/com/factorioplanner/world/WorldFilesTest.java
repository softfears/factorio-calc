package com.factorioplanner.world;

import com.factorioplanner.common.InvalidRequestException;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorldFilesTest {

    /** The beginning of a save as the game writes it. */
    private static byte[] header(int major, int minor, int patch, String... mods) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        for (int part : new int[]{major, minor, patch, 0}) {
            bytes.write(part);
            bytes.write(part >> 8);
        }
        bytes.writeBytes(new byte[10]);
        text(bytes, "freeplay");
        text(bytes, "base");
        bytes.writeBytes(new byte[20]);
        bytes.write(mods.length);
        for (String mod : mods) {
            text(bytes, mod);
            // Version 1.300.2: a number above 254 takes three bytes.
            bytes.writeBytes(new byte[]{1, (byte) 255, 44, 1, 2, 9, 9, 9, 9});
        }
        bytes.writeBytes(new byte[100]);
        return bytes.toByteArray();
    }

    private static void text(ByteArrayOutputStream bytes, String text) {
        bytes.write(text.length());
        bytes.writeBytes(text.getBytes(StandardCharsets.UTF_8));
    }

    private static WorldCensus census(String json) {
        return CensusFile.read(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void readsTheVersionAndTheModsOfASave() {
        SaveFile save = SaveFile.parse(header(2, 1, 28, "base", "quality", "space-age", "Krastorio2"));
        assertThat(save.version()).isEqualTo(new GameVersion(2, 1, 28));
        assertThat(save.hasSpaceAge()).isTrue();
        assertThat(save.otherMods()).containsExactly("Krastorio2");
    }

    @Test
    void refusesOldAndBrokenSaves() {
        assertThatThrownBy(() -> SaveFile.parse(header(0, 17, 79, "base"))).isInstanceOf(InvalidRequestException.class).hasMessageContaining("0.17.79");
        assertThatThrownBy(() -> SaveFile.parse(new byte[10])).isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void takesAnEmptyLuaTableForAnEmptyList() {
        WorldCensus census = census("{\"format\": 1, \"gameVersion\": \"2.1.28\", \"machines\": {}, \"surfaces\": [{\"name\": \"nauvis\", \"made\": {}}], \"trains\": {\"count\": 0, \"noPath\": {}}}");
        assertThat(census.machines()).isEmpty();
        assertThat(census.trains().noPath()).isEmpty();
    }

    @Test
    void refusesFilesThatOnlyLookLikeACensus() {
        for (String json : List.of("[]", "null", "nothing", "{\"a\": 1}",
                "{\"format\": 1, \"gameVersion\": \"2.1.28\", \"machines\": [{\"surface\": 3, \"name\": \"lab\", \"type\": \"lab\"}]}")) {
            assertThatThrownBy(() -> census(json)).as(json).isInstanceOf(InvalidRequestException.class);
        }
        assertThatThrownBy(() -> census("{\"format\": 99, \"gameVersion\": \"2.1.28\"}")).hasMessageContaining("inna wersja moda");
    }

    @Test
    void aStoredCensusComesBackTheSame() {
        WorldCensus census = new Worlds().recipe("iron-plate", 3.2, List.of("iron-ore"), List.of("iron-plate")).drills(2, "iron-ore", 10, 1).build();
        WorldCensus stored = CensusFile.unpack(CensusFile.pack(census));
        assertThat(stored.machines()).isEqualTo(census.machines());
        assertThat(stored.recipes()).isEqualTo(census.recipes());
        assertThat(stored.drawing().getFirst()).containsExactly(census.drawing().getFirst());
    }

    @Test
    void theModIsReadyForTheModsFolder() throws IOException {
        List<String> names = new ArrayList<>();
        String info = null;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(ExportMod.zip("2.0", 10)))) {
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                names.add(entry.getName());
                if (entry.getName().endsWith("info.json")) {
                    info = new String(zip.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        }
        assertThat(names).allMatch(n -> n.startsWith("factory-planner-export_1.0.0/")).anyMatch(n -> n.endsWith("/control.lua"));
        assertThat(info).contains("\"2.0\"");
    }
}
