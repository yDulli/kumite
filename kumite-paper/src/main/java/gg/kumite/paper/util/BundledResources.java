package gg.kumite.paper.util;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Reads text resources bundled in the plugin jar (default configs, message files, migrations).
 */
public final class BundledResources {

    private final ClassLoader loader;

    public BundledResources(ClassLoader loader) {
        this.loader = loader;
    }

    /**
     * Reads a bundled resource as UTF-8 text.
     *
     * @throws FileNotFoundException if the resource does not exist
     */
    public String read(String path) throws IOException {
        try (InputStream in = loader.getResourceAsStream(path)) {
            if (in == null) {
                throw new FileNotFoundException("Bundled resource not found: " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
