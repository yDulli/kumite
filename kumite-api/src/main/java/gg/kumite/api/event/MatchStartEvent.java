package gg.kumite.api.event;

import java.util.List;
import java.util.UUID;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/**
 * A match has found its players and an arena and is about to start its first countdown. Called on the main thread.
 */
public final class MatchStartEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final String matchId;
    private final String kit;
    private final String arena;
    private final boolean ranked;
    private final List<List<UUID>> teams;

    /**
     * Creates the event.
     *
     * @param matchId id of the match (a ULID, also used for the match page)
     * @param kit     kit id
     * @param arena   arena id
     * @param ranked  whether the match counts for ratings
     * @param teams   the players, one list per team
     */
    public MatchStartEvent(String matchId, String kit, String arena, boolean ranked, List<List<UUID>> teams) {
        this.matchId = matchId;
        this.kit = kit;
        this.arena = arena;
        this.ranked = ranked;
        this.teams = teams.stream().map(List::copyOf).toList();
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
     * Returns arena id.
     *
     * @return arena id
     */
    public String arena() {
        return arena;
    }

    /**
     * Returns whether the match counts for ratings.
     *
     * @return whether the match counts for ratings
     */
    public boolean ranked() {
        return ranked;
    }

    /**
     * Returns the players, one list per team.
     *
     * @return the players, one list per team
     */
    public List<List<UUID>> teams() {
        return teams;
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
