package gg.kumite.core.rating;

import java.util.List;

/**
 * The Glicko-2 rating system as described by Mark E. Glickman in "Example of the Glicko-2 system" (2013).
 *
 * <p>Ratings are kept on the familiar Glicko scale (1500 ± 350); the algorithm converts to the internal Glicko-2
 * scale and back. One call to {@link #update} is one rating period; Kumite uses one period per ranked match and
 * {@link #idle} for the time a player did not play.
 */
public final class Glicko2 {

    /** Conversion factor between the Glicko and Glicko-2 scale. */
    public static final double SCALE = 173.7178;
    private static final double BASE = 1500.0;
    private static final double CONVERGENCE = 0.000001;
    private static final int MAX_ITERATIONS = 100;

    /**
     * A rating on the Glicko scale.
     *
     * @param rating     rating, e.g. 1500
     * @param deviation  rating deviation (uncertainty), e.g. 350
     * @param volatility expected fluctuation, e.g. 0.06
     */
    public record Rating(double rating, double deviation, double volatility) {

        public Rating {
            if (!Double.isFinite(rating) || !Double.isFinite(deviation) || deviation <= 0
                    || !Double.isFinite(volatility) || volatility <= 0) {
                throw new IllegalArgumentException("Invalid rating " + rating + " ± " + deviation + " σ " + volatility);
            }
        }
    }

    /**
     * One game of the period.
     *
     * @param opponent the opponent's rating before the period
     * @param score    1 = win, 0.5 = draw, 0 = loss
     */
    public record Game(Rating opponent, double score) {
    }

    private final double tau;

    /**
     * @param tau system constant τ that limits volatility changes; Glickman suggests 0.3 to 1.2
     */
    public Glicko2(double tau) {
        if (!(tau > 0) || !Double.isFinite(tau)) {
            throw new IllegalArgumentException("tau must be positive");
        }
        this.tau = tau;
    }

    /** Rates one period of games. Without games only the deviation grows (see {@link #idle}). */
    public Rating update(Rating player, List<Game> games) {
        double mu = (player.rating() - BASE) / SCALE;
        double phi = player.deviation() / SCALE;
        double sigma = player.volatility();
        if (games.isEmpty()) {
            return new Rating(player.rating(), SCALE * Math.sqrt(phi * phi + sigma * sigma), sigma);
        }

        // Step 3 and 4: estimated variance v and improvement Δ.
        double inverseV = 0;
        double sum = 0;
        for (Game game : games) {
            double muJ = (game.opponent().rating() - BASE) / SCALE;
            double phiJ = game.opponent().deviation() / SCALE;
            double g = g(phiJ);
            double e = expected(mu, muJ, g);
            inverseV += g * g * e * (1 - e);
            sum += g * (game.score() - e);
        }
        double v = 1 / inverseV;
        double delta = v * sum;

        // Step 5: new volatility (Illinois algorithm).
        double newSigma = volatility(phi, sigma, v, delta);

        // Step 6 to 8: new deviation and rating.
        double phiStar = Math.sqrt(phi * phi + newSigma * newSigma);
        double newPhi = 1 / Math.sqrt(1 / (phiStar * phiStar) + 1 / v);
        double newMu = mu + newPhi * newPhi * sum;
        return new Rating(SCALE * newMu + BASE, SCALE * newPhi, newSigma);
    }

    /** The deviation after {@code periods} rating periods without games (may be fractional). */
    public Rating idle(Rating player, double periods) {
        if (periods <= 0) {
            return player;
        }
        double phi = player.deviation() / SCALE;
        double sigma = player.volatility();
        return new Rating(player.rating(), SCALE * Math.sqrt(phi * phi + periods * sigma * sigma), sigma);
    }

    /** Probability that a player with {@code rating} beats {@code opponent} (0–1). */
    public static double winProbability(Rating player, Rating opponent) {
        double mu = (player.rating() - BASE) / SCALE;
        double muJ = (opponent.rating() - BASE) / SCALE;
        return expected(mu, muJ, g(opponent.deviation() / SCALE));
    }

    private double volatility(double phi, double sigma, double v, double delta) {
        double a = Math.log(sigma * sigma);
        double deltaSquared = delta * delta;
        double phiSquared = phi * phi;
        double valueA = a;
        double valueB;
        if (deltaSquared > phiSquared + v) {
            valueB = Math.log(deltaSquared - phiSquared - v);
        } else {
            int k = 1;
            while (f(a - k * tau, deltaSquared, phiSquared, v, a) < 0) {
                k++;
            }
            valueB = a - k * tau;
        }
        double fA = f(valueA, deltaSquared, phiSquared, v, a);
        double fB = f(valueB, deltaSquared, phiSquared, v, a);
        for (int i = 0; i < MAX_ITERATIONS && Math.abs(valueB - valueA) > CONVERGENCE; i++) {
            double valueC = valueA + (valueA - valueB) * fA / (fB - fA);
            double fC = f(valueC, deltaSquared, phiSquared, v, a);
            if (fC * fB <= 0) {
                valueA = valueB;
                fA = fB;
            } else {
                fA = fA / 2;
            }
            valueB = valueC;
            fB = fC;
        }
        return Math.exp(valueA / 2);
    }

    private double f(double x, double deltaSquared, double phiSquared, double v, double a) {
        double ex = Math.exp(x);
        double denominator = phiSquared + v + ex;
        return ex * (deltaSquared - phiSquared - v - ex) / (2 * denominator * denominator) - (x - a) / (tau * tau);
    }

    private static double g(double phi) {
        return 1 / Math.sqrt(1 + 3 * phi * phi / (Math.PI * Math.PI));
    }

    private static double expected(double mu, double muJ, double g) {
        return 1 / (1 + Math.exp(-g * (mu - muJ)));
    }
}
