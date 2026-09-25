package gg.kumite.paper.config;

import gg.kumite.core.queue.SearchWindow;
import gg.kumite.core.rating.Belt;
import gg.kumite.core.rating.BeltLadder;
import gg.kumite.core.rating.RatingRules;
import gg.kumite.core.rating.SoftReset;
import gg.kumite.core.util.Durations;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Typed view of ranked.yml. Invalid values fall back to their default with a warning.
 *
 * @param rules              rating calculation
 * @param belts              belts and Dan ranks
 * @param window             matchmaking search window
 * @param rematchCooldown    time before the same two players can meet again in ranked
 * @param uncertaintyShare   share of a player's extra rating deviation added to their search range
 * @param repeatWindow       how long games count for the repeated-opponent factor
 * @param repeatFactors      share of the rating change per repeated game
 * @param firstSeasonName    name of the automatically created first season
 * @param softReset          new-season reset
 * @param rewards            season-end rewards
 * @param leaderboardRefresh cache lifetime of leaderboards
 * @param leaderboardSize    entries kept per kit and season
 */
public record RankedSettings(RatingRules rules, BeltLadder belts, SearchWindow window, Duration rematchCooldown,
                             double uncertaintyShare, Duration repeatWindow, List<Double> repeatFactors,
                             String firstSeasonName,
                             SoftReset softReset, List<SeasonReward> rewards, Duration leaderboardRefresh,
                             int leaderboardSize) {

    /**
     * A season-end reward.
     *
     * @param belt     minimum belt name, or {@code null}
     * @param top      best N of the kit, 0 = no position requirement
     * @param commands console commands with placeholders
     */
    public record SeasonReward(String belt, int top, List<String> commands) {
    }

    public static final List<Belt> DEFAULT_BELTS = List.of(
            new Belt("White", "#F2F2F2", 0),
            new Belt("Yellow", "#F5D547", 1350),
            new Belt("Orange", "#F59E0B", 1500),
            new Belt("Green", "#22C55E", 1650),
            new Belt("Blue", "#3B82F6", 1800),
            new Belt("Brown", "#A16207", 1950),
            new Belt("Black", "#52525B", 2100));

    public static final RankedSettings DEFAULT = new RankedSettings(RatingRules.DEFAULT,
            new BeltLadder(DEFAULT_BELTS, 10), SearchWindow.DEFAULT, Duration.ofMinutes(2), 1.0, Duration.ofHours(24),
            List.of(1.0, 0.75, 0.5, 0.25), "Season 1", SoftReset.DEFAULT, List.of(), Duration.ofSeconds(60), 100);

    /** Reads ranked.yml; problems are reported in {@code warnings} and replaced by defaults. */
    public static RankedSettings parse(ConfigurationSection yaml, List<String> warnings) {
        Reader in = new Reader(yaml, warnings);
        RatingRules defaults = RatingRules.DEFAULT;
        RatingRules rules;
        try {
            rules = new RatingRules(
                    in.number("start-rating", defaults.startRating(), 0, 10_000),
                    in.number("start-deviation", defaults.startDeviation(), 1, 1_000),
                    in.number("start-volatility", defaults.startVolatility(), 0.001, 1),
                    in.number("tau", defaults.tau(), 0.05, 5),
                    in.number("min-deviation", defaults.minDeviation(), 1, 500),
                    Math.max(in.number("start-deviation", defaults.startDeviation(), 1, 1_000), defaults.maxDeviation()),
                    in.duration("inactivity-period", Duration.ofMillis(defaults.inactivityPeriodMillis())).toMillis(),
                    (int) in.number("placements", defaults.placements(), 0, 50));
        } catch (IllegalArgumentException e) {
            warnings.add("ranked.yml: " + e.getMessage() + ", using the default rating settings");
            rules = defaults;
        }

        List<Belt> belts = new ArrayList<>();
        for (Map<?, ?> entry : yaml.getMapList("belts")) {
            try {
                Object min = entry.get("min-rating");
                belts.add(new Belt(String.valueOf(entry.get("name")), String.valueOf(entry.get("color")),
                        min instanceof Number number ? number.intValue() : Integer.parseInt(String.valueOf(min))));
            } catch (RuntimeException e) {
                warnings.add("ranked.yml: belt " + entry + " is invalid (" + e.getMessage() + "), skipped");
            }
        }
        if (belts.isEmpty()) {
            warnings.add("ranked.yml: no valid belts, using the default belts");
            belts = DEFAULT_BELTS;
        }
        BeltLadder ladder = new BeltLadder(belts, (int) in.number("dan-ranks-top", 10, 0, 100));

        SearchWindow window;
        try {
            window = new SearchWindow(
                    (int) in.number("matchmaking.search-range", 75, 0, 10_000),
                    (int) in.number("matchmaking.widen-by", 25, 0, 10_000),
                    Math.max(1, in.duration("matchmaking.widen-every", Duration.ofSeconds(5)).toMillis()),
                    (int) in.number("matchmaking.max-range", 500, 0, 10_000));
        } catch (IllegalArgumentException e) {
            warnings.add("ranked.yml: matchmaking – " + e.getMessage() + ", using the defaults");
            window = SearchWindow.DEFAULT;
        }

        List<Double> factors = new ArrayList<>();
        for (Object value : yaml.getList("repeat-opponents.factors", List.of(1.0, 0.75, 0.5, 0.25))) {
            if (value instanceof Number number && number.doubleValue() >= 0 && number.doubleValue() <= 1) {
                factors.add(number.doubleValue());
            } else {
                warnings.add("ranked.yml: repeat-opponents.factors value '" + value + "' must be between 0 and 1, skipped");
            }
        }
        if (factors.isEmpty()) {
            factors = List.of(1.0);
        }

        SoftReset reset;
        try {
            reset = new SoftReset(in.number("seasons.soft-reset.keep", 0.5, 0, 1),
                    in.number("seasons.soft-reset.deviation", 250, 1, 1_000));
        } catch (IllegalArgumentException e) {
            reset = SoftReset.DEFAULT;
        }

        List<SeasonReward> rewards = new ArrayList<>();
        for (Map<?, ?> entry : yaml.getMapList("seasons.rewards")) {
            Object belt = entry.get("belt");
            Object top = entry.get("top");
            Object commands = entry.get("commands");
            int topValue = top instanceof Number number ? number.intValue() : 0;
            if (!(commands instanceof List<?> list) || list.isEmpty() || (belt == null && topValue <= 0)) {
                warnings.add("ranked.yml: reward " + entry + " needs 'belt' or 'top' and a list of 'commands', skipped");
                continue;
            }
            String beltName = belt == null ? null : String.valueOf(belt);
            if (beltName != null && ladder.belts().stream().noneMatch(b -> b.name().equalsIgnoreCase(beltName))) {
                warnings.add("ranked.yml: reward belt '" + beltName + "' does not exist, skipped");
                continue;
            }
            rewards.add(new SeasonReward(beltName, topValue, list.stream().map(String::valueOf).toList()));
        }

        String firstSeason = yaml.getString("seasons.first-season-name", "Season 1").strip();
        return new RankedSettings(rules, ladder, window,
                in.duration("matchmaking.rematch-cooldown", Duration.ofMinutes(2)),
                in.number("matchmaking.uncertainty-share", 1.0, 0, 3),
                in.duration("repeat-opponents.window", Duration.ofHours(24)), List.copyOf(factors),
                firstSeason.isEmpty() || firstSeason.length() > 64 ? "Season 1" : firstSeason, reset,
                List.copyOf(rewards), in.duration("leaderboards.refresh", Duration.ofSeconds(60)),
                (int) in.number("leaderboards.size", 100, 21, 1_000));
    }

    /** Typed reads with defaults and warnings. */
    private record Reader(ConfigurationSection yaml, List<String> warnings) {

        double number(String path, double fallback, double min, double max) {
            if (!yaml.isSet(path)) {
                return fallback;
            }
            Object value = yaml.get(path);
            if (!(value instanceof Number number) || number.doubleValue() < min || number.doubleValue() > max) {
                warnings.add("ranked.yml: " + path + " '" + value + "' must be a number from " + min + " to " + max
                        + ", using " + fallback);
                return fallback;
            }
            return number.doubleValue();
        }

        Duration duration(String path, Duration fallback) {
            String value = yaml.getString(path);
            if (value == null) {
                return fallback;
            }
            try {
                return Durations.parse(value);
            } catch (IllegalArgumentException e) {
                warnings.add("ranked.yml: " + path + " – " + e.getMessage() + ", using " + Durations.format(fallback));
                return fallback;
            }
        }
    }
}
