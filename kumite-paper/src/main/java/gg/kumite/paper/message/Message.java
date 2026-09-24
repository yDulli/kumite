package gg.kumite.paper.message;

import java.util.List;

/**
 * Every player-facing text. The path points into {@code messages/<language>.yml}; the placeholders document
 * which tags the text may use (and are checked by tests for every bundled language).
 *
 * <p>Menu icons use the chat text: the first line is the item name, further lines are the lore.
 */
public enum Message {
    GENERAL_PLAYER_ONLY("general.player-only"),
    GENERAL_BUSY("general.busy"),
    GENERAL_PLAYER_NOT_FOUND("general.player-not-found", "player"),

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
    ADMIN_DEBUG_UNKNOWN_CATEGORY("admin.debug.unknown-category", "category", "categories"),
    ADMIN_LOBBY_SET("admin.lobby-set", "world", "x", "y", "z"),

    KIT_CREATED("admin.kit.created", "kit"),
    KIT_EXISTS("admin.kit.exists", "kit"),
    KIT_UNKNOWN("admin.kit.unknown", "kit", "kits"),
    KIT_INVALID_ID("admin.kit.invalid-id", "id"),
    KIT_EMPTY_INVENTORY("admin.kit.empty-inventory"),
    KIT_EDIT_LOADED("admin.kit.edit-loaded", "kit"),
    KIT_SAVED("admin.kit.saved", "kit"),
    KIT_DELETE_CONFIRM("admin.kit.delete-confirm", "kit", "confirm"),
    KIT_DELETED("admin.kit.deleted", "kit"),
    KIT_ICON_SET("admin.kit.icon-set", "kit", "icon"),
    KIT_ICON_NO_ITEM("admin.kit.icon-no-item"),
    KIT_RULE_SET("admin.kit.rule-set", "kit", "rule", "value"),
    KIT_RULE_INVALID("admin.kit.rule-invalid", "rule", "reason"),
    KIT_UNKNOWN_RULE("admin.kit.unknown-rule", "rule", "rules"),
    KIT_UNKNOWN_KNOCKBACK("admin.kit.unknown-knockback", "profile", "profiles"),
    KIT_LIST_HEADER("admin.kit.list-header", "count"),
    KIT_LIST_ENTRY("admin.kit.list-entry", "kit", "name", "ranked", "tags", "items"),
    KIT_LIST_EMPTY("admin.kit.list-empty"),
    KIT_DEFAULTS_INSTALLED("admin.kit.defaults-installed", "count", "kits"),
    KIT_DEFAULTS_NONE("admin.kit.defaults-none"),
    KIT_RULES_TITLE("admin.kit.rules.title", "kit"),
    KIT_RULES_ENTRY("admin.kit.rules.entry", "rule", "value"),
    KIT_RULES_HINT_TOGGLE("admin.kit.rules.hint-toggle"),
    KIT_RULES_HINT_DURATION("admin.kit.rules.hint-duration"),
    KIT_RULES_HINT_CYCLE("admin.kit.rules.hint-cycle"),
    KIT_RULES_HINT_COMMAND("admin.kit.rules.hint-command", "kit", "rule"),

    KIT_SELECT_TITLE("kit.select.title"),
    KIT_SELECT_LORE_DEFAULT("kit.select.lore-default"),
    KIT_SELECT_LORE_CUSTOM("kit.select.lore-custom"),
    KIT_SELECT_EMPTY("kit.select.empty"),
    KIT_EDITOR_TITLE("kit.editor.title", "kit"),
    KIT_EDITOR_OPENED("kit.editor.opened", "kit"),
    KIT_EDITOR_SAVE_ICON("kit.editor.save-icon"),
    KIT_EDITOR_RESET_ICON("kit.editor.reset-icon"),
    KIT_EDITOR_CANCEL_ICON("kit.editor.cancel-icon"),
    KIT_EDITOR_INFO_ICON("kit.editor.info-icon", "kit"),
    KIT_EDITOR_SAVED("kit.editor.saved", "kit"),
    KIT_EDITOR_RESET("kit.editor.reset", "kit"),
    KIT_EDITOR_CANCELLED("kit.editor.cancelled"),
    KIT_EDITOR_INVALID("kit.editor.invalid"),
    KIT_EDITOR_OUTDATED("kit.editor.outdated", "kit"),
    KIT_PREVIEW_TITLE("kit.preview.title", "kit"),
    KIT_PREVIEW_BACK_ICON("kit.preview.back-icon"),

