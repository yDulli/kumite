package gg.kumite.paper.arena;

import gg.kumite.core.arena.Box;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * An arena's settings. All positions are relative to the template's lowest corner.
 *
 * @param id          unique lower-case id, also the file name
 * @param displayName MiniMessage name
 * @param tags        kits with a matching arena tag can use this arena
 * @param spawns      spawn points (team 1, team 2, …)
 * @param bounds      area players may be in and build within
 * @param buildLimit  highest y where players may place blocks
 * @param source      where the template was captured, for re-saving; may be {@code null}
 * @param author      who saved it
 * @param createdAt   epoch millis of the last save
 */
public record ArenaDefinition(
        String id,
        String displayName,
        Set<String> tags,
        List<Spawn> spawns,
        Box bounds,
        int buildLimit,
        Source source,
        String author,
        long createdAt
) {

    private static final Pattern ID = Pattern.compile("[a-z0-9_-]{1,32}");

    public ArenaDefinition {
        if (!isValidId(id)) {
            throw new IllegalArgumentException("Arena ids use 1-32 lower-case letters, digits, '-' or '_': " + id);
        }
        tags = Set.copyOf(tags);
        spawns = List.copyOf(spawns);
    }

    public static boolean isValidId(String id) {
        return ID.matcher(id).matches();
    }

    public static String defaultDisplayName(String id) {
        return "<primary>" + id.substring(0, 1).toUpperCase(Locale.ROOT) + id.substring(1);
    }

    /**
     * A spawn point relative to the template's lowest corner.
     */
    public record Spawn(double x, double y, double z, float yaw, float pitch) {
    }

    /**
     * Where the template was captured.
     *
     * @param world  world name
     * @param region absolute region
     */
    public record Source(String world, Box region) {
    }
}
