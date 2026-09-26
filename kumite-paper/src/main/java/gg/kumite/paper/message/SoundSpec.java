package gg.kumite.paper.message;

import net.kyori.adventure.sound.Sound;

/**
 * Sounds written as {@code key[:volume[:pitch]]}, the same format as in the message files.
 */
public final class SoundSpec {

    private SoundSpec() {
    }

    /**
     * Parses e.g. {@code block.note_block.pling:0.7:1.6}.
     *
     * @throws IllegalArgumentException if the key, volume or pitch is invalid
     */
    public static Sound parse(String spec) {
        return MessageTemplate.parseSound(spec);
    }
}
