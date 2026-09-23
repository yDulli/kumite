package gg.kumite.core.scheduler;

import java.time.Duration;
import java.util.concurrent.Executor;

/**
 * Platform-neutral scheduler. All Kumite code schedules work through this interface (never through the Bukkit
 * scheduler directly) so that a Folia implementation can be added later without touching game logic.
 *
 * <p>"Sync" means the server's main thread today and the global region thread on Folia. Work that belongs to a
 * specific entity or location must use the entity/location methods of the platform implementation.
 */
public interface Scheduler {

    /** Milliseconds per server tick at 20 TPS. */
    long MILLIS_PER_TICK = 50L;

    /** Runs the task on the main (global) thread during the next tick. */
    TaskHandle runSync(Runnable task);

    /** Runs the task on the main (global) thread after the given number of ticks. */
    TaskHandle runSyncLater(Runnable task, long delayTicks);

    /** Runs the task on the main (global) thread repeatedly. */
    TaskHandle runSyncTimer(Runnable task, long delayTicks, long periodTicks);

    /** Runs the task off the main thread as soon as possible. */
    TaskHandle runAsync(Runnable task);

    /** Runs the task off the main thread after the given delay. */
    TaskHandle runAsyncLater(Runnable task, Duration delay);

    /** Runs the task off the main thread repeatedly. */
    TaskHandle runAsyncTimer(Runnable task, Duration delay, Duration period);

    /** Returns whether the calling thread is the main (global) thread. */
    boolean isPrimaryThread();

    /** Cancels every task scheduled by this scheduler. Used on shutdown. */
    void cancelAll();

    /** Executor that runs tasks on the main (global) thread, e.g. for {@code CompletableFuture#thenAcceptAsync}. */
    default Executor syncExecutor() {
        return this::runSync;
    }

    /** Executor that runs tasks off the main thread. */
    default Executor asyncExecutor() {
        return this::runAsync;
    }

    /** Converts a duration to server ticks, rounding up so that a positive duration never becomes zero ticks. */
    static long toTicks(Duration duration) {
        if (duration.isNegative() || duration.isZero()) {
            return 0L;
        }
        return Math.ceilDiv(duration.toMillis(), MILLIS_PER_TICK);
    }
}
