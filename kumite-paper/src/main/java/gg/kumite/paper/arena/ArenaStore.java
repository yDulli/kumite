package gg.kumite.paper.arena;

import gg.kumite.core.arena.ArenaTemplate;
import gg.kumite.core.arena.ArenaTemplateCodec;
import gg.kumite.paper.util.Files2;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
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
 * Arena files: {@code arenas/<id>.yml} (settings) and {@code arenas/<id>.blocks} (template, see
 * {@link ArenaTemplateCodec}). Performs file I/O: call off the main thread.
 */
final class ArenaStore {

    private final Path folder;

    ArenaStore(Path folder) {
        this.folder = folder;
    }

    /** An arena read from disk before its palette is resolved (which needs the main thread). */
    record RawArena(ArenaDefinition definition, ArenaTemplate template, long fileSize) {
    }

    List<RawArena> loadAll(List<String> warnings) throws IOException {
        Files.createDirectories(folder);
        List<RawArena> arenas = new ArrayList<>();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*.yml")) {
            for (Path file : files) {
                String fileName = file.getFileName().toString();
                String id = fileName.substring(0, fileName.length() - 4).toLowerCase(Locale.ROOT);
                if (!ArenaDefinition.isValidId(id)) {
                    warnings.add("arenas/" + fileName + ": invalid arena id (use a-z, 0-9, - and _), skipped");
                    continue;
                }
                try {
                    YamlConfiguration yaml = new YamlConfiguration();
                    yaml.loadFromString(Files.readString(file, StandardCharsets.UTF_8));
                    ArenaDefinition definition = ArenaYaml.read(yaml, id, warnings);
                    Path blocks = folder.resolve(id + ".blocks");
                    try (InputStream in = Files.newInputStream(blocks)) {
                        arenas.add(new RawArena(definition, ArenaTemplateCodec.read(in), Files.size(blocks)));
                    }
                } catch (InvalidConfigurationException | IllegalArgumentException | IOException e) {
                    warnings.add("arenas/" + id + " could not be loaded, skipped: "
                            + String.valueOf(e.getMessage()).lines().findFirst().orElse(""));
                }
            }
        }
        return arenas;
    }

    /** Writes both files and returns the size of the block file in bytes. */
    long save(ArenaDefinition definition, ArenaTemplate template) throws IOException {
        Files.createDirectories(folder);
        ByteArrayOutputStream blocks = new ByteArrayOutputStream();
        ArenaTemplateCodec.write(template, blocks);
        byte[] bytes = blocks.toByteArray();
        Files2.writeAtomically(folder.resolve(definition.id() + ".blocks"), bytes);
        saveDefinition(definition);
        return bytes.length;
    }

    void saveDefinition(ArenaDefinition definition) throws IOException {
        Files.createDirectories(folder);
        Files2.writeAtomically(folder.resolve(definition.id() + ".yml"),
                ArenaYaml.write(definition).getBytes(StandardCharsets.UTF_8));
    }

    void delete(String id) throws IOException {
        Files.deleteIfExists(folder.resolve(id + ".yml"));
        Files.deleteIfExists(folder.resolve(id + ".blocks"));
    }
}
