package gg.kumite.core.kit;

import java.time.Duration;

/**
 * Gameplay rules of a kit.
 *
 * @param build         players may place and break blocks
 * @param hunger        hunger drains
 * @param naturalRegen  health regenerates from saturation
 * @param fallDamage    players take fall damage
 * @param legacyCombat  1.8 feel: no attack cooldown, no sweep attacks
 * @param pearlCooldown cooldown between ender pearls ({@link Duration#ZERO} = vanilla)
 * @param maxDuration   the match ends in a draw after this time
 * @param knockback     knockback profile id from knockback.yml
 */
public record KitRules(
        boolean build,
        boolean hunger,
        boolean naturalRegen,
        boolean fallDamage,
        boolean legacyCombat,
        Duration pearlCooldown,
        Duration maxDuration,
        String knockback
) {

    public static final KitRules DEFAULT = new KitRules(false, true, true, true, true,
            Duration.ofSeconds(15), Duration.ofMinutes(10), "default");

    public KitRules {
        if (pearlCooldown.isNegative()) {
            throw new IllegalArgumentException("pearl-cooldown must not be negative");
        }
        if (maxDuration.isNegative() || maxDuration.isZero()) {
            throw new IllegalArgumentException("max-duration must be positive");
        }
        if (knockback.isBlank()) {
            throw new IllegalArgumentException("knockback profile must not be empty");
        }
    }
}
