package gg.kumite.core.player;

import static org.assertj.core.api.Assertions.assertThat;

import gg.kumite.core.player.PlayerSettings.Toggle;
import org.junit.jupiter.api.Test;

class PlayerSettingsTest {

    @Test
    void togglesChangeOnlyThemselves() {
        PlayerSettings settings = PlayerSettings.DEFAULT.with(Toggle.DUEL_REQUESTS, false);

        assertThat(settings.get(Toggle.DUEL_REQUESTS)).isFalse();
        for (Toggle toggle : Toggle.values()) {
            if (toggle != Toggle.DUEL_REQUESTS) {
                assertThat(settings.get(toggle)).as(toggle.id()).isTrue();
            }
        }
        assertThat(settings.with(Toggle.DUEL_REQUESTS, true)).isEqualTo(PlayerSettings.DEFAULT);
    }

    @Test
    void trimsPerKit() {
        PlayerSettings settings = PlayerSettings.DEFAULT.withTrim("nodebuff", "silence|gold").withTrim("sumo", "rib|iron");

        assertThat(settings.trim("nodebuff")).isEqualTo("silence|gold");
        assertThat(settings.withTrim("nodebuff", null).trim("nodebuff")).isNull();
        assertThat(settings.withTrim("nodebuff", null).trim("sumo")).isEqualTo("rib|iron");
        assertThat(PlayerSettings.DEFAULT.trims()).isEmpty();
    }
}
