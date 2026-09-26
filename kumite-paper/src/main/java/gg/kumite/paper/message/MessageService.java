package gg.kumite.paper.message;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.title.Title;
import org.bukkit.entity.Player;

/**
 * Sends configured messages. Every player-facing text goes through here.
 *
 * <p>A message can combine chat, action bar, title and sound. Non-player audiences (the console) only get text:
 * if a message has no chat part, its action bar or title text is sent to their chat instead, so admins running
 * commands from the console never miss feedback.
 */
public final class MessageService {

    private static final Title.Times TITLE_TIMES =
            Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(1500), Duration.ofMillis(400));

    private volatile MessageBundle bundle;

    public MessageService(MessageBundle bundle) {
        this.bundle = bundle;
    }

    /** Replaces all messages, e.g. after a reload. */
    public void apply(MessageBundle bundle) {
        this.bundle = bundle;
    }

    /** Language of the active message file. */
    public String language() {
        return bundle.language();
    }

    /** Sends a message with the given placeholders (see {@link #placeholder(String, Object)}). */
    public void send(Audience audience, Message message, TagResolver... placeholders) {
        MessageBundle current = bundle;
        MessageTemplate template = current.template(message);
        TagResolver resolver = TagResolver.resolver(placeholders);
        boolean player = audience instanceof Player;
        boolean textSent = false;

        if (!template.chat().isEmpty()) {
            audience.sendMessage(current.render(message, template.chat(), resolver));
            textSent = true;
        }
        if (!template.actionbar().isEmpty()) {
            Component actionbar = current.render(message, template.actionbar(), resolver);
            if (player) {
                audience.sendActionBar(actionbar);
            } else if (!textSent) {
                audience.sendMessage(actionbar);
                textSent = true;
            }
        }
        if (template.hasTitle()) {
            Component title = current.render(message, template.title(), resolver);
            Component subtitle = current.render(message, template.subtitle(), resolver);
            if (player) {
                audience.showTitle(Title.title(title, subtitle, TITLE_TIMES));
            } else if (!textSent) {
                audience.sendMessage(Component.join(JoinConfiguration.spaces(), title, subtitle));
            }
        }
        if (player && template.sound() != null) {
            audience.playSound(template.sound());
        }
    }

    /** Renders the chat part of a message, e.g. for item lore or menus. */
    public Component render(Message message, TagResolver... placeholders) {
        MessageBundle current = bundle;
        return current.render(message, current.template(message).chat(), TagResolver.resolver(placeholders));
    }

    /**
     * Renders every line of a message's chat part separately, e.g. for menu icons (first line = item name, the
     * rest = lore).
     */
    public List<Component> lines(Message message, TagResolver... placeholders) {
        MessageBundle current = bundle;
        TagResolver resolver = TagResolver.resolver(placeholders);
        List<Component> lines = new ArrayList<>();
        for (String line : current.template(message).chat().split("\n", -1)) {
            lines.add(current.render(message, line, resolver));
        }
        return lines;
    }

    /**
     * Renders every line of the text at a free path of the message file (first line = item name, the rest = lore),
     * or of {@code fallback} if the file has no such text.
     */
    public List<Component> lines(String path, String fallback, TagResolver... placeholders) {
        MessageBundle current = bundle;
        String text = current.text(path);
        TagResolver resolver = TagResolver.resolver(placeholders);
        List<Component> lines = new ArrayList<>();
        for (String line : (text == null ? fallback : text).split("\n", -1)) {
            lines.add(current.render(line, resolver));
        }
        return lines;
    }

    /** The chat text of a message as MiniMessage, to embed it into another message with {@link #formatted}. */
    public String raw(Message message) {
        return bundle.template(message).chat();
    }

    /** Renders MiniMessage from a message file (e.g. one scoreboard line) with the theme tags and placeholders. */
    public Component format(String miniMessage, TagResolver placeholders) {
        return bundle.render(miniMessage, placeholders);
    }

    /** Renders admin-written MiniMessage (e.g. a kit's display name) with the theme tags. */
    public Component format(String miniMessage) {
        return bundle.render(miniMessage, TagResolver.empty());
    }

    /** Placeholder whose value is inserted as plain text (never parsed as MiniMessage). */
    public static TagResolver placeholder(String name, Object value) {
        return Placeholder.unparsed(name, String.valueOf(value));
    }

    /**
     * Placeholder for trusted MiniMessage written by admins (e.g. kit display names). The value is parsed on its own
     * (with the theme tags) and inserted as a finished component, so an unclosed color in it can't leak into the rest
     * of the message.
     */
    public static TagResolver formatted(String name, String miniMessage) {
        return TagResolver.resolver(name, (arguments, context) -> Tag.selfClosingInserting(context.deserialize(miniMessage)));
    }

    /** Placeholder for a rendered component. */
    public static TagResolver component(String name, Component value) {
        return Placeholder.component(name, value);
    }

    /** Wrapping tag that runs a command when clicked: {@code <name>[Click]</name>}. */
    public static TagResolver runCommand(String name, String command) {
        return TagResolver.resolver(name, Tag.styling(ClickEvent.runCommand(command),
                HoverEvent.showText(Component.text(command))));
    }

    /** Wrapping tag that opens a web page when clicked: {@code <name>[Link]</name>}. */
    public static TagResolver openUrl(String name, String url) {
        return TagResolver.resolver(name, Tag.styling(ClickEvent.openUrl(url),
                HoverEvent.showText(Component.text(url))));
    }
}
