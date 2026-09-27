package gg.kumite.paper.config;

import gg.kumite.core.config.YamlMerger;
import gg.kumite.core.config.YamlMerger.MergeResult;
import gg.kumite.core.config.YamlUpgrader;
import gg.kumite.core.log.DebugCategory;
import gg.kumite.core.log.KumiteLogger;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Loads a YAML file from the plugin folder. Creates it from the bundled default if it does not exist, adds options
 * that are new in the bundled default (see {@link YamlMerger}) and – with a history – brings values the user never
 * changed up to date (see {@link YamlUpgrader}), without touching anything else.
 */
final class YamlFile {

    private static final Pattern POSITION = Pattern.compile("line (\\d+), column (\\d+)");

    private YamlFile() {
    }

    /**
     * Loads, creates or updates the file.
     *
     * @param file        file in the plugin folder
     * @param displayName name used in log output, e.g. {@code messages/de.yml}
     * @param defaults    bundled default content
     * @param opaquePaths user-owned sections whose entries are never re-added
     * @throws ConfigException if the file cannot be read or is not valid YAML
     */
    static YamlConfiguration load(Path file, String displayName, String defaults, Set<String> opaquePaths,
                                  KumiteLogger log) throws ConfigException {
        return load(file, displayName, defaults, opaquePaths, log, Map.of());
    }

    /**
     * Like {@link #load(Path, String, String, Set, KumiteLogger)}, and replaces values that are still an earlier
     * default with the current one.
     *
     * @param history by dotted path: earlier default values (see {@link DefaultsHistory})
     */
    static YamlConfiguration load(Path file, String displayName, String defaults, Set<String> opaquePaths,
                                  KumiteLogger log, Map<String, Set<String>> history) throws ConfigException {
        try {
            if (Files.notExists(file)) {
                Files.createDirectories(file.toAbsolutePath().getParent());
                write(file, defaults);
                log.debug(DebugCategory.CONFIG, () -> "Created " + displayName);
                return parse(defaults, displayName);
            }
            String text = Files.readString(file, StandardCharsets.UTF_8);
            YamlConfiguration current = parse(text, displayName);

            MergeResult merge = YamlMerger.merge(text, defaults, opaquePaths);
            merge.warnings().forEach(warning -> log.warn(displayName + ": " + warning));
            String merged = text;
            YamlConfiguration result = current;
            if (merge.changed()) {
                try {
                    result = parse(merge.yaml(), displayName);
                    merged = merge.yaml();
                    write(file, merged);
                    List<String> added = merge.addedPaths();
                    log.info(displayName + ": added " + added.size() + " new option(s): " + String.join(", ", added));
                } catch (ConfigException e) {
                    log.warn(displayName + ": new options could not be added automatically (" + e.getMessage()
                            + "). Add them by hand: " + String.join(", ", merge.addedPaths()));
                }
            }
            YamlUpgrader.Result upgrade = YamlUpgrader.upgrade(merged, defaults, history, opaquePaths);
            if (!upgrade.changed()) {
                return result;
            }
            try {
                YamlConfiguration upgraded = parse(upgrade.yaml(), displayName);
                write(file, upgrade.yaml());
                log.info(displayName + ": brought " + upgrade.upgradedPaths().size() + " unchanged default(s) up to date: "
                        + String.join(", ", upgrade.upgradedPaths()));
                return upgraded;
            } catch (ConfigException e) {
                log.warn(displayName + ": unchanged defaults could not be brought up to date (" + e.getMessage() + ")");
                return result;
            }
        } catch (IOException e) {
            throw new ConfigException("Could not read " + displayName + ": " + e.getMessage(), e);
        }
    }

    /** Writes a bundled default if the file does not exist yet. */
    static void extractIfMissing(Path file, String defaults) throws IOException {
        if (Files.notExists(file)) {
            Files.createDirectories(file.toAbsolutePath().getParent());
            write(file, defaults);
        }
    }

    static YamlConfiguration parse(String text, String displayName) throws ConfigException {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.loadFromString(text);
        } catch (InvalidConfigurationException e) {
            throw new ConfigException(displayName + " is not valid YAML: " + describe(e), e);
        }
        return yaml;
    }

    /** Condenses SnakeYAML's multi-line error into "problem (line X, column Y)". */
    static String describe(InvalidConfigurationException error) {
        String message = error.getCause() != null && error.getCause().getMessage() != null
                ? error.getCause().getMessage()
                : String.valueOf(error.getMessage());
        String problem = null;
        String position = null;
        for (String line : message.split("\\R")) {
            Matcher matcher = POSITION.matcher(line);
            if (matcher.find()) {
                position = "line " + matcher.group(1) + ", column " + matcher.group(2);
            } else if (!line.isBlank() && !Character.isWhitespace(line.charAt(0))) {
                problem = line.strip();
            }
        }
        if (problem == null) {
            return message.strip();
        }
        return position == null ? problem : problem + " (" + position + ")";
    }

    private static void write(Path file, String text) throws IOException {
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temp, text, StandardCharsets.UTF_8);
        try {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
