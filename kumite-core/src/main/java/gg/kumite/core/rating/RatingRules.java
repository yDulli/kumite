package gg.kumite.core.rating;

/**
 * How ratings are calculated (from ranked.yml).
 *
 * @param startRating          rating of new players
 * @param startDeviation       rating deviation of new players
 * @param startVolatility      volatility of new players
 * @param tau                  Glicko-2 system constant
 * @param minDeviation         the deviation never drops below this, so ratings keep moving
 * @param maxDeviation         the deviation never grows above this
 * @param inactivityPeriodMillis one Glicko-2 rating period without games per this time of inactivity; 0 = none
 * @param placements           ranked games before a player gets a belt and a leaderboard spot
 */
public record RatingRules(double startRating, double startDeviation, double startVolatility, double tau,
                          double minDeviation, double maxDeviation, long inactivityPeriodMillis, int placements) {

    public static final RatingRules DEFAULT = new RatingRules(1500, 350, 0.06, 0.5, 50, 350, 86_400_000L, 5);

    public RatingRules {
        if (!(startDeviation > 0) || !(startVolatility > 0) || !(tau > 0)) {
            throw new IllegalArgumentException("deviation, volatility and tau must be positive");
        }
        if (!(minDeviation > 0) || minDeviation > maxDeviation || startDeviation > maxDeviation) {
            throw new IllegalArgumentException("need 0 < min-deviation <= start-deviation <= max-deviation");
        }
        if (inactivityPeriodMillis < 0 || placements < 0) {
            throw new IllegalArgumentException("inactivity period and placements must not be negative");
        }
    }

    /** The rating of a player who never played this kit in this season. */
    public PlayerRating newPlayer() {
        return new PlayerRating(startRating, startDeviation, startVolatility, 0, 0, 0, placements, startRating, 0);
    }
}
