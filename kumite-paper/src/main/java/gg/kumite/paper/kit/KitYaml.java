package gg.kumite.paper.kit;

import gg.kumite.core.kit.Kit;
import gg.kumite.core.kit.KitRule;
import gg.kumite.core.kit.KitRules;
import gg.kumite.core.kit.WinCondition;
import gg.kumite.core.util.Durations;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Reads and writes {@code kits/<id>.yml}. Kumite writes the whole file (with comments) whenever a kit changes, so
 * hand edits survive until the next change made in game.
 */
final class KitYaml {

    private KitYaml() {
    }

    static String write(Kit kit) {
        KitRules rules = kit.rules();
        return """
                # Kit "%1$s" – managed by Kumite. Change it in game (/kumite kit rule %1$s) or edit this file and
                # run /kumite reload. The items live next to this file in %1$s.items (/kumite kit edit + save).
                id: %1$s
                # Name shown to players (MiniMessage).
                display-name: %2$s
                # Menu icon (material name).
                icon: %3$s
                # Has a ranked queue.
                ranked: %4$s
                # Arenas with at least one of these tags can host this kit.
                arena-tags: [%5$s]
                # death | fall (Sumo: falling out of the arena loses the round) | hits (Boxing: rules.hits-to-win)
                win-condition: %6$s
                # Best of how many rounds (1, 3, 5, …).
                rounds: %14$d
                # Players may add extra items from the kit room in the kit editor (items: /kumite kit room %1$s).
                kit-room: %15$s
                rules:
                  # Players may place and break blocks.
                  build: %7$s
                  # Hunger drains.
                  hunger: %8$s
                  # Health regenerates from saturation.
                  natural-regen: %9$s
                  # Players take fall damage.
                  fall-damage: %10$s
                  # Time between two ender pearls (0s = vanilla).
                  pearl-cooldown: %11$s
                  # The match ends in a draw after this time.
                  max-duration: %12$s
                  # Knockback profile from knockback.yml.
                  knockback: %13$s
                  # With win-condition hits: the hits that win a round (hits do no damage).
                  hits-to-win: %16$d
                  # Mushroom stew heals 3.5 hearts right away when used.
                  soup: %17$s
                  # Players may break the arena's snow, which drops nothing (Spleef).
                  spleef: %18$s
                """.formatted(
                kit.id(),
                quote(kit.displayName()),
                kit.icon(),
                kit.ranked(),
                String.join(", ", kit.arenaTags().stream().sorted().toList()),
                kit.winCondition().id(),
                rules.build(),
                rules.hunger(),
                rules.naturalRegen(),
                rules.fallDamage(),
                Durations.format(rules.pearlCooldown()),
                Durations.format(rules.maxDuration()),
                rules.knockback(),
                kit.rounds(),
                kit.kitRoom(),
                rules.hitsToWin(),
                rules.soup(),
                rules.spleef());
    }

    /**
     * Reads a kit file. Invalid values fall back to defaults with a warning.
     *
     * @param fileId file name without extension, used when the id is missing
     */
    static Kit read(ConfigurationSection yaml, String fileId, List<String> warnings) {
        String id = yaml.getString("id", fileId).toLowerCase(Locale.ROOT);
        if (!id.equals(fileId)) {
            warnings.add("kits/" + fileId + ".yml: id '" + id + "' does not match the file name, using '" + fileId + "'");
            id = fileId;
        }
        Kit defaults = Kit.create(id, "iron_sword");
        KitRules d = KitRules.DEFAULT;
        String file = "kits/" + id + ".yml";

        Set<String> tags = new LinkedHashSet<>();
        for (String tag : yaml.getStringList("arena-tags")) {
            try {
                tags.addAll(KitRule.tags(tag));
            } catch (IllegalArgumentException e) {
                warnings.add(file + ": arena tag '" + tag + "' – " + e.getMessage());
            }
        }
        if (tags.isEmpty()) {
            tags.addAll(defaults.arenaTags());
        }
        String winId = yaml.getString("win-condition", "death");
        WinCondition win = WinCondition.byId(winId).orElseGet(() -> {
            warnings.add(file + ": win-condition '" + winId + "' is not death, fall or hits, using death");
            return WinCondition.DEATH;
        });
        KitRules rules = new KitRules(
                yaml.getBoolean("rules.build", d.build()),
                yaml.getBoolean("rules.hunger", d.hunger()),
                yaml.getBoolean("rules.natural-regen", d.naturalRegen()),
                yaml.getBoolean("rules.fall-damage", d.fallDamage()),
                duration(yaml, "rules.pearl-cooldown", d.pearlCooldown(), false, file, warnings),
                duration(yaml, "rules.max-duration", d.maxDuration(), true, file, warnings),
                yaml.getString("rules.knockback", d.knockback()).toLowerCase(Locale.ROOT),
                hitsToWin(yaml, d.hitsToWin(), file, warnings),
                yaml.getBoolean("rules.soup", d.soup()),
                yaml.getBoolean("rules.spleef", d.spleef()));
        int rounds = yaml.getInt("rounds", 1);
        if (rounds < 1 || rounds > Kit.MAX_ROUNDS || rounds % 2 == 0) {
            warnings.add(file + ": rounds '" + rounds + "' must be odd, from 1 to " + Kit.MAX_ROUNDS + ", using 1");
            rounds = 1;
        }
        return new Kit(id,
                yaml.getString("display-name", defaults.displayName()),
                yaml.getString("icon", defaults.icon()).toLowerCase(Locale.ROOT),
                yaml.getBoolean("ranked", false),
                tags, win, rounds, rules, yaml.getBoolean("kit-room", false));
    }

    private static int hitsToWin(ConfigurationSection yaml, int fallback, String file, List<String> warnings) {
        int hits = yaml.getInt("rules.hits-to-win", fallback);
        if (hits < 1 || hits > 1000) {
            warnings.add(file + ": rules.hits-to-win '" + hits + "' must be from 1 to 1000, using " + fallback);
            return fallback;
        }
        return hits;
    }

    private static Duration duration(ConfigurationSection yaml, String path, Duration fallback, boolean positive,
                                     String file, List<String> warnings) {
        String value = yaml.getString(path);
        if (value == null) {
            return fallback;
        }
        try {
            Duration duration = Durations.parse(value);
            if (positive && duration.isZero()) {
                throw new IllegalArgumentException("must be longer than 0s");
            }
            return duration;
        } catch (IllegalArgumentException e) {
            warnings.add(file + ": " + path + " '" + value + "' – " + e.getMessage() + ", using "
                    + Durations.format(fallback));
            return fallback;
        }
    }

    /** Double-quoted YAML scalar. */
    static String quote(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }
}
