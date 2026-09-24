package gg.kumite.core.rating;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import gg.kumite.core.rating.RatingCalculator.Outcome;
import gg.kumite.core.rating.RatingCalculator.Score;
import org.junit.jupiter.api.Test;

class RatingCalculatorTest {

    private static final long DAY = 86_400_000L;
    private final RatingRules rules = RatingRules.DEFAULT;
    private final RatingCalculator calculator = new RatingCalculator(rules);

    @Test
    void newPlayersStartAt1500WithPlacements() {
        PlayerRating fresh = rules.newPlayer();

        assertThat(fresh.displayRating()).isEqualTo(1500);
        assertThat(fresh.deviation()).isEqualTo(350);
        assertThat(fresh.placementsLeft()).isEqualTo(5);
        assertThat(fresh.isPlaced()).isFalse();
    }

    @Test
    void aWinRaisesTheWinnerAndCountsThePlacement() {
        Outcome outcome = calculator.rate(rules.newPlayer(), rules.newPlayer(), Score.WIN, 1, 1_000);

        assertThat(outcome.first().rating()).isGreaterThan(1500);
        assertThat(outcome.second().rating()).isLessThan(1500);
        assertThat(outcome.first().rating() - 1500).isCloseTo(1500 - outcome.second().rating(), within(1e-9));
        assertThat(outcome.first().wins()).isEqualTo(1);
        assertThat(outcome.second().losses()).isEqualTo(1);
        assertThat(outcome.first().games()).isEqualTo(1);
        assertThat(outcome.first().placementsLeft()).isEqualTo(4);
        assertThat(outcome.first().lastPlayed()).isEqualTo(1_000);
    }

    @Test
    void theFactorScalesOnlyTheRatingChange() {
        PlayerRating a = rules.newPlayer();
        PlayerRating b = rules.newPlayer();

        Outcome full = calculator.rate(a, b, Score.WIN, 1, 0);
        Outcome half = calculator.rate(a, b, Score.WIN, 0.5, 0);
        Outcome none = calculator.rate(a, b, Score.WIN, 0, 0);

        assertThat(half.first().rating() - 1500).isCloseTo((full.first().rating() - 1500) / 2, within(1e-9));
        assertThat(none.first().rating()).isEqualTo(1500);
        assertThat(half.first().deviation()).isEqualTo(full.first().deviation());
        assertThat(none.first().wins()).isEqualTo(1);
        assertThatThrownBy(() -> calculator.rate(a, b, Score.WIN, 1.5, 0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aDrawCountsAsGameButNeitherWinNorLoss() {
        Outcome outcome = calculator.rate(rules.newPlayer(), rules.newPlayer(), Score.DRAW, 1, 0);

        assertThat(outcome.first().games()).isEqualTo(1);
        assertThat(outcome.first().draws()).isEqualTo(1);
        assertThat(outcome.first().rating()).isCloseTo(1500, within(1e-9));
    }

    @Test
    void theDeviationStaysWithinItsLimits() {
        PlayerRating player = rules.newPlayer();
        PlayerRating opponent = rules.newPlayer();
        for (int i = 0; i < 200; i++) {
            Outcome outcome = calculator.rate(player, opponent, i % 2 == 0 ? Score.WIN : Score.LOSS, 1, i);
            player = outcome.first();
            opponent = outcome.second();
        }
        // Many games: the uncertainty settles, but never below the minimum.
        assertThat(player.deviation()).isBetween(rules.minDeviation(), 100.0);

        // A very certain, calm player would drop below the minimum without the limit.
        PlayerRating settled = new PlayerRating(1500, 50, 0.01, 300, 150, 150, 0, 1600, 10);
        PlayerRating steady = new PlayerRating(1500, 50, 0.01, 300, 150, 150, 0, 1600, 10);
        assertThat(calculator.rate(settled, steady, Score.WIN, 1, 10).first().deviation()).isEqualTo(rules.minDeviation());

        PlayerRating longGone = new PlayerRating(1700, 60, 0.06, 50, 30, 20, 0, 1750, 1);
        assertThat(calculator.beforeGame(longGone, 100_000 * DAY).deviation()).isEqualTo(rules.maxDeviation());
    }

    @Test
    void inactivityRaisesTheUncertaintySoTheNextGameMovesMore() {
        PlayerRating active = new PlayerRating(1600, 60, 0.06, 40, 25, 15, 0, 1650, 100 * DAY);
        PlayerRating inactive = new PlayerRating(1600, 60, 0.06, 40, 25, 15, 0, 1650, 10 * DAY);
        PlayerRating opponent = new PlayerRating(1600, 60, 0.06, 40, 20, 20, 0, 1620, 100 * DAY);

        double activeGain = calculator.rate(active, opponent, Score.WIN, 1, 100 * DAY).first().rating() - 1600;
        double inactiveGain = calculator.rate(inactive, opponent, Score.WIN, 1, 100 * DAY).first().rating() - 1600;

        assertThat(inactiveGain).isGreaterThan(activeGain);
    }

    @Test
    void peakStartsWithTheLastPlacementAndOnlyGrows() {
        PlayerRating lastPlacement = new PlayerRating(1500, 200, 0.06, 4, 2, 2, 1, 1500, 0);
        Outcome placed = calculator.rate(lastPlacement, rules.newPlayer(), Score.WIN, 1, 1);
        assertThat(placed.first().isPlaced()).isTrue();
        assertThat(placed.first().peak()).isEqualTo(placed.first().rating());

        Outcome lost = calculator.rate(placed.first(), rules.newPlayer(), Score.LOSS, 1, 2);
        assertThat(lost.first().peak()).isEqualTo(placed.first().peak());
        assertThat(lost.first().rating()).isLessThan(lost.first().peak());
    }

    @Test
    void softResetPullsTowardsTheStartAndRestartsPlacements() {
        PlayerRating strong = new PlayerRating(2100, 60, 0.07, 120, 90, 30, 0, 2150, 5);

        PlayerRating reset = new SoftReset(0.5, 250).apply(strong, rules);

        assertThat(reset.rating()).isEqualTo(1800);
        assertThat(reset.deviation()).isEqualTo(250);
        assertThat(reset.volatility()).isEqualTo(0.07);
        assertThat(reset.games()).isZero();
        assertThat(reset.placementsLeft()).isEqualTo(5);
        assertThat(new SoftReset(0, 400).apply(strong, rules).rating()).isEqualTo(1500);
        assertThat(new SoftReset(0, 400).apply(strong, rules).deviation()).isEqualTo(350);
        assertThat(new SoftReset(1, 50).apply(strong, rules).rating()).isEqualTo(2100);
    }
}
