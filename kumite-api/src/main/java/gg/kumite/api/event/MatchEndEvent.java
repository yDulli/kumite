package gg.kumite.api.event;

import java.util.List;
import java.util.UUID;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/**
 * A match is decided ("Yame!"). The players return to the lobby a few seconds later. Called on the main thread,
 * also for matches that are aborted because the server stops.
 */
public final class MatchEndEvent extends Event {

    /** How the match ended. */
    public enum Result {
        /** A team defeated the other. */
        VICTORY,
        /** A player left (quit, /leave) – the other team won. */
        FORFEIT,
        /** The time limit was reached – draw. */
        TIMEOUT,
        /** The match could not finish (server stop) – no result. */
        ABORTED
    }

    private static final HandlerList HANDLERS = new HandlerList();

    private final String matchId;
    private final String kit;
    private final boolean ranked;
    private final Result result;
    private final List<UUID> winners;
    private final List<UUID> losers;
    private final long durationMillis;

    /**
     * Creates the event.
     *
     * @param matchId        id of the match
     * @param kit            kit id
     * @param ranked         whether the match counted for ratings
     * @param result         how it ended
     * @param winners        the winning team (empty for draws and aborts)
     * @param losers         everyone else
     * @param durationMillis fight time
     */
    public MatchEndEvent(String matchId, String kit, boolean ranked, Result result, List<UUID> winners,
                         List<UUID> losers, long durationMillis) {
        this.matchId = matchId;
        this.kit = kit;
        this.ranked = ranked;
        this.result = result;
        this.winners = List.copyOf(winners);
        this.losers = List.copyOf(losers);
        this.durationMillis = durationMillis;
    }

    /**
     * Returns id of the match.
     *
     * @return id of the match
     */
    public String matchId() {
        return matchId;
    }

    /**
     * Returns kit id.
     *
     * @return kit id
     */
    public String kit() {
        return kit;
    }

    /**
     * Returns whether the match counted for ratings.
     *
     * @return whether the match counted for ratings
     */
    public boolean ranked() {
        return ranked;
    }

    /**
     * Returns how the match ended.
     *
     * @return how the match ended
     */
    public Result result() {
        return result;
    }

    /**
     * Returns the winning team, empty for draws and aborted matches.
     *
     * @return the winning team, empty for draws and aborted matches
     */
    public List<UUID> winners() {
        return winners;
    }

    /**
     * Returns the other players.
     *
     * @return the other players
     */
    public List<UUID> losers() {
        return losers;
    }

    /**
     * Returns fight time in milliseconds.
     *
     * @return fight time in milliseconds
     */
    public long durationMillis() {
        return durationMillis;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    /**
     * Returns the handler list of this event.
     *
     * @return the handler list of this event
     */
    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
