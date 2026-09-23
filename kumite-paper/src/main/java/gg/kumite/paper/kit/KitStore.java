package gg.kumite.paper.kit;

import gg.kumite.core.kit.Kit;
import gg.kumite.paper.util.Files2;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Kit files: {@code kits/<id>.yml} (settings) and {@code kits/<id>.items} (items, Paper's versioned item format,
 * upgraded automatically on newer Minecraft versions). Performs file I/O: call off the main thread.
 */
final class KitStore {

    private final Path folder;

    KitStore(Path folder) {
        this.folder = folder;
    }

    /** A kit file as read from disk, before its items are deserialized (which needs the server). */
    record RawKit(Kit kit, byte[] items) {
    }

    List<RawKit> loadAll(List<String> warnings) throws IOException {
        Files.createDirectories(folder);
        List<RawKit> kits = new ArrayList<>();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*.yml")) {
            for (Path file : files) {
                String fileName = file.getFileName().toString();
                String id = fileName.substring(0, fileName.length() - 4).toLowerCase(Locale.ROOT);
                if (!Kit.isValidId(id)) {
                    warnings.add("kits/" + fileName + ": invalid kit id (use a-z, 0-9, - and _), skipped");
                    continue;
                }
                YamlConfiguration yaml = new YamlConfiguration();
                try {
                    yaml.loadFromString(Files.readString(file, StandardCharsets.UTF_8));
                } catch (InvalidConfigurationException e) {
                    warnings.add("kits/" + fileName + " is not valid YAML, skipped: " + e.getMessage().lines().findFirst().orElse(""));
                    continue;
                }
                Kit kit = KitYaml.read(yaml, id, warnings);
                Path items = folder.resolve(id + ".items");
                if (Files.notExists(items)) {
                    warnings.add("kits/" + id + ".items is missing, the kit has no items");
                    kits.add(new RawKit(kit, null));
                } else {
                    kits.add(new RawKit(kit, Files.readAllBytes(items)));
                }
            }
        }
        return kits;
    }

    void save(LoadedKit kit) throws IOException {
        Files.createDirectories(folder);
        Files2.writeAtomically(folder.resolve(kit.id() + ".items"), kit.bytes());
        saveSettings(kit.kit());
    }

    void saveSettings(Kit kit) throws IOException {
        Files.createDirectories(folder);
        Files2.writeAtomically(folder.resolve(kit.id() + ".yml"), KitYaml.write(kit).getBytes(StandardCharsets.UTF_8));
    }

    void delete(String id) throws IOException {
        Files.deleteIfExists(folder.resolve(id + ".yml"));
        Files.deleteIfExists(folder.resolve(id + ".items"));
    }
}
