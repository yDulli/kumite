package gg.kumite.paper.config;

import gg.kumite.core.kit.KnockbackProfile;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.paper.menu.MenuSettings;
import gg.kumite.paper.message.MessageBundle;
import gg.kumite.paper.util.BundledResources;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Loads config.yml and the active message file, creating and updating them from the bundled defaults.
 *
 * <p>Performs file I/O: call it off the main thread (except once during startup).
 */
public final class ConfigService {

    /** Languages shipped in the jar. Custom languages use English as their defaults. */
    public static final List<String> BUNDLED_LANGUAGES = List.of("en", "de");
    private static final String FALLBACK_LANGUAGE = "en";

    private final Path dataFolder;
    private final BundledResources resources;
    private final KumiteLogger log;

    public ConfigService(Path dataFolder, BundledResources resources, KumiteLogger log) {
        this.dataFolder = dataFolder;
        this.resources = resources;
        this.log = log;
    }

    /**
     * Loads all configuration files.
     *
     * @throws ConfigException if a file is unreadable, not valid YAML or contains unusable storage settings
     */
    public LoadedConfig load() throws ConfigException {
        List<String> warnings = new ArrayList<>();
        DefaultsHistory history = history();
        YamlConfiguration yaml = YamlFile.load(dataFolder.resolve("config.yml"), "config.yml",
                bundled("config.yml"), KumiteConfig.OPAQUE_PATHS, log);
        KumiteConfig config = KumiteConfig.parse(yaml, dataFolder, warnings);
        MessageBundle messages = loadMessages(config, warnings, history);
        Map<String, KnockbackProfile> knockback = loadKnockback(warnings);
        RankedSettings ranked = RankedSettings.parse(YamlFile.load(dataFolder.resolve("ranked.yml"), "ranked.yml",
                bundled("ranked.yml"), Set.of(), log), warnings);
        MenuSettings menus = MenuConfig.parse(YamlFile.load(dataFolder.resolve("menus.yml"), "menus.yml",
                bundled("menus.yml"), Set.of(), log, history.of("menus.yml")), warnings);
        HotbarSettings hotbar = HotbarSettings.parse(YamlFile.load(dataFolder.resolve("hotbar.yml"), "hotbar.yml",
                bundled("hotbar.yml"), HotbarSettings.STATES, log, history.of("hotbar.yml")), warnings);
        return new LoadedConfig(config, messages, knockback, ranked, menus, hotbar, warnings);
    }

    private Map<String, KnockbackProfile> loadKnockback(List<String> warnings) throws ConfigException {
        YamlConfiguration yaml = YamlFile.load(dataFolder.resolve("knockback.yml"), "knockback.yml",
                bundled("knockback.yml"), Set.of("profiles"), log);
        Map<String, KnockbackProfile> profiles = new LinkedHashMap<>();
        ConfigurationSection section = yaml.getConfigurationSection("profiles");
        if (section != null) {
            for (String id : section.getKeys(false)) {
                String key = id.toLowerCase(Locale.ROOT);
                try {
                    profiles.put(key, new KnockbackProfile(
                            section.getDouble(id + ".horizontal", 1.0),
                            section.getDouble(id + ".vertical", 1.0),
                            section.getDouble(id + ".sprint-bonus", 1.0)));
                } catch (IllegalArgumentException e) {
                    warnings.add("knockback.yml: profile '" + id + "' – " + e.getMessage() + ", skipped");
                }
            }
        }
        if (!profiles.containsKey("default")) {
            warnings.add("knockback.yml: profile 'default' is missing, using vanilla knockback for it");
            profiles.put("default", KnockbackProfile.VANILLA);
        }
        return profiles;
    }

    private MessageBundle loadMessages(KumiteConfig config, List<String> warnings, DefaultsHistory history)
            throws ConfigException {
        Path folder = dataFolder.resolve("messages");
        for (String bundledLanguage : BUNDLED_LANGUAGES) {
            try {
                YamlFile.extractIfMissing(folder.resolve(bundledLanguage + ".yml"), bundled(messageFile(bundledLanguage)));
            } catch (IOException e) {
                throw new ConfigException("Could not create " + messageFile(bundledLanguage) + ": " + e.getMessage(), e);
            }
        }

        String language = config.language();
        if (!BUNDLED_LANGUAGES.contains(language) && Files.notExists(folder.resolve(language + ".yml"))) {
            warnings.add("config.yml: language '" + language + "' has no file " + messageFile(language)
                    + ", using '" + FALLBACK_LANGUAGE + "'");
            language = FALLBACK_LANGUAGE;
        }
        String defaultsFile = messageFile(BUNDLED_LANGUAGES.contains(language) ? language : FALLBACK_LANGUAGE);
        YamlConfiguration yaml = YamlFile.load(folder.resolve(language + ".yml"), messageFile(language),
                bundled(defaultsFile), Set.of(), log, history.of(defaultsFile));
        return MessageBundle.load(yaml, language, config.theme(), warnings);
    }

    private static String messageFile(String language) {
        return "messages/" + language + ".yml";
    }

    /** Earlier default values of the texts and layouts (see {@link DefaultsHistory}); empty if the file is missing. */
    private DefaultsHistory history() {
        try {
            return DefaultsHistory.parse(resources.read("defaults-history.json"));
        } catch (IOException | RuntimeException e) {
            log.warn("defaults-history.json could not be read, unchanged texts are not brought up to date: " + e);
            return DefaultsHistory.empty();
        }
    }

    private String bundled(String path) throws ConfigException {
        try {
            return resources.read(path);
        } catch (IOException e) {
            throw new ConfigException("The plugin jar is damaged: " + e.getMessage(), e);
        }
    }
}
