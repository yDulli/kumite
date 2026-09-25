package gg.kumite.paper.config;

import gg.kumite.core.kit.KnockbackProfile;
import gg.kumite.paper.menu.MenuLayout;
import gg.kumite.paper.message.MessageBundle;
import java.util.List;
import java.util.Map;

/**
 * Result of loading all configuration files. Built off the main thread, applied on it.
 *
 * @param config    parsed config.yml
 * @param messages  parsed message file of the active language
 * @param knockback knockback profiles from knockback.yml, always containing {@code default}
 * @param ranked    ranked.yml
 * @param menus     menus.yml
 * @param hotbar    hotbar.yml
 * @param warnings  invalid values that were replaced by defaults
 */
public record LoadedConfig(KumiteConfig config, MessageBundle messages, Map<String, KnockbackProfile> knockback,
                           RankedSettings ranked, Map<String, MenuLayout> menus, HotbarSettings hotbar,
                           List<String> warnings) {

    public LoadedConfig {
        knockback = Map.copyOf(knockback);
        warnings = List.copyOf(warnings);
    }
}
