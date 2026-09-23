package gg.kumite.paper.scheduler;

import gg.kumite.core.scheduler.Scheduler;
import gg.kumite.core.scheduler.TaskHandle;
import org.bukkit.Location;
import org.bukkit.entity.Entity;

/**
 * {@link Scheduler} with the entity- and location-bound methods Folia requires. On Paper they run on the main
 * thread; using them anyway keeps game logic ready for Folia.
 */
public interface PaperScheduler extends Scheduler {

    /**
     * Runs the task on the thread that owns the entity during the next tick.
     *
     * @param retired runs instead if the entity was removed before the task ran; may be {@code null}
     */
    TaskHandle runForEntity(Entity entity, Runnable task, Runnable retired);

    /**
     * Runs the task on the thread that owns the entity after the given number of ticks.
     *
     * @param retired runs instead if the entity was removed before the task ran; may be {@code null}
     */
    TaskHandle runForEntityLater(Entity entity, Runnable task, Runnable retired, long delayTicks);

    /** Runs the task on the thread that owns the location's region during the next tick. */
    TaskHandle runAtLocation(Location location, Runnable task);
}
