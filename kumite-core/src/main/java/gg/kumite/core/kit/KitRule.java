package gg.kumite.core.kit;

import gg.kumite.core.util.Durations;
import java.time.Duration;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Every kit setting an admin can change with {@code /kumite kit rule} or the rules menu.
 */
public enum KitRule {
    BUILD("build", Type.BOOLEAN),
    HUNGER("hunger", Type.BOOLEAN),
    NATURAL_REGEN("natural-regen", Type.BOOLEAN),
    FALL_DAMAGE("fall-damage", Type.BOOLEAN),
    PEARL_COOLDOWN("pearl-cooldown", Type.DURATION),
    MAX_DURATION("max-duration", Type.DURATION),
    KNOCKBACK("knockback", Type.KNOCKBACK),
    RANKED("ranked", Type.BOOLEAN),
    WIN_CONDITION("win-condition", Type.WIN_CONDITION),
    ROUNDS("rounds", Type.ROUNDS),
    ARENA_TAGS("arena-tags", Type.TAGS),
    KIT_ROOM("kit-room", Type.BOOLEAN),
    HITS_TO_WIN("hits-to-win", Type.NUMBER),
    SOUP("soup", Type.BOOLEAN),
    SPLEEF("spleef", Type.BOOLEAN);

    /** Value type of a rule, decides parsing, suggestions and the menu control. */
    public enum Type {
        BOOLEAN, DURATION, KNOCKBACK, WIN_CONDITION, ROUNDS, TAGS, NUMBER
    }

    private static final Pattern TAG = Pattern.compile("[a-z0-9_-]{1,32}");

    private final String id;
    private final Type type;

    KitRule(String id, Type type) {
        this.id = id;
        this.type = type;
    }

    public String id() {
        return id;
    }

    public Type type() {
        return type;
    }

    public static Optional<KitRule> byId(String id) {
        for (KitRule rule : values()) {
            if (rule.id.equalsIgnoreCase(id.strip())) {
                return Optional.of(rule);
            }
        }
        return Optional.empty();
    }

    /** Current value of this rule in a kit, formatted like it is typed. */
    public String format(Kit kit) {
        KitRules rules = kit.rules();
        return switch (this) {
            case BUILD -> String.valueOf(rules.build());
            case HUNGER -> String.valueOf(rules.hunger());
            case NATURAL_REGEN -> String.valueOf(rules.naturalRegen());
            case FALL_DAMAGE -> String.valueOf(rules.fallDamage());
            case PEARL_COOLDOWN -> Durations.format(rules.pearlCooldown());
            case MAX_DURATION -> Durations.format(rules.maxDuration());
            case KNOCKBACK -> rules.knockback();
            case RANKED -> String.valueOf(kit.ranked());
            case WIN_CONDITION -> kit.winCondition().id();
            case ROUNDS -> String.valueOf(kit.rounds());
            case ARENA_TAGS -> String.join(",", kit.arenaTags().stream().sorted().toList());
            case KIT_ROOM -> String.valueOf(kit.kitRoom());
            case HITS_TO_WIN -> String.valueOf(rules.hitsToWin());
            case SOUP -> String.valueOf(rules.soup());
            case SPLEEF -> String.valueOf(rules.spleef());
        };
    }

