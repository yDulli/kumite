package gg.kumite.paper.scheduler;

import gg.kumite.core.scheduler.Scheduler;
import gg.kumite.core.scheduler.TaskHandle;
import java.time.Duration;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;

/**
 * {@link PaperScheduler} backed by the Bukkit scheduler. The only class that may touch the Bukkit scheduler.
 */
public final class BukkitTaskScheduler implements PaperScheduler {

    private final Plugin plugin;
    private final Server server;
    private final BukkitScheduler bukkit;

    public BukkitTaskScheduler(Plugin plugin) {
        this.plugin = plugin;
        this.server = plugin.getServer();
        this.bukkit = server.getScheduler();
    }

    @Override
    public TaskHandle runSync(Runnable task) {
        return wrap(bukkit.runTask(plugin, task));
    }

    @Override
    public TaskHandle runSyncLater(Runnable task, long delayTicks) {
        return wrap(bukkit.runTaskLater(plugin, task, delayTicks));
    }

    @Override
    public TaskHandle runSyncTimer(Runnable task, long delayTicks, long periodTicks) {
        return wrap(bukkit.runTaskTimer(plugin, task, delayTicks, Math.max(1L, periodTicks)));
    }

    @Override
    public TaskHandle runAsync(Runnable task) {
        return wrap(bukkit.runTaskAsynchronously(plugin, task));
    }

    @Override
    public TaskHandle runAsyncLater(Runnable task, Duration delay) {
        return wrap(bukkit.runTaskLaterAsynchronously(plugin, task, Scheduler.toTicks(delay)));
    }

    @Override
    public TaskHandle runAsyncTimer(Runnable task, Duration delay, Duration period) {
        return wrap(bukkit.runTaskTimerAsynchronously(plugin, task, Scheduler.toTicks(delay),
                Math.max(1L, Scheduler.toTicks(period))));
    }

    @Override
    public boolean isPrimaryThread() {
        return server.isPrimaryThread();
    }

    @Override
    public void cancelAll() {
        bukkit.cancelTasks(plugin);
    }

    @Override
    public TaskHandle runForEntity(Entity entity, Runnable task, Runnable retired) {
        return runSync(() -> runIfValid(entity, task, retired));
    }

    @Override
    public TaskHandle runForEntityLater(Entity entity, Runnable task, Runnable retired, long delayTicks) {
        return runSyncLater(() -> runIfValid(entity, task, retired), delayTicks);
    }

    @Override
    public TaskHandle runAtLocation(Location location, Runnable task) {
        return runSync(task);
    }

    private static void runIfValid(Entity entity, Runnable task, Runnable retired) {
        if (entity.isValid()) {
            task.run();
        } else if (retired != null) {
            retired.run();
        }
    }

    private static TaskHandle wrap(BukkitTask task) {
        return new TaskHandle() {
            @Override
            public void cancel() {
                task.cancel();
            }

            @Override
            public boolean isCancelled() {
                return task.isCancelled();
            }
        };
    }
}
