package gg.kumite.core.rating;

import java.util.List;

/**
 * Rates a ranked 1v1: Glicko-2 with one rating period per game, uncertainty growth for inactive players, a
 * reduced rating change for repeated opponents, placements and the peak rating.
 */
public final class RatingCalculator {

    /** Result of one game. */
    public enum Score {
        WIN(1),
        DRAW(0.5),
        LOSS(0);

        private final double value;

        Score(double value) {
            this.value = value;
        }

        public double value() {
            return value;
        }

        public Score opposite() {
            return switch (this) {
                case WIN -> LOSS;
                case DRAW -> DRAW;
                case LOSS -> WIN;
            };
        }
    }

    /** Both players after the game. */
    public record Outcome(PlayerRating first, PlayerRating second) {
    }

    private final RatingRules rules;
    private final Glicko2 glicko;

    public RatingCalculator(RatingRules rules) {
        this.rules = rules;
        this.glicko = new Glicko2(rules.tau());
    }

    public RatingRules rules() {
        return rules;
    }

    /**
     * Rates a game between two players.
     *
     * @param first       the first player before the game
     * @param second      the second player before the game
     * @param firstScore  result of the first player
     * @param factor      share of the rating change that counts (1 = all, less for repeated opponents)
     * @param now         epoch millis of the game
     */
    public Outcome rate(PlayerRating first, PlayerRating second, Score firstScore, double factor, long now) {
        if (factor < 0 || factor > 1) {
            throw new IllegalArgumentException("factor must be between 0 and 1");
        }
        Glicko2.Rating a = beforeGame(first, now);
        Glicko2.Rating b = beforeGame(second, now);
        Glicko2.Rating newA = glicko.update(a, List.of(new Glicko2.Game(b, firstScore.value())));
        Glicko2.Rating newB = glicko.update(b, List.of(new Glicko2.Game(a, firstScore.opposite().value())));
        return new Outcome(after(first, a, newA, firstScore, factor, now),
                after(second, b, newB, firstScore.opposite(), factor, now));
    }

    /** The player's rating with the uncertainty grown for the time they did not play. */
    Glicko2.Rating beforeGame(PlayerRating player, long now) {
        Glicko2.Rating rating = player.glicko();
        if (player.lastPlayed() > 0 && rules.inactivityPeriodMillis() > 0 && now > player.lastPlayed()) {
            rating = glicko.idle(rating, (double) (now - player.lastPlayed()) / rules.inactivityPeriodMillis());
        }
        return clamp(rating);
    }

    private PlayerRating after(PlayerRating before, Glicko2.Rating start, Glicko2.Rating rated, Score score,
                               double factor, long now) {
        Glicko2.Rating clamped = clamp(rated);
        double rating = start.rating() + (clamped.rating() - start.rating()) * factor;
        int placementsLeft = Math.max(0, before.placementsLeft() - 1);
        double peak = placementsLeft == 0 ? Math.max(before.isPlaced() ? before.peak() : rating, rating) : rating;
        return new PlayerRating(rating, clamped.deviation(), clamped.volatility(), before.games() + 1,
                before.wins() + (score == Score.WIN ? 1 : 0), before.losses() + (score == Score.LOSS ? 1 : 0),
                placementsLeft, peak, now);
    }

    private Glicko2.Rating clamp(Glicko2.Rating rating) {
        double deviation = Math.clamp(rating.deviation(), rules.minDeviation(), rules.maxDeviation());
        return deviation == rating.deviation() ? rating
                : new Glicko2.Rating(rating.rating(), deviation, rating.volatility());
    }
}
