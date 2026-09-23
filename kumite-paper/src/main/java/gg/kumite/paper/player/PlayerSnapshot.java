package gg.kumite.paper.player;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;

/**
 * Everything about a player that a Kumite activity may change, captured to be restored afterwards.
 */
public record PlayerSnapshot(
        ItemStack[] contents,
        GameMode gameMode,
        Location location,
        double health,
        int foodLevel,
        float saturation,
        int level,
        float exp,
        List<PotionEffect> effects,
        boolean allowFlight,
        boolean flying,
        int fireTicks
) {

    public static PlayerSnapshot capture(Player player) {
        ItemStack[] contents = Arrays.stream(player.getInventory().getContents())
                .map(item -> item == null ? null : item.clone())
                .toArray(ItemStack[]::new);
        return new PlayerSnapshot(contents, player.getGameMode(), player.getLocation(), player.getHealth(),
                player.getFoodLevel(), player.getSaturation(), player.getLevel(), player.getExp(),
                List.copyOf(player.getActivePotionEffects()), player.getAllowFlight(), player.isFlying(),
                player.getFireTicks());
    }

    /**
     * Restores the snapshot.
     *
     * @param teleport whether to move the player back (skipped when the player is quitting)
     */
    public void restore(Player player, boolean teleport) {
        player.closeInventory();
        player.getInventory().setContents(contents);
        player.setItemOnCursor(null);
        player.setGameMode(gameMode);
        AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
        double max = maxHealth == null ? 20.0 : maxHealth.getValue();
        player.setHealth(Math.clamp(health, 0.5, max));
        player.setFoodLevel(foodLevel);
        player.setSaturation(saturation);
        player.setLevel(level);
        player.setExp(exp);
        Collection<PotionEffect> active = player.getActivePotionEffects();
        active.forEach(effect -> player.removePotionEffect(effect.getType()));
        player.addPotionEffects(effects);
        player.setAllowFlight(allowFlight);
        player.setFlying(allowFlight && flying);
        player.setFireTicks(fireTicks);
        player.setFallDistance(0);
        if (teleport) {
            player.teleportAsync(location);
        }
    }
}
