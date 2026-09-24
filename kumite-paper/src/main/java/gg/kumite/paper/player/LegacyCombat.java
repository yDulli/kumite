package gg.kumite.paper.player;

import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;

/**
 * The 1.8 feel of the {@code legacy-combat} kit rule: no attack cooldown. Done with a transient attribute modifier,
 * so it is never saved with the player and can't stick after a crash. (Sweep attacks are cancelled by the match
 * listener.)
 */
public final class LegacyCombat {

    private static final NamespacedKey KEY = new NamespacedKey("kumite", "legacy_combat");
    /** Vanilla attack speed is 4; the attribute maximum is 1024 – full damage on every click. */
    private static final double BONUS = 1020.0;

    private LegacyCombat() {
    }

    public static void enable(Player player) {
        AttributeInstance attackSpeed = player.getAttribute(Attribute.ATTACK_SPEED);
        if (attackSpeed != null && attackSpeed.getModifier(KEY) == null) {
            attackSpeed.addTransientModifier(new AttributeModifier(KEY, BONUS, AttributeModifier.Operation.ADD_NUMBER));
        }
    }

    public static void disable(Player player) {
        AttributeInstance attackSpeed = player.getAttribute(Attribute.ATTACK_SPEED);
        if (attackSpeed != null && attackSpeed.getModifier(KEY) != null) {
            attackSpeed.removeModifier(KEY);
        }
    }
}
