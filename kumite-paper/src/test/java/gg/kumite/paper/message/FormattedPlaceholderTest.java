package gg.kumite.paper.message;

import static org.assertj.core.api.Assertions.assertThat;

import gg.kumite.paper.config.Theme;
import java.util.ArrayList;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class FormattedPlaceholderTest {

    private static final Theme PLAIN = new Theme(Theme.DEFAULT.primary(), Theme.DEFAULT.accent(), Theme.DEFAULT.text(),
            Theme.DEFAULT.muted(), Theme.DEFAULT.success(), Theme.DEFAULT.error());

    private final MessageBundle bundle = MessageBundle.load(new YamlConfiguration(), "en", PLAIN, new ArrayList<>());

    @Test
    void anUnclosedColorInAKitNameDoesNotLeakIntoTheRestOfTheMessage() {
        Component rendered = bundle.render("Searching <kit> now",
                MessageService.formatted("kit", "<#E5484D>NoDebuff"));

        assertThat(PlainTextComponentSerializer.plainText().serialize(rendered)).isEqualTo("Searching NoDebuff now");
        Component tail = rendered.children().getLast();
        assertThat(PlainTextComponentSerializer.plainText().serialize(tail)).isEqualTo(" now");
        assertThat(tail.color()).isNull();
    }

    @Test
    void themeTagsWorkInsideFormattedValues() {
        Component rendered = bundle.render("<kit>", MessageService.formatted("kit", "<primary>Sumo"));

        Component sumo = rendered.children().isEmpty() ? rendered : rendered.children().getFirst();
        TextColor color = sumo.color() != null ? sumo.color()
                : sumo.children().stream().map(Component::color).filter(c -> c != null).findFirst().orElse(null);
        assertThat(color).isEqualTo(Theme.DEFAULT.primary());
        assertThat(color).isNotEqualTo(NamedTextColor.WHITE);
    }
}
