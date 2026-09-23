package gg.kumite.paper.arena;

import static gg.kumite.paper.message.MessageService.placeholder;

import gg.kumite.core.log.KumiteLogger;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.player.PlayerStateService;
import gg.kumite.paper.player.PlayerStateService.Activity;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.entity.Player;

/**
 * {@code /kumite arena try}: an admin plays in a real instance of an arena (building, lava, TNT, …) without a match.
 * Leaving the test resets the instance exactly like after a match – the way to check the reset by hand.
 */
public final class ArenaTestService {

    private final ArenaService arenas;
    private final PlayerStateService states;
    private final MessageService messages;
    private final KumiteLogger log;
    private final Map<UUID, ArenaInstance> sessions = new HashMap<>();

    public ArenaTestService(ArenaService arenas, PlayerStateService states, MessageService messages, KumiteLogger log) {
        this.arenas = arenas;
        this.states = states;
        this.messages = messages;
        this.log = log;
        states.onInterrupt(Activity.ARENA_TEST, (player, activity) -> release(player));
    }

    public void start(Player player, LoadedArena arena) {
        if (!states.begin(player, Activity.ARENA_TEST)) {
            messages.send(player, Message.GENERAL_BUSY);
            return;
        }
        messages.send(player, Message.ARENA_TRY_PREPARING, placeholder("arena", arena.id()));
        arenas.acquire(arena.id()).whenComplete((instance, error) -> {
            if (error != null) {
                states.end(player, Activity.ARENA_TEST);
                Throwable cause = error.getCause() != null ? error.getCause() : error;
                messages.send(player, Message.ARENA_TRY_UNAVAILABLE, placeholder("reason", String.valueOf(cause.getMessage())));
                return;
            }
            if (!player.isOnline()) {
                arenas.release(instance);
                return;
            }
            sessions.put(player.getUniqueId(), instance);
            player.teleportAsync(instance.spawn(0));
            messages.send(player, Message.ARENA_TRY_STARTED, placeholder("arena", arena.id()),
                    placeholder("slot", instance.slot()));
        });
    }

    public void end(Player player) {
        ArenaInstance instance = sessions.get(player.getUniqueId());
        if (instance == null) {
            return;
        }
        int changes = instance.journal().overflowed() ? -1 : instance.journal().size();
        states.end(player, Activity.ARENA_TEST);
        release(player);
        messages.send(player, Message.ARENA_TRY_ENDED, placeholder("changes", changes < 0 ? "many" : changes));
    }

    private void release(Player player) {
        ArenaInstance instance = sessions.remove(player.getUniqueId());
        if (instance != null) {
            arenas.release(instance).exceptionally(error -> {
                log.error("Resetting the test instance of " + player.getName() + " failed", error);
                return null;
            });
        }
    }
}
