package com.factorioplanner.world;

import java.util.Comparator;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Version of Factorio, such as 2.1.28. */
public record GameVersion(int major, int minor, int patch) implements Comparable<GameVersion> {

    private static final Pattern TEXT = Pattern.compile("(\\d{1,4})\\.(\\d{1,4})\\.(\\d{1,5})");
    private static final Comparator<GameVersion> ORDER =
            Comparator.comparingInt(GameVersion::major).thenComparingInt(GameVersion::minor).thenComparingInt(GameVersion::patch);

    public static Optional<GameVersion> find(String text) {
        Matcher matcher = TEXT.matcher(text);
        return matcher.find()
                ? Optional.of(new GameVersion(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)), Integer.parseInt(matcher.group(3))))
                : Optional.empty();
    }

    /** What a mod writes in its {@code info.json}. */
    public String series() {
        return major + "." + minor;
    }

    @Override
    public int compareTo(GameVersion other) {
        return ORDER.compare(this, other);
    }

    @Override
    public String toString() {
        return major + "." + minor + "." + patch;
    }
}
