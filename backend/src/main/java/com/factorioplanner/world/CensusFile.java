package com.factorioplanner.world;

import com.factorioplanner.common.InvalidRequestException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.deser.DeserializationProblemHandler;
import com.fasterxml.jackson.databind.json.JsonMapper;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Reads the file of the export mod and packs it for storage. */
public final class CensusFile {

    static final int FORMAT = 1;
    private static final int LONGEST_TEXT = 256 * 1024 * 1024;
    private static final String NOT_A_CENSUS = "To nie jest plik z moda eksportującego fabrykę.";

    private static final ObjectMapper JSON = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
            .addHandler(new EmptyTables()).build();

    static {
        // The blueprint of a very large factory is a single text.
        JSON.getFactory().setStreamReadConstraints(StreamReadConstraints.builder().maxStringLength(LONGEST_TEXT).build());
    }

    /** Lua has one kind of table, so the game writes an empty list as an empty object. */
    private static final class EmptyTables extends DeserializationProblemHandler {

        @Override
        public Object handleUnexpectedToken(DeserializationContext context, JavaType type, JsonToken token, JsonParser parser, String message)
                throws IOException {
            if (token == JsonToken.START_OBJECT && type.isCollectionLikeType()) {
                parser.skipChildren();
                return new ArrayList<>();
            }
            return NOT_HANDLED;
        }
    }

    private CensusFile() {
    }

    public static WorldCensus read(InputStream input) {
        WorldCensus census;
        try {
            census = JSON.readValue(input, WorldCensus.class);
        } catch (IOException e) {
            throw new InvalidRequestException(NOT_A_CENSUS, List.of());
        }
        if (census == null || census.format() == 0 || census.gameVersion() == null) {
            throw new InvalidRequestException(NOT_A_CENSUS, List.of());
        }
        if (census.format() != FORMAT) {
            throw new InvalidRequestException("Ten plik zapisała inna wersja moda. Pobierz mod ze strony jeszcze raz.", List.of());
        }
        boolean isConsistent = census.machines().stream().allMatch(m -> isKnown(census, m.surface()) && m.name() != null && m.type() != null)
                && census.networks().stream().allMatch(n -> isKnown(census, n.surface()))
                && census.faults().stream().allMatch(f -> isKnown(census, f.surface()))
                && census.drawing().stream().allMatch(d -> d.length == 7 && isKnown(census, (int) d[0]) && d[1] >= 0 && d[1] < census.names().size())
                && census.blueprints().stream().allMatch(b -> isKnown(census, b.surface()) && b.text() != null)
                && census.terrains().stream().allMatch(t -> isKnown(census, t.surface()) && t.cell() > 0
                && t.rows().stream().allMatch(r -> r != null && r.length() == t.rows().getFirst().length()));
        if (!isConsistent) {
            throw new InvalidRequestException(NOT_A_CENSUS, List.of());
        }
        return census;
    }

    private static boolean isKnown(WorldCensus census, int surface) {
        return surface >= 0 && surface < census.surfaces().size();
    }

    static byte[] pack(WorldCensus census) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream zip = new GZIPOutputStream(bytes)) {
            JSON.writeValue(zip, census);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    static WorldCensus unpack(byte[] packed) {
        try (GZIPInputStream zip = new GZIPInputStream(new ByteArrayInputStream(packed))) {
            return JSON.readValue(zip, WorldCensus.class);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
