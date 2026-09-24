package gg.kumite.core.rating;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import gg.kumite.core.rating.Glicko2.Game;
import gg.kumite.core.rating.Glicko2.Rating;
import java.util.List;
import org.junit.jupiter.api.Test;

class Glicko2Test {

    private final Glicko2 glicko = new Glicko2(0.5);

    /**
     * The worked example of Glickman's paper "Example of the Glicko-2 system" (2013): a 1500/200/0.06 player beats
     * a 1400/30 player and loses to 1550/100 and 1700/300 in one period, τ = 0.5.
     */
    @Test
    void matchesTheExampleOfGlickmansPaper() {
        Rating player = new Rating(1500, 200, 0.06);
        List<Game> games = List.of(
                new Game(new Rating(1400, 30, 0.06), 1),
                new Game(new Rating(1550, 100, 0.06), 0),
                new Game(new Rating(1700, 300, 0.06), 0));

        Rating updated = glicko.update(player, games);

        assertThat(updated.rating()).isCloseTo(1464.06, within(0.01));
        assertThat(updated.deviation()).isCloseTo(151.52, within(0.01));
        assertThat(updated.volatility()).isCloseTo(0.05999, within(0.00001));
    }

    @Test
    void aPeriodWithoutGamesOnlyRaisesTheDeviation() {
        Rating player = new Rating(1500, 200, 0.06);

        Rating idle = glicko.update(player, List.of());

        assertThat(idle.rating()).isEqualTo(1500);
        // φ* = √(φ² + σ²) of the paper's step 6, back on the Glicko scale.
        assertThat(idle.deviation()).isCloseTo(Glicko2.SCALE * Math.sqrt(Math.pow(200 / Glicko2.SCALE, 2) + 0.0036),
                within(1e-9));
        assertThat(glicko.idle(player, 1)).isEqualTo(idle);
        assertThat(glicko.idle(player, 0)).isEqualTo(player);
        assertThat(glicko.idle(player, 30).deviation()).isGreaterThan(idle.deviation());
    }

    @Test
    void equalPlayersMoveSymmetrically() {
        Rating a = new Rating(1500, 350, 0.06);
        Rating b = new Rating(1500, 350, 0.06);

        Rating winner = glicko.update(a, List.of(new Game(b, 1)));
        Rating loser = glicko.update(b, List.of(new Game(a, 0)));

        assertThat(winner.rating() - 1500).isCloseTo(1500 - loser.rating(), within(1e-9));
        assertThat(winner.rating()).isGreaterThan(1600);
        assertThat(winner.deviation()).isLessThan(350);
    }

    @Test
    void aDrawBetweenEqualsChangesNoRating() {
        Rating a = new Rating(1500, 120, 0.06);

        Rating drawn = glicko.update(a, List.of(new Game(a, 0.5)));

        assertThat(drawn.rating()).isCloseTo(1500, within(1e-9));
    }

    @Test
    void beatingAStrongerPlayerIsWorthMore() {
        Rating player = new Rating(1500, 80, 0.06);

        double vsWeak = glicko.update(player, List.of(new Game(new Rating(1300, 80, 0.06), 1))).rating();
        double vsStrong = glicko.update(player, List.of(new Game(new Rating(1800, 80, 0.06), 1))).rating();

        assertThat(vsStrong - 1500).isGreaterThan(vsWeak - 1500);
        assertThat(Glicko2.winProbability(player, new Rating(1800, 80, 0.06))).isLessThan(0.2);
    }

    @Test
    void rejectsInvalidValues() {
        assertThatThrownBy(() -> new Rating(1500, 0, 0.06)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Rating(Double.NaN, 100, 0.06)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Glicko2(0)).isInstanceOf(IllegalArgumentException.class);
    }
}
