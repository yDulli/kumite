package gg.kumite.paper.message;

import java.util.List;

/**
 * Every player-facing text. The path points into {@code messages/<language>.yml}; the placeholders document
 * which tags the text may use (and are checked by tests for every bundled language).
 */
public enum Message {
    ADMIN_HELP("admin.help"),
    ADMIN_VERSION("admin.version", "version", "commit", "server", "java", "storage", "language"),
    ADMIN_RELOAD_SUCCESS("admin.reload.success", "time"),
    ADMIN_RELOAD_WARNINGS("admin.reload.warnings", "count"),
    ADMIN_RELOAD_FAILED("admin.reload.failed", "reason"),
    ADMIN_RELOAD_IN_PROGRESS("admin.reload.in-progress"),
    ADMIN_RELOAD_RESTART_REQUIRED("admin.reload.restart-required", "setting"),
    ADMIN_DEBUG_ENABLED("admin.debug.enabled", "categories"),
    ADMIN_DEBUG_DISABLED("admin.debug.disabled"),
    ADMIN_DEBUG_CATEGORY_ENABLED("admin.debug.category-enabled", "category"),
    ADMIN_DEBUG_CATEGORY_DISABLED("admin.debug.category-disabled", "category"),
    ADMIN_DEBUG_UNKNOWN_CATEGORY("admin.debug.unknown-category", "category", "categories");

    private final String path;
    private final List<String> placeholders;

    Message(String path, String... placeholders) {
        this.path = path;
        this.placeholders = List.of(placeholders);
    }

    /** Path inside the message file. */
    public String path() {
        return path;
    }

    /** Placeholder tags this message may use. */
    public List<String> placeholders() {
        return placeholders;
    }
}
