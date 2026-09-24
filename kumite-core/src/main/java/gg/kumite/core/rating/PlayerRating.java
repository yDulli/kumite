package gg.kumite.core.rating;

/**
 * A player's ranked standing in one kit and season.
 *
 * @param rating         Glicko rating
 * @param deviation      rating deviation (uncertainty)
 * @param volatility     Glicko-2 volatility
 * @param games          ranked games (including draws)
 * @param wins           ranked wins
 * @param losses         ranked losses
 * @param placementsLeft placement games still to play; 0 = placed (belt and leaderboard)
 * @param peak           highest rating since being placed
 * @param lastPlayed     epoch millis of the last ranked game, 0 = never
 */
public record PlayerRating(double rating, double deviation, double volatility, int games, int wins, int losses,
                           int placementsLeft, double peak, long lastPlayed) {

    public boolean isPlaced() {
        return placementsLeft == 0;
    }

    /** The rating as shown to players. */
    public int displayRating() {
        return (int) Math.round(rating);
    }

    public int draws() {
        return games - wins - losses;
    }

    public Glicko2.Rating glicko() {
        return new Glicko2.Rating(rating, deviation, volatility);
    }
}
