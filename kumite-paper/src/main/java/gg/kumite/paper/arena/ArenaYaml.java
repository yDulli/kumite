package gg.kumite.paper.arena;

import gg.kumite.core.arena.Box;
import gg.kumite.core.kit.KitRule;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Reads and writes {@code arenas/<id>.yml}. Kumite writes the whole file whenever the arena is saved.
 */
final class ArenaYaml {

    private ArenaYaml() {
    }

    static String write(ArenaDefinition arena) {
        StringBuilder spawns = new StringBuilder();
        for (ArenaDefinition.Spawn spawn : arena.spawns()) {
            spawns.append("  - [").append(number(spawn.x())).append(", ").append(number(spawn.y())).append(", ")
                    .append(number(spawn.z())).append(", ").append(number(spawn.yaw())).append(", ")
                    .append(number(spawn.pitch())).append("]\n");
        }
        ArenaDefinition.Source source = arena.source();
        String sourceText = source == null
                ? "source: {}\n"
                : "source: { world: " + quote(source.world()) + ", min: " + corner(source.region().minX(),
                source.region().minY(), source.region().minZ()) + ", max: " + corner(source.region().maxX(),
                source.region().maxY(), source.region().maxZ()) + " }\n";
        return """
                # Arena "%1$s" – managed by Kumite (/kumite arena …). The blocks are stored in %1$s.blocks.
                # Positions are relative to the arena's lowest corner. Edit this file and run /kumite reload,
                # or change the arena in game and save it again.
                id: %1$s
                # Name shown to players (MiniMessage).
                display-name: %2$s
                # Kits with at least one of these arena tags can be played here.
                tags: [%3$s]
                # Spawn points as [x, y, z, yaw, pitch]: team 1, team 2, …
                spawns:
                %4$s# Area players may be in and build within: lowest and highest corner.
                bounds: { min: %5$s, max: %6$s }
                # Highest y where players may place blocks.
                build-limit: %7$d
                # Where the arena was built. /kumite arena create %1$s selects this region again for re-saving.
                %8$s# Who saved the arena and when.
                author: %9$s
                saved-at: "%10$s"
                """.formatted(
                arena.id(),
                quote(arena.displayName()),
                String.join(", ", arena.tags().stream().sorted().toList()),
                spawns,
                corner(arena.bounds().minX(), arena.bounds().minY(), arena.bounds().minZ()),
                corner(arena.bounds().maxX(), arena.bounds().maxY(), arena.bounds().maxZ()),
                arena.buildLimit(),
                sourceText,
                quote(arena.author()),
                Instant.ofEpochMilli(arena.createdAt()));
    }

    /**
     * Reads an arena file.
     *
     * @throws IllegalArgumentException if a required value is missing or broken
     */
    static ArenaDefinition read(ConfigurationSection yaml, String fileId, List<String> warnings) {
        String file = "arenas/" + fileId + ".yml";
        Set<String> tags = new LinkedHashSet<>();
        for (String tag : yaml.getStringList("tags")) {
            try {
                tags.addAll(KitRule.tags(tag));
            } catch (IllegalArgumentException e) {
                warnings.add(file + ": tag '" + tag + "' – " + e.getMessage());
            }
        }
        if (tags.isEmpty()) {
            tags.add("classic");
        }
        List<ArenaDefinition.Spawn> spawns = new ArrayList<>();
        for (Object entry : yaml.getList("spawns", List.of())) {
            if (entry instanceof List<?> values && values.size() >= 3) {
                spawns.add(new ArenaDefinition.Spawn(num(values, 0), num(values, 1), num(values, 2),
                        (float) (values.size() > 3 ? num(values, 3) : 0), (float) (values.size() > 4 ? num(values, 4) : 0)));
            } else {
                warnings.add(file + ": spawn " + entry + " is not [x, y, z, yaw, pitch], skipped");
            }
        }
        if (spawns.size() < 2) {
            throw new IllegalArgumentException(file + " needs at least 2 spawns");
        }
        Box bounds = box(yaml.getConfigurationSection("bounds"), file + ": bounds");
        ArenaDefinition.Source source = null;
        ConfigurationSection sourceSection = yaml.getConfigurationSection("source");
        if (sourceSection != null && sourceSection.isString("world")) {
            source = new ArenaDefinition.Source(sourceSection.getString("world"), box(sourceSection, file + ": source"));
        }
        long savedAt = savedAt(yaml.get("saved-at"));
        return new ArenaDefinition(fileId,
                yaml.getString("display-name", ArenaDefinition.defaultDisplayName(fileId)),
                tags, spawns, bounds,
                yaml.getInt("build-limit", bounds.maxY()),
                source,
                yaml.getString("author", "unknown"),
                savedAt);
    }

    /** Unquoted ISO timestamps are parsed as dates by SnakeYAML, quoted ones stay strings. */
    private static long savedAt(Object value) {
        if (value instanceof Date date) {
            return date.getTime();
        }
        try {
            return value == null ? 0 : Instant.parse(String.valueOf(value)).toEpochMilli();
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private static Box box(ConfigurationSection section, String what) {
        if (section == null) {
            throw new IllegalArgumentException(what + " is missing");
        }
        List<Integer> min = section.getIntegerList("min");
        List<Integer> max = section.getIntegerList("max");
        if (min.size() != 3 || max.size() != 3) {
            throw new IllegalArgumentException(what + " needs min: [x, y, z] and max: [x, y, z]");
        }
        return Box.of(min.get(0), min.get(1), min.get(2), max.get(0), max.get(1), max.get(2));
    }

    private static double num(List<?> values, int index) {
        Object value = values.get(index);
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        return Double.parseDouble(String.valueOf(value));
    }

    private static String corner(int x, int y, int z) {
        return "[" + x + ", " + y + ", " + z + "]";
    }

    private static String number(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    private static String quote(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }
}