    /**
     * Returns a copy of the kit with this rule set to the given value.
     *
     * @throws IllegalArgumentException with a readable message if the value is invalid
     */
    public Kit apply(Kit kit, String value) {
        KitRules r = kit.rules();
        return switch (this) {
            case BUILD -> kit.withRules(r.withBuild(bool(value)));
            case HUNGER -> kit.withRules(r.withHunger(bool(value)));
            case NATURAL_REGEN -> kit.withRules(r.withNaturalRegen(bool(value)));
            case FALL_DAMAGE -> kit.withRules(r.withFallDamage(bool(value)));
            case PEARL_COOLDOWN -> kit.withRules(r.withPearlCooldown(Durations.parse(value)));
            case MAX_DURATION -> kit.withRules(r.withMaxDuration(positive(Durations.parse(value))));
            case KNOCKBACK -> kit.withRules(r.withKnockback(profile(value)));
            case HITS_TO_WIN -> kit.withRules(r.withHitsToWin(hits(value)));
            case SOUP -> kit.withRules(r.withSoup(bool(value)));
            case SPLEEF -> kit.withRules(r.withSpleef(bool(value)));
            case RANKED -> kit.withRanked(bool(value));
            case WIN_CONDITION -> kit.withWinCondition(WinCondition.byId(value).orElseThrow(() ->
                    new IllegalArgumentException("Use " + choices(Arrays.stream(WinCondition.values())
                            .map(WinCondition::id).toList()))));
            case ROUNDS -> kit.withRounds(rounds(value));
            case ARENA_TAGS -> kit.withArenaTags(tags(value));
            case KIT_ROOM -> kit.withKitRoom(bool(value));
        };
    }

    /** Typical values for tab completion. */
    public List<String> suggestions(Set<String> knockbackProfiles) {
        return switch (type) {
            case BOOLEAN -> List.of("true", "false");
            case DURATION -> List.of("0s", "10s", "15s", "5m", "10m", "15m");
            case KNOCKBACK -> knockbackProfiles.stream().sorted().toList();
            case WIN_CONDITION -> Arrays.stream(WinCondition.values()).map(WinCondition::id).toList();
            case ROUNDS -> List.of("1", "3", "5");
            case TAGS -> List.of("classic", "sumo", "build");
            case NUMBER -> List.of("50", "100");
        };
    }

    private static boolean bool(String value) {
        return switch (value.strip().toLowerCase(Locale.ROOT)) {
            case "true", "on", "yes", "an", "ja" -> true;
            case "false", "off", "no", "aus", "nein" -> false;
            default -> throw new IllegalArgumentException("Use true or false");
        };
    }

    /** "a, b or c". */
    private static String choices(List<String> options) {
        return options.size() == 1 ? options.getFirst()
                : String.join(", ", options.subList(0, options.size() - 1)) + " or " + options.getLast();
    }

    private static int hits(String value) {
        try {
            int hits = Integer.parseInt(value.strip());
            if (hits >= 1 && hits <= 1000) {
                return hits;
            }
        } catch (NumberFormatException ignored) {
            // Falls through to the message below.
        }
        throw new IllegalArgumentException("Use a number from 1 to 1000");
    }

    private static int rounds(String value) {
        int rounds;
        try {
            rounds = Integer.parseInt(value.strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Use an odd number like 1, 3 or 5");
        }
        if (rounds < 1 || rounds > Kit.MAX_ROUNDS || rounds % 2 == 0) {
            throw new IllegalArgumentException("Use an odd number from 1 to " + Kit.MAX_ROUNDS);
        }
        return rounds;
    }

    private static Duration positive(Duration duration) {
        if (duration.isZero()) {
            throw new IllegalArgumentException("The duration must be longer than 0s");
        }
        return duration;
    }

    private static String profile(String value) {
        String id = value.strip().toLowerCase(Locale.ROOT);
        if (!TAG.matcher(id).matches()) {
            throw new IllegalArgumentException("Invalid knockback profile '" + value + "'");
        }
        return id;
    }

    /** Parses a comma-separated tag list, e.g. {@code classic,build}. */
    public static Set<String> tags(String value) {
        Set<String> tags = new LinkedHashSet<>();
        for (String part : value.split(",")) {
            String tag = part.strip().toLowerCase(Locale.ROOT);
            if (tag.isEmpty()) {
                continue;
            }
            if (!TAG.matcher(tag).matches()) {
                throw new IllegalArgumentException("Tags use lower-case letters, digits, '-' or '_': " + part.strip());
            }
            tags.add(tag);
        }
        if (tags.isEmpty()) {
            throw new IllegalArgumentException("At least one tag is required");
        }
        return tags;
    }
}
