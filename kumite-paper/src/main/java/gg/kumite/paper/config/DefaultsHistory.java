package gg.kumite.paper.config;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.util.Map;
import java.util.Set;

/**
 * Every value the bundled texts, menu layouts and hotbar had in earlier versions ({@code defaults-history.json}): what
 * {@link gg.kumite.core.config.YamlUpgrader} recognizes as "the user never changed this". Kept up to date with
 * {@code ./gradlew :kumite-paper:updateDefaultsHistory}; a test fails when a current default is missing.
 */
public final class DefaultsHistory {

    /** Files whose unchanged values are brought up to date (config.yml and the others hold settings, not texts). */
    public static final Set<String> FILES = Set.of("messages/en.yml", "messages/de.yml", "menus.yml", "hotbar.yml");

    /** Sections compared as a whole, by file. */
    public static Set<String> opaquePaths(String file) {
        return file.equals("hotbar.yml") ? HotbarSettings.STATES : Set.of();
    }

    private static final Gson GSON = new Gson();

    private final Map<String, Map<String, Set<String>>> byFile;

    private DefaultsHistory(Map<String, Map<String, Set<String>>> byFile) {
        this.byFile = byFile;
    }

    public static DefaultsHistory parse(String json) {
        Map<String, Map<String, Set<String>>> parsed = GSON.fromJson(json,
                new TypeToken<Map<String, Map<String, Set<String>>>>() { }.getType());
        return new DefaultsHistory(parsed == null ? Map.of() : parsed);
    }

    public static DefaultsHistory empty() {
        return new DefaultsHistory(Map.of());
    }

    /** By dotted path: the earlier default values of one file (empty for files without a history). */
    public Map<String, Set<String>> of(String file) {
        return byFile.getOrDefault(file, Map.of());
    }
}
