package gg.kumite.core.text;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TextStyleTest {

    @Test
    void convertsLettersLikeTheMinecraftSmallFont() {
        assertThat(TextStyle.smallCaps("Kumite")).isEqualTo("ᴋᴜᴍɪᴛᴇ");
        assertThat(TextStyle.smallCaps("abcdefghijklmnopqrstuvwxyz")).isEqualTo("ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ");
        assertThat(TextStyle.smallCaps("QUEUE 1v1")).isEqualTo("ǫᴜᴇᴜᴇ 1ᴠ1");
    }

    @Test
    void keepsDigitsUmlautsAndSymbols() {
        assertThat(TextStyle.smallCaps("Größe: 42 · ❤")).isEqualTo("ɢʀößᴇ: 42 · ❤");
    }

    @Test
    void leavesTagsPlaceholdersAndClickActionsAlone() {
        assertThat(TextStyle.smallCaps("<primary>Hits:</primary> <accent><hits></accent>"))
                .isEqualTo("<primary>ʜɪᴛꜱ:</primary> <accent><hits></accent>");
        assertThat(TextStyle.smallCaps("<click:run_command:'/duel accept Max'>Accept</click>"))
                .isEqualTo("<click:run_command:'/duel accept Max'>ᴀᴄᴄᴇᴘᴛ</click>");
        assertThat(TextStyle.smallCaps("<hover:show_text:'a > b'>Hover</hover>"))
                .isEqualTo("<hover:show_text:'a > b'>ʜᴏᴠᴇʀ</hover>");
        assertThat(TextStyle.smallCaps("\\<not a tag>")).isEqualTo("\\<ɴᴏᴛ ᴀ ᴛᴀɢ>");
    }

    @Test
    void keepsCommandsTypeable() {
        assertThat(TextStyle.smallCaps("Type /leave to stop")).isEqualTo("ᴛʏᴘᴇ /leave ᴛᴏ ꜱᴛᴏᴘ");
        assertThat(TextStyle.smallCaps("<accent>/kiteditor</accent> or [/duel]")).isEqualTo("<accent>/kiteditor</accent> ᴏʀ [/duel]");
        assertThat(TextStyle.smallCaps("1/5 done")).isEqualTo("1/5 ᴅᴏɴᴇ");
    }

    @Test
    void replacesGradientTags() {
        Map<String, List<String>> gradients = Map.of("brand", List.of("#FF416C", "#FF4B2B"));

        assertThat(TextStyle.gradients("<brand><bold>Kumite</bold></brand> <accent>x</accent>", gradients))
                .isEqualTo("<gradient:#FF416C:#FF4B2B><bold>Kumite</bold></gradient> <accent>x</accent>");
        assertThat(TextStyle.gradients("no tags", gradients)).isEqualTo("no tags");
        assertThat(TextStyle.gradients("<brand>a</brand>", Map.of())).isEqualTo("<brand>a</brand>");
    }
}
