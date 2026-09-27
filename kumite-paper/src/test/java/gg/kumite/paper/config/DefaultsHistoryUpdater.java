package gg.kumite.paper.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import gg.kumite.core.config.YamlUpgrader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Adds the current bundled texts, menu layouts and hotbar to {@code defaults-history.json} (run
 * {@code ./gradlew :kumite-paper:updateDefaultsHistory} after changing one of them).
 *
 * <p>Arguments: the history file, the resources folder, then optionally more versions as {@code file=path} (e.g. older
 * versions from git: {@code messages/en.yml=/tmp/en-v3.yml}).
 */
public final class DefaultsHistoryUpdater {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private DefaultsHistoryUpdater() {
    }

    public static void main(String[] args) throws IOException {
        Path historyFile = Path.of(args[0]);
        Path resources = Path.of(args[1]);
        Map<String, Map<String, Set<String>>> history = new TreeMap<>();
        if (Files.exists(historyFile)) {
            Map<String, Map<String, Set<String>>> read = new Gson().fromJson(
                    Files.readString(historyFile, StandardCharsets.UTF_8),
                    new TypeToken<Map<String, Map<String, Set<String>>>>() { }.getType());
            if (read != null) {
                read.forEach((file, paths) -> {
                    Map<String, Set<String>> sorted = new TreeMap<>();
                    paths.forEach((path, values) -> sorted.put(path, new TreeSet<>(values)));
                    history.put(file, sorted);
                });
            }
        }
        List<String[]> inputs = new ArrayList<>();
        for (String file : new TreeSet<>(DefaultsHistory.FILES)) {
            inputs.add(new String[] {file, resources.resolve(file).toString()});
        }
        for (int i = 2; i < args.length; i++) {
            inputs.add(args[i].split("=", 2));
        }
        int added = 0;
        for (String[] input : inputs) {
            String text = Files.readString(Path.of(input[1]), StandardCharsets.UTF_8);
            Map<String, Set<String>> paths = history.computeIfAbsent(input[0], file -> new TreeMap<>());
            for (Map.Entry<String, String> value : YamlUpgrader.values(text, DefaultsHistory.opaquePaths(input[0])).entrySet()) {
                if (paths.computeIfAbsent(value.getKey(), path -> new TreeSet<>()).add(value.getValue())) {
                    added++;
                }
            }
        }
        Files.writeString(historyFile, GSON.toJson(history) + "\n", StandardCharsets.UTF_8);
        System.out.println("defaults-history.json: " + added + " new value(s)");
    }
}
