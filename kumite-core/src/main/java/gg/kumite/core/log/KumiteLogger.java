package gg.kumite.core.log;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Thin wrapper around the platform logger that adds per-category debug output.
 *
 * <p>Debug lines are logged at INFO level with a {@code [debug/<category>]} prefix so they show up in the server
 * console without touching the logging configuration. In hot paths, guard expensive messages with
 * {@link #isDebug(DebugCategory)} to avoid allocating the supplier.
 */
public final class KumiteLogger {

    private final Logger delegate;
    private volatile Set<DebugCategory> debugCategories = Collections.unmodifiableSet(EnumSet.noneOf(DebugCategory.class));

    public KumiteLogger(Logger delegate) {
        this.delegate = delegate;
    }

    public void info(String message) {
        delegate.info(message);
    }

    public void warn(String message) {
        delegate.warning(message);
    }

    public void warn(String message, Throwable cause) {
        delegate.log(Level.WARNING, message, cause);
    }

    public void error(String message) {
        delegate.severe(message);
    }

    public void error(String message, Throwable cause) {
        delegate.log(Level.SEVERE, message, cause);
    }

    /** Logs a debug message if the category is enabled. The supplier is only evaluated when it is. */
    public void debug(DebugCategory category, Supplier<String> message) {
        if (isDebug(category)) {
            delegate.info("[debug/" + category.id() + "] " + message.get());
        }
    }

    public boolean isDebug(DebugCategory category) {
        return debugCategories.contains(category);
    }

    /** Returns the currently enabled debug categories (immutable). */
    public Set<DebugCategory> debugCategories() {
        return debugCategories;
    }

    /** Replaces the enabled debug categories. An empty set disables debug output. */
    public void setDebugCategories(Set<DebugCategory> categories) {
        EnumSet<DebugCategory> copy = EnumSet.noneOf(DebugCategory.class);
        copy.addAll(categories);
        this.debugCategories = Collections.unmodifiableSet(copy);
    }
}
