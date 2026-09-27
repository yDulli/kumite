package gg.kumite.core.clan;

/**
 * Elo for clans: every war moves both ratings by the same amount, more when the weaker clan wins. Clans are few and
 * wars rare, so a plain Elo with a fixed K is enough (no rating deviation like Glicko-2 for players).
 */
public final class ClanWarRating {

    private ClanWarRating() {
    }

    /** The chance of the first clan to win, 0–1. */
    public static double expected(double first, double second) {
        return 1 / (1 + Math.pow(10, (second - first) / 400));
    }

    /**
     * New ratings after a war.
     *
     * @param scoreOfFirst 1 won, 0.5 draw, 0 lost
     * @param k            the largest possible change
     * @return {new rating of the first clan, new rating of the second clan}
     */
    public static double[] update(double first, double second, double scoreOfFirst, double k) {
        if (scoreOfFirst < 0 || scoreOfFirst > 1) {
            throw new IllegalArgumentException("score must be between 0 and 1");
        }
        double change = k * (scoreOfFirst - expected(first, second));
        return new double[] {first + change, second - change};
    }
}
