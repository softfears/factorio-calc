package com.factorioplanner.common;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/** Numbers in messages for the user, written the Polish way: 2,35 and 97,5%. */
public final class MessageNumbers {

    private static final DecimalFormatSymbols SYMBOLS = DecimalFormatSymbols.getInstance(Locale.forLanguageTag("pl"));

    private MessageNumbers() {
    }

    public static String decimal(double value) {
        return new DecimalFormat("0.##", SYMBOLS).format(value);
    }

    public static String percent(double share) {
        return new DecimalFormat("0.#", SYMBOLS).format(share * 100) + "%";
    }
}
