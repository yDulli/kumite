package gg.kumite.api.event;

import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;
import org.jetbrains.annotations.NotNull;

/**
 * A player left a queue. Called on the main thread.
 */
public final class QueueLeaveEvent extends PlayerEvent {

    /** Why the player left the queue. */
    public enum Reason {
        /** An opponent was found; a match starts. */
        MATCHED,
        /** The player left on purpose (/leave, the menu, another queue). */
        LEFT,
        /** The player disconnected or the server stops. */
        DISCONNECTED
    }

    private static final HandlerList HANDLERS = new HandlerList();

    private final String kit;
    private final boolean ranked;
    private final Reason reason;

    /**
     * Creates the event.
     *
     * @param player the player
     * @param kit    kit id
     * @param ranked ranked or unranked queue
     * @param reason why they left
     */
    public QueueLeaveEvent(Player player, String kit, boolean ranked, Reason reason) {
        super(player);
        this.kit = kit;
        this.ranked = ranked;
        this.reason = reason;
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
     * Returns whether it was the ranked queue.
     *
     * @return whether it was the ranked queue
     */
    public boolean ranked() {
        return ranked;
    }

    /**
     * Returns why the player left.
     *
     * @return why the player left
     */
    public Reason reason() {
        return reason;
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
