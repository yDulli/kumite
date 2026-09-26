package gg.kumite.core.log;

import java.util.Locale;
import java.util.Optional;

/**
 * Areas that can be debug-logged independently. Toggled via config or {@code /kumite debug <category>}.
 */
public enum DebugCategory {
    GENERAL,
    CONFIG,
    STORAGE,
    SCHEDULER,
    COMMANDS,
    KITS,
    ARENAS,
    WEB;

    /** Lower-case identifier used in config files and commands. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Looks up a category by its {@link #id()}, ignoring case. */
    public static Optional<DebugCategory> byId(String id) {
        for (DebugCategory category : values()) {
            if (category.id().equalsIgnoreCase(id)) {
                return Optional.of(category);
            }
        }
        return Optional.empty();
    }
}
