package gg.kumite.paper.message;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.kumite.paper.config.ConfigService;
import gg.kumite.paper.config.Theme;
import gg.kumite.paper.util.BundledResources;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class MessageFilesTest {

    private final BundledResources resources = new BundledResources(getClass().getClassLoader());

    static Stream<String> languages() {
        return ConfigService.BUNDLED_LANGUAGES.stream();
    }

    /** Every message exists and renders without unresolved tags (catches typos in tags and placeholders). */
    @ParameterizedTest
    @MethodSource("languages")
    void everyMessageExistsAndRendersCleanly(String language) throws Exception {
        List<String> warnings = new ArrayList<>();
        MessageBundle bundle = MessageBundle.load(yaml(language), language, Theme.DEFAULT, warnings);

        assertThat(warnings).isEmpty();
        for (Message message : Message.values()) {
            MessageTemplate template = bundle.template(message);
            assertThat(template.chat() + template.actionbar() + template.title()).as(message.path()).isNotBlank();
            TagResolver placeholders = TagResolver.resolver(message.placeholders().stream()
                    .map(name -> Placeholder.unparsed(name, "X"))
                    .toList());
            for (String part : List.of(template.chat(), template.actionbar(), template.title(), template.subtitle())) {
                if (!part.isEmpty()) {
                    String plain = PlainTextComponentSerializer.plainText().serialize(bundle.render(part, placeholders));
                    assertThat(plain).as(language + ": " + message.path()).doesNotContainPattern("<[a-zA-Z_:#-]+>");
                }
            }
        }
    }

    @Test
    void bundledLanguagesHaveExactlyTheSameKeys() throws Exception {
        YamlConfiguration english = yaml("en");
        for (String language : ConfigService.BUNDLED_LANGUAGES) {
            assertThat(yaml(language).getKeys(true)).as(language).isEqualTo(english.getKeys(true));
        }
    }

    @Test
    void parsesSoundsWithOptionalNamespaceVolumeAndPitch() {
        assertThat(MessageTemplate.parseSound("block.note_block.pling"))
                .isEqualTo(Sound.sound(Key.key("block.note_block.pling"), Sound.Source.MASTER, 1f, 1f));
        assertThat(MessageTemplate.parseSound("minecraft:ui.button.click:0.5:1.2"))
                .isEqualTo(Sound.sound(Key.key("ui.button.click"), Sound.Source.MASTER, 0.5f, 1.2f));
        assertThat(MessageTemplate.parseSound("entity.player.levelup:0.3"))
                .isEqualTo(Sound.sound(Key.key("entity.player.levelup"), Sound.Source.MASTER, 0.3f, 1f));
        assertThatThrownBy(() -> MessageTemplate.parseSound("Not A Sound")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> MessageTemplate.parseSound("block.note_block.pling:1:5")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void consoleGetsActionBarTextInChatWhenAMessageHasNoChatPart() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("""
                prefix: "P "
                admin:
                  help:
                    actionbar: "<prefix><accent>only action bar</accent>"
                    sound: "block.note_block.pling"
                """);
        MessageService service = new MessageService(MessageBundle.load(yaml, "test", Theme.DEFAULT, new ArrayList<>()));
        List<Component> received = new ArrayList<>();
        Audience console = new Audience() {
            @Override
            public void sendMessage(Component message) {
                received.add(message);
            }
        };

        service.send(console, Message.ADMIN_HELP);

        assertThat(received).singleElement()
                .extracting(PlainTextComponentSerializer.plainText()::serialize)
                // The prefix is branding and uses the theme's small caps even in front of admin messages.
                .isEqualTo("ᴘ only action bar");
    }

    private YamlConfiguration yaml(String language) throws IOException, InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(resources.read("messages/" + language + ".yml"));
        return yaml;
    }
}
