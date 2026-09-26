package gg.kumite.core.bot;

/**
 * How well a practice bot fights.
 *
 * @param id             name in config.yml and commands, e.g. {@code hard}
 * @param reach          attack range in blocks
 * @param charge         how far its weapon must be charged before it hits (0.1–1, attack cooldown of 1.9+):
 *                       1 = only full hits like a good player, lower = earlier and weaker hits
 * @param accuracy       share of attacks that hit (0–1)
 * @param speed          walking speed in blocks per tick (a sprinting player makes ~0.28)
 * @param strafe         sideways speed while fighting in blocks per tick (0 = walks straight at you)
 * @param healAt         heals (potion or golden apple, if the kit has them) below this share of its health; 0 = never
 * @param jumpReset      jumps when hit, like good players do, to take less knockback
 * @param damage         multiplier for the damage of its hits
 */
public record BotDifficulty(String id, double reach, double charge, double accuracy, double speed, double strafe,
                            double healAt, boolean jumpReset, double damage) {

    public BotDifficulty {
        if (reach <= 0 || speed <= 0 || damage < 0) {
            throw new IllegalArgumentException("reach and speed must be positive");
        }
        charge = Math.clamp(charge, 0.1, 1);
        accuracy = Math.clamp(accuracy, 0, 1);
        healAt = Math.clamp(healAt, 0, 1);
        strafe = Math.max(0, strafe);
    }
}
