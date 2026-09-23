package gg.kumite.paper.message;

import java.time.Duration;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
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
            audience.sendMessage(current.render(template.chat(), resolver));
            textSent = true;
        }
        if (!template.actionbar().isEmpty()) {
            Component actionbar = current.render(template.actionbar(), resolver);
            if (player) {
                audience.sendActionBar(actionbar);
            } else if (!textSent) {
                audience.sendMessage(actionbar);
                textSent = true;
            }
        }
        if (template.hasTitle()) {
            Component title = current.render(template.title(), resolver);
            Component subtitle = current.render(template.subtitle(), resolver);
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
        return current.render(current.template(message).chat(), TagResolver.resolver(placeholders));
    }

    /** Placeholder whose value is inserted as plain text (never parsed as MiniMessage). */
    public static TagResolver placeholder(String name, Object value) {
        return Placeholder.unparsed(name, String.valueOf(value));
    }
}
