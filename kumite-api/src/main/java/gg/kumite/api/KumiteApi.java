package gg.kumite.api;

/**
 * Entry point of the Kumite API.
 *
 * <p>Obtain the instance through Bukkit's services manager once Kumite is enabled:
 * <pre>{@code
 * KumiteApi kumite = Bukkit.getServicesManager().load(KumiteApi.class);
 * }</pre>
 * Declare {@code depend: [Kumite]} or {@code softdepend: [Kumite]} in your plugin.yml.
 */
public interface KumiteApi {

    /**
     * Returns the version of the running Kumite plugin.
     *
     * @return the version, e.g. {@code 1.0.0}
     */
    String version();
}
