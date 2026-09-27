package gg.kumite.core.kit;

import java.time.Duration;

/**
 * Gameplay rules of a kit.
 *
 * @param build         players may place and break blocks
 * @param hunger        hunger drains
 * @param naturalRegen  health regenerates from saturation
 * @param fallDamage    players take fall damage
 * @param pearlCooldown cooldown between ender pearls ({@link Duration#ZERO} = vanilla)
 * @param maxDuration   the match ends in a draw after this time
 * @param knockback     knockback profile id from knockback.yml
 * @param hitsToWin     hits that win a round when the kit's win condition is {@link WinCondition#HITS} (Boxing)
 * @param soup          mushroom stew heals right away when used (Soup)
 * @param spleef        players may break the arena's snow, which drops nothing (Spleef)
 */
public record KitRules(
        boolean build,
        boolean hunger,
        boolean naturalRegen,
        boolean fallDamage,
        Duration pearlCooldown,
        Duration maxDuration,
        String knockback,
        int hitsToWin,
        boolean soup,
        boolean spleef
) {

    /** Hits that win a Boxing round unless a kit says otherwise. */
    public static final int DEFAULT_HITS_TO_WIN = 100;

    public static final KitRules DEFAULT = new KitRules(false, true, true, true,
            Duration.ofSeconds(15), Duration.ofMinutes(10), "default", DEFAULT_HITS_TO_WIN, false, false);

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
        if (hitsToWin < 1 || hitsToWin > 1000) {
            throw new IllegalArgumentException("hits-to-win must be between 1 and 1000");
        }
    }

    public KitRules withBuild(boolean value) {
        return new KitRules(value, hunger, naturalRegen, fallDamage, pearlCooldown, maxDuration, knockback, hitsToWin, soup, spleef);
    }

    public KitRules withHunger(boolean value) {
        return new KitRules(build, value, naturalRegen, fallDamage, pearlCooldown, maxDuration, knockback, hitsToWin, soup, spleef);
    }

    public KitRules withNaturalRegen(boolean value) {
        return new KitRules(build, hunger, value, fallDamage, pearlCooldown, maxDuration, knockback, hitsToWin, soup, spleef);
    }

    public KitRules withFallDamage(boolean value) {
        return new KitRules(build, hunger, naturalRegen, value, pearlCooldown, maxDuration, knockback, hitsToWin, soup, spleef);
    }

    public KitRules withPearlCooldown(Duration value) {
        return new KitRules(build, hunger, naturalRegen, fallDamage, value, maxDuration, knockback, hitsToWin, soup, spleef);
    }

    public KitRules withMaxDuration(Duration value) {
        return new KitRules(build, hunger, naturalRegen, fallDamage, pearlCooldown, value, knockback, hitsToWin, soup, spleef);
    }

    public KitRules withKnockback(String value) {
        return new KitRules(build, hunger, naturalRegen, fallDamage, pearlCooldown, maxDuration, value, hitsToWin, soup, spleef);
    }

    public KitRules withHitsToWin(int value) {
        return new KitRules(build, hunger, naturalRegen, fallDamage, pearlCooldown, maxDuration, knockback, value, soup, spleef);
    }

    public KitRules withSoup(boolean value) {
        return new KitRules(build, hunger, naturalRegen, fallDamage, pearlCooldown, maxDuration, knockback, hitsToWin, value, spleef);
    }

    public KitRules withSpleef(boolean value) {
        return new KitRules(build, hunger, naturalRegen, fallDamage, pearlCooldown, maxDuration, knockback, hitsToWin, soup, value);
    }
}
