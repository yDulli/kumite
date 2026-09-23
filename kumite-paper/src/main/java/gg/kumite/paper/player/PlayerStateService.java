package gg.kumite.paper.player;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Tracks what each player is doing in Kumite and restores their previous state when the activity ends – also
 * when they quit or the server stops. One activity at a time per player.
 */
public final class PlayerStateService {

    /** Kumite activities that take over a player's inventory and position. */
    public enum Activity {
        KIT_EDITOR,
        ARENA_TEST
    }

    /** Called when an activity is ended by a quit or shutdown instead of by the activity itself. */
    @FunctionalInterface
    public interface InterruptHandler {
        void interrupted(Player player, Activity activity);
    }

    private record Session(Activity activity, PlayerSnapshot snapshot) {
    }

    private final Map<UUID, Session> sessions = new HashMap<>();
    private final Map<Activity, InterruptHandler> interruptHandlers = new HashMap<>();

    /** Registers cleanup for an activity (e.g. releasing an arena instance). */
    public void onInterrupt(Activity activity, InterruptHandler handler) {
        interruptHandlers.put(activity, handler);
    }

    public Optional<Activity> activity(Player player) {
        return Optional.ofNullable(sessions.get(player.getUniqueId())).map(Session::activity);
    }

    public boolean isBusy(Player player) {
        return sessions.containsKey(player.getUniqueId());
    }

    /**
     * Starts an activity and captures the player's state.
     *
     * @return {@code false} if the player is already in another activity
     */
    public boolean begin(Player player, Activity activity) {
        if (isBusy(player)) {
            return false;
        }
        sessions.put(player.getUniqueId(), new Session(activity, PlayerSnapshot.capture(player)));
        return true;
    }

    /** Ends the activity and restores the captured state. */
    public void end(Player player, Activity activity) {
        Session session = sessions.get(player.getUniqueId());
        if (session != null && session.activity() == activity) {
            sessions.remove(player.getUniqueId());
            session.snapshot().restore(player, true);
        }
    }

    /** The player quits: end their activity without teleporting (they are leaving anyway). */
    public void handleQuit(Player player) {
        Session session = sessions.remove(player.getUniqueId());
        if (session != null) {
            notifyInterrupted(player, session.activity());
            session.snapshot().restore(player, false);
            player.teleport(session.snapshot().location());
        }
    }

    /** Server stop: end every activity. */
    public void endAll() {
        for (Map.Entry<UUID, Session> entry : Map.copyOf(sessions).entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            sessions.remove(entry.getKey());
            if (player != null) {
                notifyInterrupted(player, entry.getValue().activity());
                entry.getValue().snapshot().restore(player, false);
                player.teleport(entry.getValue().snapshot().location());
            }
        }
    }

    private void notifyInterrupted(Player player, Activity activity) {
        InterruptHandler handler = interruptHandlers.get(activity);
        if (handler != null) {
            handler.interrupted(player, activity);
        }
    }
}
