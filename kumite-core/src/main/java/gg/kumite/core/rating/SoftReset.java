package gg.kumite.core.rating;

/**
 * The rating a player starts a new season with: pulled towards the start rating, more uncertain, and with new
 * placement games.
 *
 * @param keep      share of the distance to the start rating that is kept (0 = full reset, 1 = no change)
 * @param deviation the deviation is raised to at least this
 */
public record SoftReset(double keep, double deviation) {

    public static final SoftReset DEFAULT = new SoftReset(0.5, 250);

    public SoftReset {
        if (keep < 0 || keep > 1) {
            throw new IllegalArgumentException("keep must be between 0 and 1");
        }
        if (!(deviation > 0)) {
            throw new IllegalArgumentException("deviation must be positive");
        }
    }

    /** The new season's rating derived from the old season's. */
    public PlayerRating apply(PlayerRating old, RatingRules rules) {
        double rating = rules.startRating() + (old.rating() - rules.startRating()) * keep;
        double newDeviation = Math.min(rules.maxDeviation(), Math.max(old.deviation(), deviation));
        return new PlayerRating(rating, newDeviation, old.volatility(), 0, 0, 0, rules.placements(), rating, 0);
    }
}
