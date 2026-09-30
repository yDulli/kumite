package gg.kumite.paper.player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Tracks what each player is doing in Kumite. One activity at a time per player.
 *
 * <p>Two kinds of activities exist. Detours from the lobby (kit editor, arena test) capture the player's state with
 * {@link #begin} and restore it with {@link #end} – also when they quit or the server stops. Gameplay activities
 * (queue, match, spectating) start with {@link #enter} and capture nothing: they always end in the lobby, which is
 * the player's normal state on a practice server.
 */
public final class PlayerStateService {

    /** Kumite activities. */
    public enum Activity {
        KIT_EDITOR,
        ARENA_TEST,
        QUEUE,
        MATCH,
        SPECTATE,
        /** Signed up for an event (tournament, Sumo event, king of the hill), waiting in the lobby for the next fight. */
        EVENT
    }

    /** Called when an activity is ended by a quit or shutdown instead of by the activity itself. */
    @FunctionalInterface
    public interface InterruptHandler {
        void interrupted(Player player, Activity activity);
    }

    /** {@code snapshot} is {@code null} for gameplay activities. */
    private record Session(Activity activity, PlayerSnapshot snapshot) {
    }

    private final Map<UUID, Session> sessions = new HashMap<>();
    private final Map<Activity, InterruptHandler> interruptHandlers = new HashMap<>();
    private final List<Consumer<Player>> changeListeners = new ArrayList<>();

    /** Runs after a player's activity changed (not when they quit). */
    public void onChange(Consumer<Player> listener) {
        changeListeners.add(listener);
    }

    private void changed(Player player) {
        changeListeners.forEach(listener -> listener.accept(player));
    }

    private void changed(UUID player) {
        Player online = Bukkit.getPlayer(player);
        if (online != null) {
            changed(online);
        }
    }

    /** Registers cleanup for an activity (e.g. releasing an arena instance). */
    public void onInterrupt(Activity activity, InterruptHandler handler) {
        interruptHandlers.put(activity, handler);
    }

    public Optional<Activity> activity(Player player) {
        return Optional.ofNullable(sessions.get(player.getUniqueId())).map(Session::activity);
    }

    public boolean is(Player player, Activity activity) {
        Session session = sessions.get(player.getUniqueId());
        return session != null && session.activity() == activity;
    }

    public boolean isBusy(Player player) {
        return sessions.containsKey(player.getUniqueId());
    }

    /**
     * Starts a detour activity and captures the player's state.
     *
     * @return {@code false} if the player is already in another activity
     */
    public boolean begin(Player player, Activity activity) {
        if (isBusy(player)) {
            return false;
        }
        sessions.put(player.getUniqueId(), new Session(activity, PlayerSnapshot.capture(player)));
        changed(player);
        return true;
    }

    /** Ends a detour activity and restores the captured state. */
    public void end(Player player, Activity activity) {
        Session session = sessions.get(player.getUniqueId());
        if (session != null && session.activity() == activity) {
            sessions.remove(player.getUniqueId());
            if (session.snapshot() != null) {
                session.snapshot().restore(player, true);
            }
            changed(player);
        }
    }

    /**
     * Starts a gameplay activity without capturing anything.
     *
     * @return {@code false} if the player is already in another activity
     */
    public boolean enter(Player player, Activity activity) {
        if (isBusy(player)) {
            return false;
        }
        sessions.put(player.getUniqueId(), new Session(activity, null));
        changed(player);
        return true;
    }

    /**
     * Switches a player from one gameplay activity to another (e.g. queue → match).
     *
     * @return {@code false} if the player is not in {@code from}
     */
    public boolean transfer(Player player, Activity from, Activity to) {
        Session session = sessions.get(player.getUniqueId());
        if (session == null || session.activity() != from) {
            return false;
        }
        sessions.put(player.getUniqueId(), new Session(to, session.snapshot()));
        changed(player);
        return true;
    }

    /** Ends a gameplay activity. The caller moves the player on (usually to the lobby). */
    public void exit(UUID player, Activity activity) {
        Session session = sessions.get(player);
        if (session != null && session.activity() == activity) {
            sessions.remove(player);
            changed(player);
        }
    }

    /** The player quits: end their activity. Detours are restored without teleporting back first. */
    public void handleQuit(Player player) {
        Session session = sessions.get(player.getUniqueId());
        if (session != null) {
            interrupt(player, session);
        }
    }

    /** Server stop: end every activity. */
    public void endAll() {
        for (UUID id : Map.copyOf(sessions).keySet()) {
            Session session = sessions.get(id);
            Player player = Bukkit.getPlayer(id);
            if (session == null) {
                continue;
            }
            if (player == null) {
                sessions.remove(id);
                continue;
            }
            interrupt(player, session);
        }
    }

    private void interrupt(Player player, Session session) {
        // Removed first, so handlers calling end/exit themselves don't restore twice.
        sessions.remove(player.getUniqueId());
        InterruptHandler handler = interruptHandlers.get(session.activity());
        if (handler != null) {
            handler.interrupted(player, session.activity());
        }
        if (session.snapshot() != null) {
            session.snapshot().restore(player, false);
            player.teleport(session.snapshot().location());
        }
    }
}
