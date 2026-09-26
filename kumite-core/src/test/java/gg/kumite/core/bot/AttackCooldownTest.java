package gg.kumite.core.bot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class AttackCooldownTest {

    private static final double SWORD = 1.6;

    @Test
    void aSwordChargesInTwelveAndAHalfTicks() {
        assertThat(AttackCooldown.ticks(SWORD)).isEqualTo(12.5);
        assertThat(AttackCooldown.charge(0, SWORD)).isEqualTo(0.04, within(1e-9));
        assertThat(AttackCooldown.charge(6, SWORD)).isEqualTo(0.52, within(1e-9));
        assertThat(AttackCooldown.charge(12, SWORD)).isEqualTo(1.0);
        assertThat(AttackCooldown.charge(100, SWORD)).isEqualTo(1.0);
    }

    @Test
    void earlyHitsDoLessDamageLikeForPlayers() {
        // Diamond sword (7) with Sharpness II (+1.5).
        assertThat(AttackCooldown.damage(7, 1.5, 1)).isEqualTo(8.5, within(1e-9));
        assertThat(AttackCooldown.damage(7, 1.5, 0.5)).isEqualTo(7 * 0.4 + 0.75, within(1e-9));
        assertThat(AttackCooldown.damage(7, 1.5, 0)).isEqualTo(1.4, within(1e-9));
    }
}
