package gg.kumite.paper.config;

import gg.kumite.core.log.DebugCategory;
import java.util.Set;

/**
 * Debug output configured in config.yml.
 *
 * @param enabled    whether debug output is on at startup
 * @param categories categories to log while enabled
 */
public record DebugSettings(boolean enabled, Set<DebugCategory> categories) {

    public DebugSettings {
        categories = Set.copyOf(categories);
    }

    /** Categories that are actually active. */
    public Set<DebugCategory> active() {
        return enabled ? categories : Set.of();
    }
}
