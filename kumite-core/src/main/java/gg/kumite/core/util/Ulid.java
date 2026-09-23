package gg.kumite.core.util;

import java.util.random.RandomGenerator;

/**
 * Universally unique, lexicographically sortable ids (26 characters, Crockford base32): 48 bits of millisecond time
 * followed by 80 random bits. Used as match ids – short enough for URLs, sortable by time in the database.
 */
public final class Ulid {

    private static final char[] ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray();

    private Ulid() {
    }

    public static String next(long timeMillis, RandomGenerator random) {
        if (timeMillis < 0 || timeMillis > 0xFFFF_FFFF_FFFFL) {
            throw new IllegalArgumentException("Time out of range: " + timeMillis);
        }
        char[] out = new char[26];
        long time = timeMillis;
        for (int i = 9; i >= 0; i--) {
            out[i] = ALPHABET[(int) (time & 31)];
            time >>>= 5;
        }
        long high = random.nextLong() & 0xFF_FFFF_FFFFL; // 40 bits
        long low = random.nextLong() & 0xFF_FFFF_FFFFL;  // 40 bits
        for (int i = 17; i >= 10; i--) {
            out[i] = ALPHABET[(int) (high & 31)];
            high >>>= 5;
        }
        for (int i = 25; i >= 18; i--) {
            out[i] = ALPHABET[(int) (low & 31)];
            low >>>= 5;
        }
        return new String(out);
    }

    /** Returns whether the text looks like a ULID (length and alphabet); used to validate user input. */
    public static boolean isValid(String text) {
        if (text == null || text.length() != 26 || text.charAt(0) > '7') {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            boolean valid = (c >= '0' && c <= '9') || (c >= 'A' && c <= 'Z' && c != 'I' && c != 'L' && c != 'O' && c != 'U');
            if (!valid) {
                return false;
            }
        }
        return true;
    }
}
