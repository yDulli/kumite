package gg.kumite.core.bot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class BotMovementTest {

    private final BotDifficulty hard = new BotDifficulty("hard", 3.0, 8, 0.9, 0.27, 0.12, 0.4, true, 1.0);

    @Test
    void walksStraightAtAFarTarget() {
        double[] velocity = BotMovement.velocity(0, 10, hard, 1);

        assertThat(velocity[1]).isGreaterThan(0.2);
        assertThat(Math.hypot(velocity[0], velocity[1])).isLessThanOrEqualTo(hard.speed() * 1.1 + 1e-9);
    }

    @Test
    void circlesInFightingRange() {
        double[] left = BotMovement.velocity(0, 2.2, hard, 1);
        double[] right = BotMovement.velocity(0, 2.2, hard, -1);

        assertThat(Math.abs(left[0])).isGreaterThan(Math.abs(left[1]));
        assertThat(left[0]).isCloseTo(-right[0], within(1e-9));
    }

    @Test
    void backsOffWhenTooClose() {
        assertThat(BotMovement.velocity(0, 0.8, hard, 1)[1]).isLessThan(0);
        assertThat(BotMovement.velocity(0, 0, hard, 1)).containsExactly(0, 0);
    }

    @Test
    void looksAtTheTarget() {
        assertThat(BotMovement.yaw(0, 1)).isCloseTo(0f, within(1e-4f));
        assertThat(BotMovement.yaw(-1, 0)).isCloseTo(90f, within(1e-4f));
        assertThat(BotMovement.pitch(-1, 1)).isCloseTo(45f, within(1e-4f));
    }

    @Test
    void attackIntervalFollowsTheClickRate() {
        assertThat(hard.attackInterval()).isEqualTo(3);
        assertThat(new BotDifficulty("easy", 2.5, 2, 0.5, 0.2, 0, 0, false, 1).attackInterval()).isEqualTo(10);
        assertThatThrownBy(() -> new BotDifficulty("broken", 0, 5, 1, 0.2, 0, 0, false, 1))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
