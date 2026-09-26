package gg.kumite.paper.menu;

import gg.kumite.paper.message.SoundSpec;
import java.util.List;
import net.kyori.adventure.sound.Sound;
import org.bukkit.configuration.ConfigurationSection;

/**
 * The sounds of menu clicks (menus.yml → {@code sounds}). {@code null} plays nothing.
 */
public record MenuSounds(Sound click, Sound navigate, Sound success, Sound error, Sound toggleOn, Sound toggleOff) {

    public static final MenuSounds DEFAULT = new MenuSounds(
            SoundSpec.parse("ui.button.click:0.35:1.8"),
            SoundSpec.parse("item.book.page_turn:1:1.1"),
            SoundSpec.parse("entity.experience_orb.pickup:0.5:1.3"),
            SoundSpec.parse("entity.villager.no:0.6:1.0"),
            SoundSpec.parse("block.note_block.pling:0.6:1.7"),
            SoundSpec.parse("block.note_block.pling:0.6:0.9"));

    /** What a click did, which decides its sound. */
    public enum Feedback {
        CLICK, NAVIGATE, SUCCESS, ERROR, TOGGLE_ON, TOGGLE_OFF
    }

    public Sound sound(Feedback feedback) {
        return switch (feedback) {
            case CLICK -> click;
            case NAVIGATE -> navigate;
            case SUCCESS -> success;
            case ERROR -> error;
            case TOGGLE_ON -> toggleOn;
            case TOGGLE_OFF -> toggleOff;
        };
    }

    /** Reads the {@code sounds} section; missing or broken entries keep their default ("" = silent). */
    public static MenuSounds parse(ConfigurationSection section, List<String> warnings) {
        if (section == null) {
            return DEFAULT;
        }
        return new MenuSounds(
                read(section, "click", DEFAULT.click, warnings),
                read(section, "navigate", DEFAULT.navigate, warnings),
                read(section, "success", DEFAULT.success, warnings),
                read(section, "error", DEFAULT.error, warnings),
                read(section, "toggle-on", DEFAULT.toggleOn, warnings),
                read(section, "toggle-off", DEFAULT.toggleOff, warnings));
    }

    private static Sound read(ConfigurationSection section, String key, Sound fallback, List<String> warnings) {
        if (!section.isSet(key)) {
            return fallback;
        }
        String spec = section.getString(key, "").strip();
        if (spec.isEmpty()) {
            return null;
        }
        try {
            return SoundSpec.parse(spec);
        } catch (IllegalArgumentException e) {
            warnings.add("menus.yml: sounds." + key + " – " + e.getMessage() + ", using the default");
            return fallback;
        }
    }
}
