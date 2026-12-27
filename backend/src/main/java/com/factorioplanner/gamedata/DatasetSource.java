package com.factorioplanner.gamedata;

import java.util.Map;

/** Where the numbers come from. */
public record DatasetSource(String name, String url, Map<String, String> mods, String notes) {
}
