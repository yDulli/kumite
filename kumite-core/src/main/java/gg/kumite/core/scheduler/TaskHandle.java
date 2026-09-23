package gg.kumite.core.scheduler;

/**
 * Handle to a scheduled task.
 */
public interface TaskHandle {

    /** Cancels the task. Calling this on an already finished or cancelled task has no effect. */
    void cancel();

    /** Returns whether the task was cancelled. */
    boolean isCancelled();
}
