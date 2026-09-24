package gg.kumite.core.match;

import static org.assertj.core.api.Assertions.assertThat;

import gg.kumite.core.util.Ulid;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CombatStatsTest {

    @Test
    void combosEndWhenTheOpponentHitsBack() {
        CombatStats stats = new CombatStats();
        stats.meleeHit(2, false);
        stats.meleeHit(2, true);
        stats.meleeHit(2, false);
        stats.damaged(1, false); // fall damage does not break a combo
        stats.meleeHit(2, false);
        stats.damaged(3, true);  // the opponent hits back
        stats.meleeHit(2, true);

        CombatStats.Summary summary = stats.summary();
        assertThat(summary.hits()).isEqualTo(5);
        assertThat(summary.longestCombo()).isEqualTo(4);
        assertThat(stats.combo()).isEqualTo(1);
        assertThat(summary.criticalHits()).isEqualTo(2);
        assertThat(summary.damageDealt()).isEqualTo(10);
        assertThat(summary.damageTaken()).isEqualTo(4);
    }

    @Test
    void accuraciesAreRoundedPercentages() {
        CombatStats stats = new CombatStats();
        for (int i = 0; i < 3; i++) {
            stats.arrowShot();
            stats.potionThrown();
        }
        stats.arrowHit(4);
        stats.potionMissed();
        stats.pearlThrown();
        stats.goldenAppleEaten();

        CombatStats.Summary summary = stats.summary();
        assertThat(summary.bowAccuracy()).isEqualTo(33);
        assertThat(summary.potionAccuracy()).isEqualTo(67);
        assertThat(summary.pearlsThrown()).isEqualTo(1);
        assertThat(summary.goldenApplesEaten()).isEqualTo(1);
        assertThat(new CombatStats().summary().bowAccuracy()).isZero();
    }

    @Test
    void otherDamageCountsWithoutHitOrCombo() {
        CombatStats stats = new CombatStats();
        stats.meleeHit(2, false);
        stats.otherDamage(6);

        CombatStats.Summary summary = stats.summary();
        assertThat(summary.hits()).isEqualTo(1);
        assertThat(stats.combo()).isEqualTo(1);
        assertThat(summary.damageDealt()).isEqualTo(8);
    }

    @Test
    void ulidsAreUniqueSortableAndValid() {
        Random random = new Random(5);
        Set<String> ids = new HashSet<>();
        String previous = "";
        for (int i = 0; i < 1000; i++) {
            String id = Ulid.next(1_790_000_000_000L + i, random);
            assertThat(id).hasSize(26);
            assertThat(Ulid.isValid(id)).isTrue();
            assertThat(id).isGreaterThan(previous);
            assertThat(ids.add(id)).isTrue();
            previous = id;
        }
        assertThat(Ulid.isValid("not-a-ulid")).isFalse();
        assertThat(Ulid.isValid("01ARZ3NDEKTSV4RRFFQ69G5FAV")).isTrue();
        assertThat(Ulid.isValid("81ARZ3NDEKTSV4RRFFQ69G5FAV")).isFalse();
        assertThat(Ulid.isValid("01ARZ3NDEKTSV4RRFFQ69G5FAU")).isFalse();
    }
}
