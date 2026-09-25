package gg.kumite.paper.lobby;

import gg.kumite.paper.Permissions;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/**
 * The lobby: hotbar items do their thing and can't be moved or dropped; with {@code lobby.protect} players there
 * take no damage, don't get hungry, can't change blocks and are brought back when they fall. Admins
 * ({@code kumite.admin}) in creative mode are free to build.
 */
public final class LobbyListener implements Listener {

    /** Ignore repeated hotbar clicks within this time (interact events can fire twice for one click). */
    private static final long CLICK_COOLDOWN_MILLIS = 250;

    private final LobbyService lobby;
    private final HotbarService hotbar;
    private final Map<UUID, Long> lastUse = new HashMap<>();

    public LobbyListener(LobbyService lobby, HotbarService hotbar) {
        this.lobby = lobby;
        this.hotbar = hotbar;
    }

    private static boolean isBuilder(Player player) {
        return player.getGameMode() == GameMode.CREATIVE && player.hasPermission(Permissions.ADMIN);
    }

    private boolean isProtected(Player player) {
        return lobby.settings().protect() && lobby.isInLobby(player) && !isBuilder(player);
    }

    // ─── Hotbar items ─────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.LOW)
    public void onUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() == Action.PHYSICAL) {
            return;
        }
        ItemStack item = event.getItem();
        if (!HotbarService.isHotbarItem(item)) {
            return;
        }
        event.setCancelled(true);
        Player player = event.getPlayer();
        long now = System.currentTimeMillis();
        Long last = lastUse.put(player.getUniqueId(), now);
        if (last == null || now - last >= CLICK_COOLDOWN_MILLIS) {
            hotbar.use(player, item);
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || isBuilder(player)) {
            return;
        }
        boolean hotbarItem = HotbarService.isHotbarItem(event.getCurrentItem()) || HotbarService.isHotbarItem(event.getCursor());
        if (event.getHotbarButton() >= 0) {
            hotbarItem |= HotbarService.isHotbarItem(player.getInventory().getItem(event.getHotbarButton()));
        }
        if (hotbarItem || isProtected(player) && event.getClickedInventory() == player.getInventory()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onDrag(InventoryDragEvent event) {
        if (event.getWhoClicked() instanceof Player player && !isBuilder(player)
                && HotbarService.isHotbarItem(event.getOldCursor())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onDrop(PlayerDropItemEvent event) {
        Player player = event.getPlayer();
        if (!isBuilder(player) && (HotbarService.isHotbarItem(event.getItemDrop().getItemStack()) || isProtected(player))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onSwap(PlayerSwapHandItemsEvent event) {
        if (!isBuilder(event.getPlayer()) && (HotbarService.isHotbarItem(event.getMainHandItem())
                || HotbarService.isHotbarItem(event.getOffHandItem()))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent event) {
        event.getDrops().removeIf(HotbarService::isHotbarItem);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        lastUse.remove(event.getPlayer().getUniqueId());
    }

    // ─── Protection ───────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player && lobby.settings().protect() && lobby.isInLobby(player)) {
            event.setCancelled(true);
            if (event.getCause() == EntityDamageEvent.DamageCause.VOID) {
                lobby.rescue(player);
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHunger(FoodLevelChangeEvent event) {
        if (event.getEntity() instanceof Player player && lobby.settings().protect() && lobby.isInLobby(player)
                && event.getFoodLevel() < player.getFoodLevel()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (isProtected(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (isProtected(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    /** Falling below {@code lobby.void-y}: the move itself ends in the lobby (no separate teleport racing it). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (event.getTo().getY() < lobby.settings().voidY() && event.getFrom().getY() >= lobby.settings().voidY()
                && lobby.isInLobby(event.getPlayer())) {
            event.getPlayer().setFallDistance(0);
            event.setTo(lobby.location());
        }
    }
}
