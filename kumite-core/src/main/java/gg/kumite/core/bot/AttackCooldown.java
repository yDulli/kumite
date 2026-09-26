package gg.kumite.core.bot;

/**
 * The attack cooldown of Minecraft 1.9+, the same way the server computes it for players: a weapon charges up over
 * {@code 20 / attackSpeed} ticks, and a hit before that does less damage.
 */
public final class AttackCooldown {

    private AttackCooldown() {
    }

    /** Ticks until a weapon with this attack speed (attacks per second) is fully charged. */
    public static double ticks(double attackSpeed) {
        return 20 / attackSpeed;
    }

    /** How charged the weapon is (0–1), {@code ticksSinceSwing} after the last swing. */
    public static double charge(int ticksSinceSwing, double attackSpeed) {
        return Math.clamp((ticksSinceSwing + 0.5) / ticks(attackSpeed), 0, 1);
    }

    /**
     * Damage of a hit at that charge: the base damage scales with {@code 0.2 + 0.8 × charge²}, the enchantment bonus
     * (Sharpness) with the charge.
     */
    public static double damage(double base, double bonus, double charge) {
        return base * (0.2 + charge * charge * 0.8) + bonus * charge;
    }
}
