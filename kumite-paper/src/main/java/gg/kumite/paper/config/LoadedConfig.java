package gg.kumite.paper.config;

import gg.kumite.paper.message.MessageBundle;
import java.util.List;

/**
 * Result of loading all configuration files. Built off the main thread, applied on it.
 *
 * @param config   parsed config.yml
 * @param messages parsed message file of the active language
 * @param warnings invalid values that were replaced by defaults
 */
public record LoadedConfig(KumiteConfig config, MessageBundle messages, List<String> warnings) {

    public LoadedConfig {
        warnings = List.copyOf(warnings);
    }
}
