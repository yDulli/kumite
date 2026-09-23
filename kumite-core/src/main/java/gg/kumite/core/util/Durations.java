package gg.kumite.core.util;

import java.time.Duration;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses and formats human-friendly durations as used in Kumite configs, e.g. {@code 15s}, {@code 10m},
 * {@code 1h30m}, {@code 250ms}. A plain number is interpreted as seconds.
 */
public final class Durations {

    private static final Pattern PART = Pattern.compile("(\\d+)(ms|s|m|h|d)");
    private static final Pattern FULL = Pattern.compile("(?:\\d+(?:ms|s|m|h|d))+");

    private Durations() {
    }

    /**
     * Parses a duration string.
     *
     * @throws IllegalArgumentException if the text is not a valid duration
     */
    public static Duration parse(String text) {
        String input = text.trim().toLowerCase(Locale.ROOT).replace(" ", "");
        if (input.isEmpty()) {
            throw new IllegalArgumentException("Empty duration");
        }
        if (input.chars().allMatch(Character::isDigit)) {
            return Duration.ofSeconds(Long.parseLong(input));
        }
        if (!FULL.matcher(input).matches()) {
            throw new IllegalArgumentException("Invalid duration '" + text + "' (use e.g. 500ms, 15s, 10m, 1h30m)");
        }
        Duration total = Duration.ZERO;
        Matcher matcher = PART.matcher(input);
        while (matcher.find()) {
            long amount = Long.parseLong(matcher.group(1));
            total = total.plus(switch (matcher.group(2)) {
                case "ms" -> Duration.ofMillis(amount);
                case "s" -> Duration.ofSeconds(amount);
                case "m" -> Duration.ofMinutes(amount);
                case "h" -> Duration.ofHours(amount);
                case "d" -> Duration.ofDays(amount);
                default -> throw new IllegalStateException("Unreachable unit " + matcher.group(2));
            });
        }
        return total;
    }

    /** Formats a duration compactly, e.g. {@code 1h30m}, {@code 15s}, {@code 250ms}. */
    public static String format(Duration duration) {
        if (duration.isZero()) {
            return "0s";
        }
        StringBuilder out = new StringBuilder();
        long days = duration.toDaysPart();
        int hours = duration.toHoursPart();
        int minutes = duration.toMinutesPart();
        int seconds = duration.toSecondsPart();
        int millis = duration.toMillisPart();
        if (days > 0) {
            out.append(days).append('d');
        }
        if (hours > 0) {
            out.append(hours).append('h');
        }
        if (minutes > 0) {
            out.append(minutes).append('m');
        }
        if (seconds > 0) {
            out.append(seconds).append('s');
        }
        if (millis > 0) {
            out.append(millis).append("ms");
        }
        return out.toString();
    }
}
