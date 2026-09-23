package gg.kumite.core.scheduler;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.CompletableFuture;
import java.util.function.LongSupplier;

/**
 * Runs heavy main-thread work (copying and resetting arenas) spread over many ticks. Every tick, {@link #tick(long)}
 * hands the queued jobs a shared time budget; each job works until its deadline passes and continues next tick.
 * Jobs run first-in, first-out; a job that finishes early leaves the rest of the budget to the next one.
 */
public final class TickBudget {

    /** A piece of work that can pause and resume. */
    @FunctionalInterface
    public interface Job {

        /**
         * Does work until the deadline passes (check it often, e.g. every few hundred blocks).
         *
         * @return {@code true} when the job is complete
         */
        boolean work(Deadline deadline);
    }

    /** End of the current time slice. */
    public static final class Deadline {

        private final LongSupplier clock;
        private final long end;

        Deadline(LongSupplier clock, long end) {
            this.clock = clock;
            this.end = end;
        }

        public boolean passed() {
            return clock.getAsLong() >= end;
        }
    }

    /**
     * Measurements of a finished job.
     *
     * @param name          job name for logs
     * @param ticks         ticks the job worked in
     * @param workNanos     total time spent working
     * @param maxTickNanos  longest time spent in a single tick
     * @param elapsedNanos  wall time from submission to completion
     */
    public record Stats(String name, int ticks, long workNanos, long maxTickNanos, long elapsedNanos) {
    }

    private static final class Entry {
        final String name;
        final Job job;
        final long submitted;
        final CompletableFuture<Stats> completion = new CompletableFuture<>();
        int ticks;
        long workNanos;
        long maxTickNanos;

        Entry(String name, Job job, long submitted) {
            this.name = name;
            this.job = job;
            this.submitted = submitted;
        }
    }

    private final LongSupplier clock;
    private final Deque<Entry> queue = new ArrayDeque<>();
    private long lastTickNanos;
    private long maxTickNanos;
    private String lastTickSlowestJob = "";

    public TickBudget(LongSupplier nanoClock) {
        this.clock = nanoClock;
    }

    /** Queues a job. The future completes on the thread calling {@link #tick(long)}. */
    public CompletableFuture<Stats> submit(String name, Job job) {
        Entry entry = new Entry(name, job, clock.getAsLong());
        queue.addLast(entry);
        return entry.completion;
    }

    /** Runs queued jobs until the budget is used up. Call once per tick on the main thread. */
    public void tick(long budgetNanos) {
        if (queue.isEmpty()) {
            lastTickNanos = 0;
            lastTickSlowestJob = "";
            return;
        }
        long slowestNanos = -1;
        long tickStart = clock.getAsLong();
        Deadline deadline = new Deadline(clock, tickStart + budgetNanos);
        // Every job runs at most once per tick. A job that stops before the deadline is waiting for something
        // (e.g. chunks to load) and moves to the back; a job cut off by the deadline stays first in line.
        int remaining = queue.size();
        while (remaining-- > 0 && !deadline.passed()) {
            Entry entry = queue.pollFirst();
            long started = clock.getAsLong();
            boolean done;
            try {
                done = entry.job.work(deadline);
            } catch (RuntimeException e) {
                entry.completion.completeExceptionally(e);
                continue;
            }
            long used = clock.getAsLong() - started;
            if (used > slowestNanos) {
                slowestNanos = used;
                lastTickSlowestJob = entry.name;
            }
            entry.ticks++;
            entry.workNanos += used;
            entry.maxTickNanos = Math.max(entry.maxTickNanos, used);
            if (done) {
                entry.completion.complete(new Stats(entry.name, entry.ticks, entry.workNanos, entry.maxTickNanos,
                        clock.getAsLong() - entry.submitted));
            } else if (deadline.passed()) {
                queue.addFirst(entry);
            } else {
                queue.addLast(entry);
            }
        }
        lastTickNanos = clock.getAsLong() - tickStart;
        maxTickNanos = Math.max(maxTickNanos, lastTickNanos);
    }

    /** Number of queued jobs. */
    public int pending() {
        return queue.size();
    }

    /** Time the last tick spent on jobs. */
    public long lastTickNanos() {
        return lastTickNanos;
    }

    /** Name of the job that used the most time in the last tick (for diagnostics). */
    public String lastTickSlowestJob() {
        return lastTickSlowestJob;
    }

    /** Longest time any tick spent on jobs since start. */
    public long maxTickNanos() {
        return maxTickNanos;
    }

    /** Drops all queued jobs; their futures complete exceptionally. */
    public void cancelAll() {
        while (!queue.isEmpty()) {
            queue.pollFirst().completion.completeExceptionally(new IllegalStateException("Cancelled"));
        }
    }
}
