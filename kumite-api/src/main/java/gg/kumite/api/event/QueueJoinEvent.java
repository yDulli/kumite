package gg.kumite.api.event;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;
import org.jetbrains.annotations.NotNull;

/**
 * A player is about to join a queue. Cancel it to keep them out (tell them why yourself). Called on the main thread.
 */
public final class QueueJoinEvent extends PlayerEvent implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final String kit;
    private final boolean ranked;
    private boolean cancelled;

    /**
     * Creates the event.
     *
     * @param player the player
     * @param kit    kit id
     * @param ranked ranked or unranked queue
     */
    public QueueJoinEvent(Player player, String kit, boolean ranked) {
        super(player);
        this.kit = kit;
        this.ranked = ranked;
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
     * Returns whether it is the ranked queue.
     *
     * @return whether it is the ranked queue
     */
    public boolean ranked() {
        return ranked;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancel) {
        this.cancelled = cancel;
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
