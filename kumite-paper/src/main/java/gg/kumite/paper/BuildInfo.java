package gg.kumite.paper;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/**
 * Build metadata written into the jar by Gradle.
 *
 * @param version  plugin version
 * @param commit   short git commit, or {@code unknown}
 * @param paperApi Paper API version the plugin was compiled against
 */
public record BuildInfo(String version, String commit, String paperApi) {

    static BuildInfo load(ClassLoader loader) {
        Properties properties = new Properties();
        try (InputStream in = loader.getResourceAsStream("kumite-build.properties")) {
            if (in != null) {
                properties.load(in);
            }
        } catch (IOException ignored) {
            // Fall through to "unknown" values; build info is purely informational.
        }
        return new BuildInfo(
                properties.getProperty("version", "unknown"),
                properties.getProperty("commit", "unknown"),
                properties.getProperty("paperApi", "unknown"));
    }
}
