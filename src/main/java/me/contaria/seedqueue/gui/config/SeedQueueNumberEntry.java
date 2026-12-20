package me.contaria.seedqueue.gui.config;

import java.math.BigInteger;

public final class SeedQueueNumberEntry {
    private SeedQueueNumberEntry() {
    }

    public static int parseClamped(String text, int min, int max, int defaultValue) {
        BigInteger value;
        try {
            value = new BigInteger(text.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
        if (value.compareTo(BigInteger.valueOf(min)) < 0) {
            return min;
        }
        if (value.compareTo(BigInteger.valueOf(max)) > 0) {
            return max;
        }
        return value.intValue();
    }
}
