package gg.kumite.paper.party;

import gg.kumite.paper.scheduler.PaperScheduler;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Party chat with the chat prefix ("@hello" goes to the party only) and leaving the party on quit.
 */
public final class PartyListener implements Listener {

    private final PartyService parties;
    private final PaperScheduler scheduler;

    public PartyListener(PartyService parties, PaperScheduler scheduler) {
        this.parties = parties;
        this.scheduler = scheduler;
    }

    /** Runs on the chat thread: only the membership check happens here, the message is sent on the main thread. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        String prefix = parties.settings().chatPrefix();
        Player player = event.getPlayer();
        if (prefix.isEmpty() || !parties.isInParty(player.getUniqueId())) {
            return;
        }
        String text = PlainTextComponentSerializer.plainText().serialize(event.message());
        if (!text.startsWith(prefix) || text.length() <= prefix.length()) {
            return;
        }
        event.setCancelled(true);
        String message = text.substring(prefix.length());
        scheduler.runForEntity(player, () -> parties.chat(player, message), null);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        parties.leave(event.getPlayer(), true);
    }
}
