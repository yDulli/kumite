package gg.kumite.paper;

import gg.kumite.paper.config.ConfigException;
import java.sql.SQLException;
import java.util.logging.Level;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Plugin entry point. Only delegates to {@link KumiteRuntime}, which owns every service.
 */
public final class KumitePlugin extends JavaPlugin {

    private KumiteRuntime runtime;

    @Override
    public void onEnable() {
        try {
            runtime = KumiteRuntime.start(this);
        } catch (StartupException e) {
            getLogger().severe("Kumite could not start: " + e.getMessage());
            if (e.getCause() != null && !(e.getCause() instanceof SQLException)
                    && !(e.getCause() instanceof ConfigException)) {
                getLogger().log(Level.SEVERE, "Cause", e.getCause());
            }
            getServer().getPluginManager().disablePlugin(this);
        } catch (RuntimeException e) {
            getLogger().log(Level.SEVERE, "Kumite could not start because of an unexpected error", e);
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    @Override
    public void onDisable() {
        if (runtime != null) {
            runtime.shutdown();
            runtime = null;
        }
    }
}