    ARENA_DRAFT_STARTED("admin.arena.draft-started", "arena"),
    ARENA_DRAFT_EDITING("admin.arena.draft-editing", "arena"),
    ARENA_NO_DRAFT("admin.arena.no-draft"),
    ARENA_WAND("admin.arena.wand"),
    ARENA_POS_SET("admin.arena.pos-set", "corner", "x", "y", "z", "size"),
    ARENA_SPAWN_SET("admin.arena.spawn-set", "index", "count"),
    ARENA_BOUNDS_SET("admin.arena.bounds-set", "size"),
    ARENA_BUILDLIMIT_SET("admin.arena.buildlimit-set", "height"),
    ARENA_TAGS_SET("admin.arena.tags-set", "tags"),
    ARENA_NEED_CORNERS("admin.arena.need-corners"),
    ARENA_TOO_LARGE("admin.arena.too-large", "size", "max"),
    ARENA_NEED_SPAWNS("admin.arena.need-spawns", "count"),
    ARENA_SPAWN_OUTSIDE("admin.arena.spawn-outside", "index"),
    ARENA_DRAFT_CANCELLED("admin.arena.draft-cancelled", "arena"),
    ARENA_INVALID_ID("admin.arena.invalid-id", "id"),
    ARENA_SAVING("admin.arena.saving", "arena"),
    ARENA_SAVED("admin.arena.saved", "arena", "size", "blocks", "kb", "time"),
    ARENA_SAVE_FAILED("admin.arena.save-failed", "reason"),
    ARENA_UNKNOWN("admin.arena.unknown", "arena", "arenas"),
    ARENA_DELETE_CONFIRM("admin.arena.delete-confirm", "arena", "confirm"),
    ARENA_DELETED("admin.arena.deleted", "arena"),
    ARENA_LIST_HEADER("admin.arena.list-header", "count"),
    ARENA_LIST_ENTRY("admin.arena.list-entry", "arena", "name", "size", "tags", "ready", "used"),
    ARENA_LIST_EMPTY("admin.arena.list-empty"),
    ARENA_DEFAULTS_INSTALLED("admin.arena.defaults-installed", "count", "arenas"),
    ARENA_DEFAULTS_NONE("admin.arena.defaults-none"),
    ARENA_INFO("admin.arena.info", "arena", "name", "size", "blocks", "tags", "spawns", "buildlimit", "source",
            "hash", "ready", "used"),
    ARENA_POOL_HEADER("admin.arena.pool-header", "used", "max", "ready", "busy", "building", "budget", "maxtick"),
    ARENA_POOL_ENTRY("admin.arena.pool-entry", "slot", "state", "arena", "uses"),
    ARENA_POOL_EMPTY("admin.arena.pool-empty"),
    ARENA_POOL_BUILDING("admin.arena.pool-building", "arena", "count"),
    ARENA_POOL_BUILT("admin.arena.pool-built", "arena", "count", "time", "maxtick", "budget"),
    ARENA_POOL_FULL("admin.arena.pool-full"),
    ARENA_TRY_PREPARING("admin.arena.try-preparing", "arena"),
    ARENA_TRY_STARTED("admin.arena.try-started", "arena", "slot"),
    ARENA_TRY_ENDED("admin.arena.try-ended", "changes"),
    ARENA_TRY_UNAVAILABLE("admin.arena.try-unavailable", "reason"),
    ARENA_VERIFY_RUNNING("admin.arena.verify-running", "slot"),
    ARENA_VERIFY_RESULT("admin.arena.verify-result", "slot", "blocks", "differences", "time"),
    ARENA_UNKNOWN_SLOT("admin.arena.unknown-slot", "slot"),
    ARENA_BUILD_DENIED("arena.build-denied"),

