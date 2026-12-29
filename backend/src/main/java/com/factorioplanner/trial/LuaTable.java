package com.factorioplanner.trial;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Writes data as a table that a mod can read. */
final class LuaTable {

    private LuaTable() {
    }

    static String write(Object value) {
        return switch (value) {
            case Map<?, ?> map -> map.entrySet().stream().map(e -> "[" + quoted(e.getKey().toString()) + "]=" + write(e.getValue()))
                    .collect(Collectors.joining(",", "{", "}"));
            case List<?> list -> list.stream().map(LuaTable::write).collect(Collectors.joining(",", "{", "}"));
            case String text -> quoted(text);
            case Number number when !Double.isFinite(number.doubleValue()) -> throw new IllegalArgumentException("Not a number: " + number);
            case Number number -> number.toString();
            case Boolean bool -> bool.toString();
            default -> throw new IllegalArgumentException("Cannot write " + value.getClass());
        };
    }

    private static String quoted(String text) {
        StringBuilder result = new StringBuilder(text.length() + 2).append('"');
        for (char c : text.toCharArray()) {
            if (c == '"' || c == '\\') {
                result.append('\\').append(c);
            } else if (c < ' ') {
                result.append('\\').append("%03d".formatted((int) c));
            } else {
                result.append(c);
            }
        }
        return result.append('"').toString();
    }
}
