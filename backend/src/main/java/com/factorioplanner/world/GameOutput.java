package com.factorioplanner.world;

import java.io.IOException;
import java.io.Reader;
import java.util.function.DoubleConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the game's log while keeping both individual lines and the retained output bounded. */
final class GameOutput {

    private static final Pattern PROGRESS = Pattern.compile("Running update (\\d+)");
    /** A save can have a script that prints without end, even without line breaks. */
    static final int LIMIT = 4_000_000;

    private GameOutput() {
    }

    static void read(Reader reader, StringBuffer output, DoubleConsumer onUpdates) throws IOException {
        char[] buffer = new char[8192];
        StringBuilder line = new StringBuilder();
        boolean wasCarriageReturn = false;
        for (int length; (length = reader.read(buffer)) != -1; ) {
            for (int i = 0; i < length; i++) {
                char next = buffer[i];
                if (next == '\n' && wasCarriageReturn) {
                    wasCarriageReturn = false;
                    continue;
                }
                wasCarriageReturn = next == '\r';
                if (next == '\n' || wasCarriageReturn) {
                    accept(line, output, onUpdates);
                    line.setLength(0);
                } else if (line.length() < LIMIT) {
                    line.append(next);
                }
            }
        }
        if (!line.isEmpty()) {
            accept(line, output, onUpdates);
        }
    }

    private static void accept(StringBuilder line, StringBuffer output, DoubleConsumer onUpdates) {
        Matcher progress = PROGRESS.matcher(line);
        if (progress.find()) {
            onUpdates.accept(Double.parseDouble(progress.group(1)));
            return;
        }
        int remaining = LIMIT - output.length();
        if (remaining > 0) {
            output.append(line, 0, Math.min(remaining, line.length()));
            if (output.length() < LIMIT) {
                output.append('\n');
            }
        }
    }
}
