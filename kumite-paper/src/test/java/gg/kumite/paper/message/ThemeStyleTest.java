package gg.kumite.paper.message;

import static org.assertj.core.api.Assertions.assertThat;

import gg.kumite.paper.config.Theme;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class ThemeStyleTest {

    private final MessageBundle bundle = MessageBundle.load(new YamlConfiguration(), "en", Theme.DEFAULT, new ArrayList<>());

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    @Test
    void playerTextsUseSmallCapsButKeepPlayerNamesNumbersAndCommands() {
        Component rendered = bundle.render("<primary>Opponent:</primary> <player> <muted>(<ping> ms) · /leave",
                TagResolverList.of(MessageService.placeholder("player", "Steve_42"), MessageService.placeholder("ping", 35)));

        assertThat(plain(rendered)).isEqualTo("ᴏᴘᴘᴏɴᴇɴᴛ: Steve_42 (35 ᴍꜱ) · /leave");
    }

    @Test
    void kitNamesWrittenByAdminsAreStyledToo() {
        Component rendered = bundle.render("<kit>", MessageService.formatted("kit", "<#E5484D>NoDebuff"));

        assertThat(plain(rendered)).isEqualTo("ɴᴏᴅᴇʙᴜꜰꜰ");
    }

    @Test
    void gradientTagsColorEveryLetter() {
        Component rendered = bundle.render("<brand>Kumite</brand>", TagResolverList.of());

        List<TextColor> colors = new ArrayList<>();
        collectColors(rendered, colors);
        assertThat(plain(rendered)).isEqualTo("ᴋᴜᴍɪᴛᴇ");
        assertThat(colors).hasSize(6).doesNotHaveDuplicates();
        assertThat(colors.getFirst()).isEqualTo(TextColor.fromHexString("#ff416c"));
    }

    @Test
    void adminMessagesKeepNormalLetters() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("admin.help", "<brand>Use</brand> /kumite reload");
        yaml.set("general.busy", "Finish what you are doing first.");
        MessageService messages = new MessageService(MessageBundle.load(yaml, "en", Theme.DEFAULT, new ArrayList<>()));
        List<Component> received = new ArrayList<>();
        Audience console = new Audience() {
            @Override
            public void sendMessage(Component message) {
                received.add(message);
            }
        };

        messages.send(console, Message.ADMIN_HELP);
        messages.send(console, Message.GENERAL_BUSY);

        assertThat(received).extracting(ThemeStyleTest::plain)
                .containsExactly("Use /kumite reload", "ꜰɪɴɪꜱʜ ᴡʜᴀᴛ ʏᴏᴜ ᴀʀᴇ ᴅᴏɪɴɢ ꜰɪʀꜱᴛ.");
    }

    private static void collectColors(Component component, List<TextColor> colors) {
        if (component instanceof net.kyori.adventure.text.TextComponent text && !text.content().isEmpty()) {
            colors.add(text.color());
        }
        component.children().forEach(child -> collectColors(child, colors));
    }

    /** Small helper so the tests read like the production calls. */
    private static final class TagResolverList {
        static net.kyori.adventure.text.minimessage.tag.resolver.TagResolver of(
                net.kyori.adventure.text.minimessage.tag.resolver.TagResolver... resolvers) {
            return net.kyori.adventure.text.minimessage.tag.resolver.TagResolver.resolver(resolvers);
        }
    }
}
