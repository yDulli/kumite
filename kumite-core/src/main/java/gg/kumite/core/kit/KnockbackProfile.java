package gg.kumite.core.kit;

/**
 * Multipliers applied to vanilla knockback.
 *
 * @param horizontal  horizontal knockback multiplier
 * @param vertical    vertical knockback multiplier
 * @param sprintBonus multiplier for the extra knockback of sprint hits
 */
public record KnockbackProfile(double horizontal, double vertical, double sprintBonus) {

    public static final KnockbackProfile VANILLA = new KnockbackProfile(1.0, 1.0, 1.0);

    public KnockbackProfile {
        check("horizontal", horizontal);
        check("vertical", vertical);
        check("sprint-bonus", sprintBonus);
    }

    private static void check(String name, double value) {
        if (!Double.isFinite(value) || value < 0 || value > 5) {
            throw new IllegalArgumentException(name + " must be between 0 and 5, got " + value);
        }
    }
}