    QUEUE_MENU_TITLE("queue.menu.title"),
    QUEUE_MENU_KIT("queue.menu.kit", "kit", "queued", "fighting"),
    QUEUE_MENU_KIT_QUEUED("queue.menu.kit-queued", "kit", "queued", "fighting"),
    QUEUE_NO_KITS("queue.no-kits"),
    QUEUE_JOINED("queue.joined", "kit"),
    QUEUE_SEARCHING("queue.searching", "kit", "time"),
    QUEUE_LEFT("queue.left", "kit"),
    QUEUE_PING_TOO_HIGH("queue.ping-too-high", "ping", "limit"),

    MATCH_NO_ARENA("match.no-arena", "kit"),
    MATCH_FOUND("match.found", "opponent", "kit"),
    MATCH_PREPARING("match.preparing", "kit"),
    MATCH_ARENA_UNAVAILABLE("match.arena-unavailable"),
    MATCH_COUNTDOWN("match.countdown", "seconds", "round"),
    MATCH_START("match.start", "round"),
    MATCH_ROUND_WON("match.round-won", "winner", "round", "score"),
    MATCH_OPPONENT_LEFT("match.opponent-left", "player"),
    MATCH_LEFT("match.left"),
    MATCH_END_VICTORY("match.end.victory"),
    MATCH_END_DEFEAT("match.end.defeat"),
    MATCH_END_DRAW("match.end.draw"),
    MATCH_END_ABORTED("match.end.aborted"),
    MATCH_END_SPECTATOR("match.end.spectator", "winner"),
    MATCH_RESULT_VICTORY("match.result.victory"),
    MATCH_RESULT_DEFEAT("match.result.defeat"),
    MATCH_RESULT_DRAW("match.result.draw"),
    MATCH_RESULT_ABORTED("match.result.aborted"),
    MATCH_RESULT_WINNER("match.result.winner", "winner"),
    MATCH_RESULT_FORFEIT("match.result.forfeit"),
    MATCH_RESULT_TIMEOUT("match.result.timeout"),
    MATCH_SUMMARY_HEADER("match.summary.header", "result", "kit", "arena", "duration", "score"),
    MATCH_SUMMARY_PLAYER("match.summary.player", "name", "health", "hits", "combo", "crits", "dealt", "taken",
            "inventory"),
    MATCH_SUMMARY_POTIONS("match.summary.potions", "thrown", "missed", "accuracy"),
    MATCH_SUMMARY_ITEMS("match.summary.items", "pearls", "gapples", "arrows", "hit", "accuracy"),
    MATCH_SUMMARY_LINK("match.summary.link", "url", "link"),
    MATCH_SUMMARY_REMATCH("match.summary.rematch", "opponent", "rematch"),
    MATCH_SUMMARY_FOOTER("match.summary.footer"),
    MATCH_INVENTORY_TITLE("match.inventory.title", "name"),
    MATCH_INVENTORY_STATE("match.inventory.state", "health", "food", "potionsleft"),
    MATCH_INVENTORY_STATS("match.inventory.stats", "hits", "combo", "crits", "dealt", "taken", "potions", "missed",
            "pearls", "gapples", "arrows", "hit"),
    MATCH_INVENTORY_UNKNOWN("match.inventory.unknown"),

    DUEL_SENT("duel.sent", "player", "kit", "seconds"),
    DUEL_RECEIVED("duel.received", "player", "kit", "seconds", "accept", "deny"),
    DUEL_DENIED("duel.denied", "player"),
    DUEL_DENIED_BY_YOU("duel.denied-by-you", "player"),
    DUEL_EXPIRED("duel.expired", "player"),
    DUEL_NO_REQUEST("duel.no-request", "player"),
    DUEL_SELF("duel.self"),
    DUEL_TARGET_BUSY("duel.target-busy", "player"),
    DUEL_MENU_TITLE("duel.menu.title", "player"),
    DUEL_MENU_KIT("duel.menu.kit", "kit"),

    SPECTATE_STARTED("spectate.started", "player", "kit"),
    SPECTATE_ENDED("spectate.ended"),
    SPECTATE_NOT_IN_MATCH("spectate.not-in-match", "player"),
    LEAVE_NOTHING("leave.nothing");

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
