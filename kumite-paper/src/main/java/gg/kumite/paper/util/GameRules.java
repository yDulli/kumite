package gg.kumite.paper.util;

import org.bukkit.GameRule;
import org.bukkit.World;

/**
 * Sets game rules by name on every supported version. Minecraft 1.21.11 renamed the rules (e.g.
 * {@code doDaylightCycle} → {@code advance_time}); the old {@link GameRule} constants are only bridges marked for
 * removal, so Kumite looks rules up by their modern name first and falls back to the legacy one.
 */
public final class GameRules {

    private GameRules() {
    }

    /**
     * Sets a rule.
     *
     * @param modern name since 1.21.11, or {@code null} if the rule no longer exists there
     * @param legacy name up to 1.21.10, or {@code null} if the rule did not exist
     * @return whether a matching rule was found and set
     */
    public static <T> boolean set(World world, T value, String modern, String legacy) {
        return trySet(world, modern, value) || trySet(world, legacy, value);
    }

    @SuppressWarnings("unchecked")
    private static <T> boolean trySet(World world, String name, T value) {
        if (name == null) {
            return false;
        }
        GameRule<?> rule;
        try {
            // Marked for removal on 26.x but the only lookup that exists on every supported version.
            rule = GameRule.getByName(name);
        } catch (IllegalArgumentException | LinkageError e) {
            return false;
        }
        if (rule == null || !rule.getType().isInstance(value)) {
            return false;
        }
        return world.setGameRule((GameRule<T>) rule, value);
    }
}
