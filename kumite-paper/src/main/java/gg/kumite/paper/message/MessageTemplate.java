package gg.kumite.paper.message;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.key.InvalidKeyException;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Unparsed parts of one message. Empty strings mean "not sent".
 *
 * @param chat      MiniMessage text for the chat
 * @param actionbar MiniMessage text for the action bar
 * @param title     MiniMessage text for the title
 * @param subtitle  MiniMessage text for the subtitle
 * @param sound     sound to play, or {@code null}
 */
record MessageTemplate(String chat, String actionbar, String title, String subtitle, Sound sound) {

    static final MessageTemplate EMPTY = new MessageTemplate("", "", "", "", null);

    boolean hasTitle() {
        return !title.isEmpty() || !subtitle.isEmpty();
    }

    /**
     * Reads a message: either a plain text/list (chat only) or a section with chat/actionbar/title/subtitle/sound.
     */
    static MessageTemplate read(ConfigurationSection yaml, String path, List<String> warnings, String fileName) {
        if (!yaml.isSet(path)) {
            warnings.add(fileName + ": message '" + path + "' is missing");
            return EMPTY;
        }
        if (!yaml.isConfigurationSection(path)) {
            return new MessageTemplate(text(yaml, path), "", "", "", null);
        }
        ConfigurationSection section = yaml.getConfigurationSection(path);
        Sound sound = null;
        String soundSpec = section.getString("sound", "").strip();
        if (!soundSpec.isEmpty()) {
            try {
                sound = parseSound(soundSpec);
            } catch (IllegalArgumentException e) {
                warnings.add(fileName + ": " + path + ".sound – " + e.getMessage());
            }
        }
        return new MessageTemplate(text(section, "chat"), text(section, "actionbar"), text(section, "title"),
                text(section, "subtitle"), sound);
    }

    private static String text(ConfigurationSection section, String key) {
        if (section.isList(key)) {
            return String.join("\n", section.getStringList(key));
        }
        return section.getString(key, "");
    }

    /**
     * Parses {@code key[:volume[:pitch]]}, e.g. {@code block.note_block.pling:0.7:1.6}. The key may carry a
     * namespace ({@code minecraft:ui.button.click}).
     */
    static Sound parseSound(String spec) {
        String[] parts = spec.split(":");
        int numbers = 0;
        for (int i = parts.length - 1; i > 0 && numbers < 2 && isNumber(parts[i]); i--) {
            numbers++;
        }
        int keyParts = parts.length - numbers;
        String key = String.join(":", Arrays.copyOf(parts, keyParts)).toLowerCase(Locale.ROOT);
        float volume = numbers >= 1 ? Float.parseFloat(parts[keyParts]) : 1.0f;
        float pitch = numbers == 2 ? Float.parseFloat(parts[keyParts + 1]) : 1.0f;
        if (volume < 0 || pitch < 0.5f || pitch > 2.0f) {
            throw new IllegalArgumentException("volume must be >= 0 and pitch between 0.5 and 2 in '" + spec + "'");
        }
        try {
            return Sound.sound(Key.key(key), Sound.Source.MASTER, volume, pitch);
        } catch (InvalidKeyException e) {
            throw new IllegalArgumentException("'" + key + "' is not a valid sound key", e);
        }
    }

    private static boolean isNumber(String text) {
        try {
            Float.parseFloat(text);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
