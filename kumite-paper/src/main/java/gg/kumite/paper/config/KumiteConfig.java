package gg.kumite.paper.config;

import gg.kumite.core.log.DebugCategory;
import gg.kumite.core.player.PlayerSettings;
import gg.kumite.core.util.Durations;
import gg.kumite.paper.storage.StorageSettings;
import gg.kumite.paper.storage.StorageType;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.GameMode;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Typed, immutable view of config.yml.
 *
 * <p>Invalid values fall back to their default and produce a warning, except where guessing would be dangerous
 * (storage type and table prefix): those fail loudly.
 *
 * @param configVersion layout version of the file
 * @param language      active language file name without extension
 * @param theme         colors for the theme tags
 * @param storage       database settings
 * @param arenas        arena instance settings
 * @param lobby         lobby settings
 * @param matches       match, queue and duel settings
 * @param playerSettings defaults of the personal settings
 * @param display       scoreboard and tab list
 * @param web           the built-in web pages
 * @param debug         debug output settings
 */
public record KumiteConfig(int configVersion, String language, Theme theme, StorageSettings storage,
                           ArenaSettings arenas, LobbySettings lobby, MatchSettings matches,
                           PlayerSettings playerSettings, DisplaySettings display, PartySettings party,
                           ClanSettings clans, EventSettings events, BotSettings bots, ChatSettings chat,
                           WebSettings web, DebugSettings debug) {

    /** User-owned sections of config.yml whose entries are never re-added. */
    public static final Set<String> OPAQUE_PATHS = Set.of("storage.properties", "theme.gradients", "bots.difficulties");

    private static final Pattern LANGUAGE = Pattern.compile("[a-z0-9_-]{1,16}");

    /**
     * Reads config.yml.
     *
     * @param yaml       parsed config.yml
     * @param dataFolder plugin folder, base for relative paths
     * @param warnings   receives a message for every invalid value that was replaced by its default
     * @throws ConfigException if the storage settings are invalid
     */
    public static KumiteConfig parse(ConfigurationSection yaml, Path dataFolder, List<String> warnings)
            throws ConfigException {
        Values values = new Values(yaml, warnings);

        String language = yaml.getString("language", "en").strip().toLowerCase(Locale.ROOT);
        if (!LANGUAGE.matcher(language).matches()) {
            warnings.add("config.yml: language '" + language + "' is not a valid file name, using 'en'");
            language = "en";
        }

        Theme theme = new Theme(
                values.color("theme.primary", Theme.DEFAULT.primary()),
                values.color("theme.accent", Theme.DEFAULT.accent()),
                values.color("theme.text", Theme.DEFAULT.text()),
                values.color("theme.muted", Theme.DEFAULT.muted()),
                values.color("theme.success", Theme.DEFAULT.success()),
                values.color("theme.error", Theme.DEFAULT.error()),
                parseGradients(yaml, warnings),
                values.bool("theme.small-caps", true));

        WebSettings web = parseWeb(yaml, values);
        return new KumiteConfig(yaml.getInt("config-version", 1), language, theme,
                parseStorage(yaml, values, dataFolder), parseArenas(values), parseLobby(yaml, warnings),
                parseMatches(yaml, values, web), parsePlayerSettings(values),
                new DisplaySettings(values.bool("scoreboard.enabled", true), values.bool("scoreboard.health-below-name", true),
                        values.bool("tablist.enabled", true)),
                parseParty(yaml, values),
                parseClans(yaml, values),
                parseEvents(values),
                BotSettings.parse(yaml, warnings),
                new ChatSettings(values.bool("chat.format", true), yaml.getString("chat.rank", "").strip(),
                        values.bool("chat.join-messages", true), values.bool("chat.welcome", true)),
                web,
                parseDebug(yaml, warnings));
    }

    private static WebSettings parseWeb(ConfigurationSection yaml, Values values) {
        WebSettings defaults = WebSettings.DEFAULT;
        String bind = yaml.getString("web.bind", defaults.bind()).strip();
        if (!bind.matches("[0-9A-Za-z.:-]{1,253}")) {
            values.warnings().add("config.yml: web.bind '" + bind + "' is not an address, using " + defaults.bind());
            bind = defaults.bind();
        }
        String publicUrl = yaml.getString("web.public-url", "").strip();
        while (publicUrl.endsWith("/")) {
            publicUrl = publicUrl.substring(0, publicUrl.length() - 1);
        }
        if (!publicUrl.isEmpty() && !publicUrl.matches("https?://[^\\s\"'<>]+")) {
            values.warnings().add("config.yml: web.public-url must start with https:// or http://, links are hidden");
            publicUrl = "";
        }
        String name = yaml.getString("web.name", defaults.name()).strip();
        return new WebSettings(values.bool("web.enabled", defaults.enabled()), bind,
                values.intInRange("web.port", defaults.port(), 1, 65_535), publicUrl,
                name.isEmpty() ? defaults.name() : name,
                values.intInRange("web.requests-per-minute", defaults.requestsPerMinute(), 0, 100_000),
                values.bool("web.trust-proxy", defaults.trustProxy()));
    }

    /** Standard MiniMessage and theme tags a gradient must not replace. */
    private static final Set<String> RESERVED_TAGS = Set.of("primary", "accent", "text", "muted", "success", "error",
            "prefix", "gradient", "rainbow", "bold", "b", "italic", "i", "em", "underlined", "u", "strikethrough", "st",
            "obfuscated", "obf", "reset", "color", "c", "colour", "click", "hover", "key", "lang", "tr", "translate",
            "insert", "font", "newline", "br", "transition", "selector", "score", "nbt", "pride", "shadow", "black",
            "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple", "gold", "gray", "grey", "dark_gray",
            "dark_grey", "blue", "green", "aqua", "red", "light_purple", "yellow", "white");
    private static final Pattern GRADIENT_NAME = Pattern.compile("[a-z0-9_-]{1,32}");

    /** theme.gradients: name → list of at least two hex colors. */
    private static Map<String, List<String>> parseGradients(ConfigurationSection yaml, List<String> warnings) {
        ConfigurationSection section = yaml.getConfigurationSection("theme.gradients");
        if (section == null) {
            return Theme.DEFAULT_GRADIENTS;
        }
        Map<String, List<String>> gradients = new HashMap<>();
        for (String name : section.getKeys(false)) {
            String where = "config.yml: theme.gradients." + name;
            if (!GRADIENT_NAME.matcher(name).matches() || RESERVED_TAGS.contains(name)) {
                warnings.add(where + " – the name must be a-z, 0-9, _ or - and not a MiniMessage tag, skipped");
                continue;
            }
            List<String> colors = new ArrayList<>();
            for (String color : section.getStringList(name)) {
                TextColor parsed = TextColor.fromHexString(color.strip());
                if (parsed == null) {
                    warnings.add(where + " – '" + color + "' is not a hex color like #E5484D, skipped");
                    colors = null;
                    break;
                }
                colors.add(parsed.asHexString());
            }
            if (colors == null || colors.size() < 2) {
                if (colors != null) {
                    warnings.add(where + " needs at least two colors, skipped");
                }
                continue;
            }
            gradients.put(name, List.copyOf(colors));
        }
        return gradients;
    }

    private static LobbySettings parseLobby(ConfigurationSection yaml, List<String> warnings) {
        String mode = yaml.getString("lobby.game-mode", "adventure").strip().toUpperCase(Locale.ROOT);
        GameMode gameMode;
        try {
            gameMode = GameMode.valueOf(mode);
        } catch (IllegalArgumentException e) {
            warnings.add("config.yml: lobby.game-mode '" + mode.toLowerCase(Locale.ROOT)
                    + "' is not adventure, survival, creative or spectator, using adventure");
            gameMode = GameMode.ADVENTURE;
        }
        return new LobbySettings(gameMode, yaml.getBoolean("lobby.teleport-on-join", true),
                yaml.getBoolean("lobby.protect", true), yaml.getInt("lobby.void-y", -80),
                yaml.getBoolean("lobby.double-jump", true), yaml.getBoolean("lobby.always-day", true),
                yaml.getBoolean("lobby.clear-weather", true), yaml.getBoolean("lobby.no-mobs", true),
                yaml.getBoolean("lobby.no-locator-bar", true));
    }

    private static PartySettings parseParty(ConfigurationSection yaml, Values values) {
        PartySettings defaults = PartySettings.DEFAULT;
        return new PartySettings(
                values.intInRange("party.max-size", defaults.maxSize(), 2, 50),
                values.durationInRange("party.invite-timeout", defaults.inviteTimeout(), Duration.ofSeconds(10),
                        Duration.ofMinutes(10)),
                yaml.getString("party.chat-prefix", defaults.chatPrefix()).strip());
    }

    private static ClanSettings parseClans(ConfigurationSection yaml, Values values) {
        ClanSettings defaults = ClanSettings.DEFAULT;
        int maxSize = values.intInRange("clans.war.max-size", defaults.maxSize(), 1, 10);
        int defaultSize = values.intInRange("clans.war.default-size", defaults.defaultSize(), 1, 10);
        if (defaultSize > maxSize) {
            values.warnings().add("config.yml: clans.war.default-size is larger than clans.war.max-size, using "
                    + maxSize);
            defaultSize = maxSize;
        }
        return new ClanSettings(
                values.bool("clans.enabled", defaults.enabled()),
                values.intInRange("clans.max-members", defaults.maxMembers(), 2, 200),
                values.durationInRange("clans.invite-timeout", defaults.inviteTimeout(), Duration.ofSeconds(10),
                        Duration.ofMinutes(10)),
                yaml.getString("clans.chat-prefix", defaults.chatPrefix()).strip(),
                values.bool("clans.tab-list-tag", defaults.tabListTag()),
                values.bool("clans.name-tag", defaults.nameTag()),
                values.durationInRange("clans.war.challenge-timeout", defaults.challengeTimeout(), Duration.ofSeconds(10),
                        Duration.ofMinutes(10)),
                values.durationInRange("clans.war.gather-time", defaults.gatherTime(), Duration.ofSeconds(10),
                        Duration.ofMinutes(10)),
                defaultSize, maxSize,
                values.intInRange("clans.war.k-factor", (int) defaults.kFactor(), 1, 100),
                values.bool("clans.war.announce", defaults.announce()),
                values.durationInRange("clans.war.repeat-window", defaults.repeatWindow(), Duration.ZERO,
                        Duration.ofDays(30)));
    }

    private static EventSettings parseEvents(Values values) {
        EventSettings defaults = EventSettings.DEFAULT;
        int min = values.intInRange("events.min-players", defaults.minPlayers(), 2, 256);
        int max = values.intInRange("events.max-players", defaults.maxPlayers(), 2, 256);
        if (max < min) {
            values.warnings().add("config.yml: events.max-players is smaller than events.min-players, using " + min);
            max = min;
        }
        return new EventSettings(
                values.durationInRange("events.signup-time", defaults.signupTime(), Duration.ofSeconds(10),
                        Duration.ofMinutes(10)),
                min, max,
                values.durationInRange("events.sumo-pause", defaults.sumoPause(), Duration.ZERO, Duration.ofSeconds(30)),
                values.intInRange("events.koth.radius", (int) defaults.kothRadius(), 1, 32),
                values.intInRange("events.koth.points", defaults.kothPoints(), 5, 600));
    }

    private static PlayerSettings parsePlayerSettings(Values values) {
        PlayerSettings settings = PlayerSettings.DEFAULT;
        for (PlayerSettings.Toggle toggle : PlayerSettings.Toggle.values()) {
            settings = settings.with(toggle, values.bool("player-settings." + toggle.id(), true));
        }
        return settings;
    }

    private static MatchSettings parseMatches(ConfigurationSection yaml, Values values, WebSettings web) {
        MatchSettings defaults = MatchSettings.DEFAULT;
        String link = yaml.getString("matches.link", "").strip();
        if (!link.isEmpty() && !link.startsWith("https://") && !link.startsWith("http://")) {
            values.warnings().add("config.yml: matches.link must start with https:// or http://, the link is hidden");
            link = "";
        }
        if (link.isEmpty() && web.enabled()) {
            // Kumite's own match pages, once players know where to find them.
            link = web.matchLink();
        }
        return new MatchSettings(
                values.intInRange("matches.countdown", defaults.countdown(), 0, 10),
                values.durationInRange("matches.round-delay", defaults.roundDelay(), Duration.ZERO, Duration.ofSeconds(30)),
                values.durationInRange("matches.end-delay", defaults.endDelay(), Duration.ZERO, Duration.ofSeconds(30)),
                values.intInRange("matches.ping-limit", defaults.pingLimit(), 0, 10_000),
                values.durationInRange("matches.duel-timeout", defaults.duelTimeout(), Duration.ofSeconds(5),
                        Duration.ofMinutes(10)),
                link);
    }

    private static StorageSettings parseStorage(ConfigurationSection yaml, Values values, Path dataFolder)
            throws ConfigException {
        String typeId = yaml.getString("storage.type", "sqlite");
        StorageType type = StorageType.byId(typeId).orElseThrow(() -> new ConfigException(
                "config.yml: storage.type '" + typeId + "' is not valid. Use sqlite, mysql or mariadb."));

        Map<String, String> properties = new LinkedHashMap<>();
        ConfigurationSection propertySection = yaml.getConfigurationSection("storage.properties");
        if (propertySection != null) {
            for (String key : propertySection.getKeys(false)) {
                properties.put(key, String.valueOf(propertySection.get(key)));
            }
        }

        StorageSettings.Pool pool = new StorageSettings.Pool(
                values.intInRange("storage.pool.maximum-pool-size", 8, 1, 100),
                values.intInRange("storage.pool.minimum-idle", 2, 0, 100),
                values.duration("storage.pool.connection-timeout", Duration.ofSeconds(10)),
                values.duration("storage.pool.max-lifetime", Duration.ofMinutes(30)));
        try {
            return new StorageSettings(
                    type,
                    dataFolder.resolve(yaml.getString("storage.sqlite-file", "kumite.db")).normalize(),
                    yaml.getString("storage.host", "localhost"),
                    values.intInRange("storage.port", 3306, 1, 65535),
                    yaml.getString("storage.database", "kumite"),
                    yaml.getString("storage.username", "kumite"),
                    yaml.getString("storage.password", ""),
                    yaml.getString("storage.table-prefix", "kumite_"),
                    properties,
                    pool);
        } catch (IllegalArgumentException e) {
            throw new ConfigException("config.yml: storage – " + e.getMessage(), e);
        }
    }

    private static ArenaSettings parseArenas(Values values) {
        Duration tickBudget = values.duration("arenas.tick-budget", Duration.ofMillis(3));
        if (tickBudget.compareTo(Duration.ofMillis(1)) < 0 || tickBudget.compareTo(Duration.ofMillis(25)) > 0) {
            values.warnings().add("config.yml: arenas.tick-budget must be between 1ms and 25ms, using 3ms");
            tickBudget = Duration.ofMillis(3);
        }
        return new ArenaSettings(
                values.intInRange("arenas.slot-spacing", 256, 192, 16_384),
                values.intInRange("arenas.max-instances", 256, 1, 4096),
                values.intInRange("arenas.base-y", 64, -32, 256),
                tickBudget,
                values.intInRange("arenas.warm-instances", 2, 0, 64),
                values.intInRange("arenas.reset.max-journal-entries", 20_000, 1, 10_000_000),
                values.bool("arenas.reset.verify", true),
                values.bool("arenas.fire-spread", false),
                arenaDistance(values, "arenas.view-distance", 6),
                arenaDistance(values, "arenas.simulation-distance", 4),
                values.durationInRange("arenas.idle-release", Duration.ofMinutes(10), Duration.ZERO, Duration.ofDays(1)));
    }

    /** 0 keeps the server's distance; the server accepts 2 to 32. */
    private static int arenaDistance(Values values, String path, int fallback) {
        int distance = values.intInRange(path, fallback, 0, 32);
        return distance == 1 ? 2 : distance;
    }

    private static DebugSettings parseDebug(ConfigurationSection yaml, List<String> warnings) {
        Set<DebugCategory> categories = EnumSet.noneOf(DebugCategory.class);
        for (String id : yaml.getStringList("debug.categories")) {
            if (id.equalsIgnoreCase("all")) {
                categories.addAll(EnumSet.allOf(DebugCategory.class));
            } else {
                DebugCategory.byId(id).ifPresentOrElse(categories::add,
                        () -> warnings.add("config.yml: unknown debug category '" + id + "'"));
            }
        }
        if (categories.isEmpty()) {
            categories.addAll(EnumSet.allOf(DebugCategory.class));
        }
        return new DebugSettings(yaml.getBoolean("debug.enabled", false), categories);
    }

    /** Typed reads that fall back to a default and record a warning. */
    private record Values(ConfigurationSection yaml, List<String> warnings) {

        TextColor color(String path, TextColor fallback) {
            String value = yaml.getString(path);
            if (value == null) {
                return fallback;
            }
            TextColor color = TextColor.fromHexString(value.strip());
            if (color == null) {
                warnings.add("config.yml: " + path + " '" + value + "' is not a hex color like #E5484D, using "
                        + fallback.asHexString());
                return fallback;
            }
            return color;
        }

        Duration duration(String path, Duration fallback) {
            String value = yaml.getString(path);
            if (value == null) {
                return fallback;
            }
            try {
                return Durations.parse(value);
            } catch (IllegalArgumentException e) {
                warnings.add("config.yml: " + path + " – " + e.getMessage() + ", using " + Durations.format(fallback));
                return fallback;
            }
        }

        Duration durationInRange(String path, Duration fallback, Duration min, Duration max) {
            Duration value = duration(path, fallback);
            if (value.compareTo(min) < 0 || value.compareTo(max) > 0) {
                warnings.add("config.yml: " + path + " must be between " + Durations.format(min) + " and "
                        + Durations.format(max) + ", using " + Durations.format(fallback));
                return fallback;
            }
            return value;
        }

        boolean bool(String path, boolean fallback) {
            if (!yaml.isSet(path)) {
                return fallback;
            }
            if (!yaml.isBoolean(path)) {
                warnings.add("config.yml: " + path + " '" + yaml.get(path) + "' must be true or false, using " + fallback);
                return fallback;
            }
            return yaml.getBoolean(path);
        }

        int intInRange(String path, int fallback, int min, int max) {
            if (!yaml.isSet(path)) {
                return fallback;
            }
            if (!yaml.isInt(path) || yaml.getInt(path) < min || yaml.getInt(path) > max) {
                warnings.add("config.yml: " + path + " '" + yaml.get(path) + "' must be a whole number from " + min
                        + " to " + max + ", using " + fallback);
                return fallback;
            }
            return yaml.getInt(path);
        }
    }
}
