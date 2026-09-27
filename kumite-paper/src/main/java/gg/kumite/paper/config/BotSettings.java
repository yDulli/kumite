package gg.kumite.paper.config;

import gg.kumite.core.bot.BotDifficulty;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.bukkit.configuration.ConfigurationSection;

/**
 * config.yml → {@code bots}.
 *
 * @param enabled      bot fights can be started
 * @param kits         kits bots fight in; empty = every kit
 * @param difficulties the difficulties in config order
 */
public record BotSettings(boolean enabled, List<String> kits, Map<String, BotDifficulty> difficulties) {

    private static final Pattern ID = Pattern.compile("[a-z0-9_-]{1,32}");

    public static final Map<String, BotDifficulty> DEFAULT_DIFFICULTIES = defaults();

    public static final BotSettings DEFAULT = new BotSettings(true,
            List.of("nodebuff", "debuff", "gapple", "classic", "sumo", "builduhc", "boxing", "soup", "axe", "vanilla"),
            DEFAULT_DIFFICULTIES);

    public BotSettings {
        kits = List.copyOf(kits);
        difficulties = Collections.unmodifiableMap(new LinkedHashMap<>(difficulties));
    }

    private static Map<String, BotDifficulty> defaults() {
        Map<String, BotDifficulty> map = new LinkedHashMap<>();
        map.put("easy", new BotDifficulty("easy", 2.5, 0.6, 0.6, 0.20, 0.0, 0.0, false, 0.8));
        map.put("medium", new BotDifficulty("medium", 2.8, 0.8, 0.75, 0.24, 0.08, 0.3, false, 1.0));
        map.put("hard", new BotDifficulty("hard", 3.0, 0.92, 0.88, 0.27, 0.12, 0.4, true, 1.0));
        map.put("expert", new BotDifficulty("expert", 3.0, 1.0, 0.95, 0.29, 0.16, 0.5, true, 1.0));
        return map;
    }

    /** The difficulty with that id, or {@code null}. */
    public BotDifficulty difficulty(String id) {
        return difficulties.get(id);
    }

    /** Reads the section; broken difficulties are skipped with a warning, an empty list falls back to the defaults. */
    static BotSettings parse(ConfigurationSection yaml, List<String> warnings) {
        ConfigurationSection section = yaml.getConfigurationSection("bots");
        if (section == null) {
            return DEFAULT;
        }
        boolean enabled = section.getBoolean("enabled", true);
        List<String> kits = section.isList("kits") ? section.getStringList("kits") : DEFAULT.kits();
        Map<String, BotDifficulty> difficulties = new LinkedHashMap<>();
        ConfigurationSection levels = section.getConfigurationSection("difficulties");
        if (levels != null) {
            for (String id : levels.getKeys(false)) {
                ConfigurationSection level = levels.getConfigurationSection(id);
                if (level == null || !ID.matcher(id).matches()) {
                    warnings.add("config.yml: bots.difficulties." + id + " is not a valid difficulty, skipped");
                    continue;
                }
                try {
                    difficulties.put(id, new BotDifficulty(id,
                            level.getDouble("reach", 3.0),
                            // Difficulties from before the attack cooldown had hits-per-second: their charge
                            // comes from the default difficulty with the same name.
                            level.getDouble("charge", DEFAULT_DIFFICULTIES.containsKey(id)
                                    ? DEFAULT_DIFFICULTIES.get(id).charge() : 0.9),
                            level.getDouble("accuracy", 0.8),
                            level.getDouble("speed", 0.25),
                            level.getDouble("strafe", 0.1),
                            level.getDouble("heal-at", 0.3),
                            level.getBoolean("jump-reset", false),
                            level.getDouble("damage", 1.0)));
                } catch (IllegalArgumentException e) {
                    warnings.add("config.yml: bots.difficulties." + id + " – " + e.getMessage() + ", skipped");
                }
            }
        }
        if (difficulties.isEmpty()) {
            warnings.add("config.yml: bots.difficulties has no usable difficulty, using the defaults");
            difficulties = DEFAULT_DIFFICULTIES;
        }
        return new BotSettings(enabled, new ArrayList<>(kits), difficulties);
    }
}
