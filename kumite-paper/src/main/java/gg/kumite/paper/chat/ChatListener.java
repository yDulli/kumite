package gg.kumite.paper.chat;

import static gg.kumite.paper.message.MessageService.component;
import static gg.kumite.paper.message.MessageService.placeholder;

import gg.kumite.paper.config.ChatSettings;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.scheduler.PaperScheduler;
import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * The chat format, join and quit messages and the welcome for joining players – all in the message files.
 */
public final class ChatListener implements Listener {

    /** Rank placeholders (LuckPerms prefixes) often use legacy colors ("&c[Admin]" or "§c[Admin]"). */
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.builder()
            .character('§').hexColors().build();

    private final MessageService messages;
    private final PaperScheduler scheduler;
    private final Supplier<ChatSettings> settings;
    private final BiFunction<Player, String, String> placeholders;
    private final Function<UUID, Component> clanTag;

    /**
     * @param placeholders fills in PlaceholderAPI placeholders (the text unchanged without PlaceholderAPI)
     * @param clanTag      the player's clan tag as shown in chat (empty without a clan); called on the chat thread
     */
    public ChatListener(MessageService messages, PaperScheduler scheduler, Supplier<ChatSettings> settings,
                        BiFunction<Player, String, String> placeholders, Function<UUID, Component> clanTag) {
        this.messages = messages;
        this.scheduler = scheduler;
        this.settings = settings;
        this.placeholders = placeholders;
        this.clanTag = clanTag;
    }

    /** Runs on the chat thread; party messages (@…) were already taken out at a lower priority. */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        if (!settings.get().format()) {
            return;
        }
        Component rank = rank(event.getPlayer());
        Component clan = clanTag.apply(event.getPlayer().getUniqueId());
        // Formats written before clans existed have no <clan>: the tag then goes in front of the name.
        boolean ownPlace = messages.raw(Message.CHAT_FORMAT).contains("<clan>");
        event.renderer(ChatRenderer.viewerUnaware((source, displayName, message) -> messages.render(Message.CHAT_FORMAT,
                component("rank", rank), component("clan", ownPlace ? clan : Component.empty()),
                component("player", ownPlace ? displayName : clan.append(displayName)),
                component("message", message))));
    }

    private Component rank(Player player) {
        String text = settings.get().rank();
        if (text.isEmpty()) {
            return Component.empty();
        }
        String filled = placeholders.apply(player, text).replace('&', '§');
        // An unknown placeholder stays as it is: show nothing instead of "%luckperms_prefix%".
        if (filled.isBlank() || filled.contains("%")) {
            return Component.empty();
        }
        return LEGACY.deserialize(filled);
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (settings.get().joinMessages()) {
            event.joinMessage(orNothing(messages.render(player.hasPlayedBefore() ? Message.CHAT_JOIN : Message.CHAT_FIRST_JOIN,
                    placeholder("player", player.getName()))));
        }
        if (settings.get().welcome()) {
            // After the lobby teleport and the first scoreboard, so the title is the first thing the player sees.
            scheduler.runForEntityLater(player, () -> messages.send(player, Message.CHAT_WELCOME,
                    placeholder("player", player.getName())), null, 20);
        }
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onQuit(PlayerQuitEvent event) {
        if (settings.get().joinMessages()) {
            event.quitMessage(orNothing(messages.render(Message.CHAT_QUIT,
                    placeholder("player", event.getPlayer().getName()))));
        }
    }

    /** An empty text in the message file hides the message. */
    private static Component orNothing(Component message) {
        return PlainTextComponentSerializer.plainText().serialize(message).isBlank() ? null : message;
    }
}
