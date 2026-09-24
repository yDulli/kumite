package gg.kumite.core.stats;

import static org.assertj.core.api.Assertions.assertThat;

import gg.kumite.core.stats.KitStats.Result;
import org.junit.jupiter.api.Test;

class KitStatsTest {

    @Test
    void streaksCountWinsInARow() {
        KitStats stats = KitStats.EMPTY
                .after(Result.WIN, 1, 0)
                .after(Result.WIN, 1, 0)
                .after(Result.DRAW, 0, 0)
                .after(Result.WIN, 2, 1)
                .after(Result.LOSS, 0, 1)
                .after(Result.WIN, 1, 0);

        assertThat(stats.wins()).isEqualTo(4);
        assertThat(stats.losses()).isEqualTo(1);
        assertThat(stats.draws()).isEqualTo(1);
        assertThat(stats.kills()).isEqualTo(5);
        assertThat(stats.deaths()).isEqualTo(2);
        assertThat(stats.bestStreak()).isEqualTo(3);
        assertThat(stats.currentStreak()).isEqualTo(1);
        assertThat(stats.winRate()).isEqualTo(67);
    }

    @Test
    void mergingKits() {
        KitStats a = new KitStats(3, 1, 0, 3, 1, 3, 3);
        KitStats b = new KitStats(1, 4, 1, 2, 5, 0, 1);

        KitStats total = a.plus(b);

        assertThat(total.matches()).isEqualTo(10);
        assertThat(total.bestStreak()).isEqualTo(3);
        assertThat(KitStats.EMPTY.winRate()).isZero();
    }
}
