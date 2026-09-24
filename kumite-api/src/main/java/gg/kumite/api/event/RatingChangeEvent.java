package gg.kumite.api.event;

import java.util.UUID;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/**
 * A ranked match changed a player's rating. Called on the main thread right after the match ended; the player may
 * already be offline (e.g. after a forfeit by disconnecting).
 */
public final class RatingChangeEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID player;
    private final String kit;
    private final int season;
    private final int oldRating;
    private final int newRating;
    private final String oldBelt;
    private final String newBelt;
    private final int placementsLeft;
    private final String matchId;

    /**
     * Creates the event.
     *
     * @param player         the player
     * @param kit            kit id
     * @param season         season id
     * @param oldRating      rating before the match
     * @param newRating      rating after the match
     * @param oldBelt        belt before (name from ranked.yml)
     * @param newBelt        belt after
     * @param placementsLeft placement games still to play (0 = placed)
     * @param matchId        the match
     */
    public RatingChangeEvent(UUID player, String kit, int season, int oldRating, int newRating, String oldBelt,
                             String newBelt, int placementsLeft, String matchId) {
        this.player = player;
        this.kit = kit;
        this.season = season;
        this.oldRating = oldRating;
        this.newRating = newRating;
        this.oldBelt = oldBelt;
        this.newBelt = newBelt;
        this.placementsLeft = placementsLeft;
        this.matchId = matchId;
    }

    /**
     * Returns the player.
     *
     * @return the player
     */
    public UUID player() {
        return player;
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
     * Returns season id.
     *
     * @return season id
     */
    public int season() {
        return season;
    }

    /**
     * Returns rating before the match.
     *
     * @return rating before the match
     */
    public int oldRating() {
        return oldRating;
    }

    /**
     * Returns rating after the match.
     *
     * @return rating after the match
     */
    public int newRating() {
        return newRating;
    }

    /**
     * Returns belt before the match.
     *
     * @return belt before the match
     */
    public String oldBelt() {
        return oldBelt;
    }

    /**
     * Returns belt after the match.
     *
     * @return belt after the match
     */
    public String newBelt() {
        return newBelt;
    }

    /**
     * Returns placement games still to play, 0 once placed.
     *
     * @return placement games still to play, 0 once placed
     */
    public int placementsLeft() {
        return placementsLeft;
    }

    /**
     * Returns id of the match.
     *
     * @return id of the match
     */
    public String matchId() {
        return matchId;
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
