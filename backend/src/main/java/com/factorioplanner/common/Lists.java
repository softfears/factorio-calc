package com.factorioplanner.common;

import java.util.List;

/** Defensive copies for record constructors. */
public final class Lists {

    private Lists() {
    }

    public static <T> List<T> copyOrEmpty(List<T> list) {
        return list == null ? List.of() : List.copyOf(list);
    }

    public static <T> List<T> copyOrNull(List<T> list) {
        return list == null ? null : List.copyOf(list);
    }
}
