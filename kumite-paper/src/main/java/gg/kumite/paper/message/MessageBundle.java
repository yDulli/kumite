package gg.kumite.paper.message;

import gg.kumite.paper.config.Theme;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.configuration.ConfigurationSection;

/**
 * All messages of one language plus the MiniMessage instance that knows the theme tags. Immutable, so it can
 * be built off the main thread and swapped atomically on reload.
 */
public final class MessageBundle {

    private final String language;
    private final MiniMessage miniMessage;
    private final TagResolver prefix;
    private final Map<Message, MessageTemplate> templates;
    private final Map<String, String> texts;

    private MessageBundle(String language, MiniMessage miniMessage, TagResolver prefix,
                          Map<Message, MessageTemplate> templates, Map<String, String> texts) {
        this.language = language;
        this.miniMessage = miniMessage;
        this.prefix = prefix;
        this.templates = templates;
        this.texts = texts;
    }

    /**
     * Reads every {@link Message} from a message file.
     *
     * @param warnings receives missing messages and invalid sounds
     */
    public static MessageBundle load(ConfigurationSection yaml, String language, Theme theme, List<String> warnings) {
        MiniMessage miniMessage = MiniMessage.builder()
                .tags(TagResolver.resolver(TagResolver.standard(), themeTags(theme)))
                .build();
        String fileName = "messages/" + language + ".yml";
        Component prefix = miniMessage.deserialize(yaml.getString("prefix", ""));
        Map<Message, MessageTemplate> templates = new EnumMap<>(Message.class);
        for (Message message : Message.values()) {
            templates.put(message, MessageTemplate.read(yaml, message.path(), warnings, fileName));
        }
        Map<String, String> texts = new HashMap<>();
        for (String path : yaml.getKeys(true)) {
            if (yaml.isString(path)) {
                texts.put(path, yaml.getString(path));
            } else if (yaml.isList(path)) {
                texts.put(path, String.join("\n", yaml.getStringList(path)));
            }
        }
        return new MessageBundle(language, miniMessage, Placeholder.component("prefix", prefix), templates,
                Map.copyOf(texts));
    }

    /** Resolvers for {@code <primary>}, {@code <accent>}, {@code <text>}, {@code <muted>}, {@code <success>}, {@code <error>}. */
    public static TagResolver themeTags(Theme theme) {
        return TagResolver.resolver(
                TagResolver.resolver("primary", Tag.styling(theme.primary())),
                TagResolver.resolver("accent", Tag.styling(theme.accent())),
                TagResolver.resolver("text", Tag.styling(theme.text())),
                TagResolver.resolver("muted", Tag.styling(theme.muted())),
                TagResolver.resolver("success", Tag.styling(theme.success())),
                TagResolver.resolver("error", Tag.styling(theme.error())));
    }

    public String language() {
        return language;
    }

    /**
     * The text at any path of the message file, for texts that belong to configurable things (e.g. hotbar items
     * defined in hotbar.yml); {@code null} if there is none.
     */
    String text(String path) {
        return texts.get(path);
    }

    MessageTemplate template(Message message) {
        return templates.getOrDefault(message, MessageTemplate.EMPTY);
    }

    /** Renders MiniMessage text with the theme tags, {@code <prefix>} and the given placeholders. */
    Component render(String text, TagResolver placeholders) {
        return miniMessage.deserialize(text, TagResolver.resolver(prefix, placeholders));
    }
}
