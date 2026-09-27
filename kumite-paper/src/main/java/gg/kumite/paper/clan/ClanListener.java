package gg.kumite.paper.clan;

import gg.kumite.paper.scheduler.PaperScheduler;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** Clan chat with the chat prefix ("#gg" goes to the clan only), the clan tag in the tab list on join. */
public final class ClanListener implements Listener {

    private final ClanService clans;
    private final PaperScheduler scheduler;

    public ClanListener(ClanService clans, PaperScheduler scheduler) {
        this.clans = clans;
        this.scheduler = scheduler;
    }

    /** Runs on the chat thread: only the membership check happens here, the message is sent on the main thread. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        String prefix = clans.settings().chatPrefix();
        Player player = event.getPlayer();
        if (prefix.isEmpty() || clans.tagOf(player.getUniqueId()) == null) {
            return;
        }
        String text = PlainTextComponentSerializer.plainText().serialize(event.message());
        if (!text.startsWith(prefix) || text.length() <= prefix.length()) {
            return;
        }
        event.setCancelled(true);
        String message = text.substring(prefix.length());
        scheduler.runForEntity(player, () -> clans.chat(player, message), null);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        clans.join(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        clans.quit(event.getPlayer());
    }
}
