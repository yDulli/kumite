package gg.kumite.paper.lobby;

import gg.kumite.paper.Permissions;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.event.weather.ThunderChangeEvent;
import org.bukkit.event.weather.WeatherChangeEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

/**
 * The lobby: hotbar items do their thing and can't be moved or dropped; with {@code lobby.protect} players there
 * take no damage, don't get hungry, can't change blocks and are brought back when they fall. Admins
 * ({@code kumite.admin}) in creative mode are free to build.
 */
public final class LobbyListener implements Listener {

    private static final Sound DOUBLE_JUMP = Sound.sound(Key.key("entity.bat.takeoff"), Sound.Source.PLAYER, 0.4f, 1.4f);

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

    /** Doors, chests, buttons, farmland: no using blocks in the lobby (items in hand still work). */
    @EventHandler(priority = EventPriority.NORMAL)
    public void onBlockUse(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (block == null || !isProtected(event.getPlayer())) {
            return;
        }
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            event.setUseInteractedBlock(Event.Result.DENY);
        } else if (event.getAction() == Action.PHYSICAL
                && (block.getType() == Material.FARMLAND || block.getType() == Material.TURTLE_EGG)) {
            event.setCancelled(true);
        }
    }

    /** Item frames, armor stands and paintings stay as they are. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityUse(PlayerInteractEntityEvent event) {
        if (isDecoration(event.getRightClicked()) && isProtected(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onArmorStand(PlayerArmorStandManipulateEvent event) {
        if (isProtected(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakByEntityEvent event) {
        if (event.getRemover() instanceof Player player && isProtected(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDecorationDamage(EntityDamageByEntityEvent event) {
        if (isDecoration(event.getEntity()) && event.getDamager() instanceof Player player && isProtected(player)) {
            event.setCancelled(true);
        }
    }

    private static boolean isDecoration(Entity entity) {
        return entity instanceof Hanging || entity instanceof ArmorStand;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player && isProtected(player)) {
            event.setCancelled(true);
        }
    }

    /** No mobs in the lobby world (lobby.no-mobs), whatever spawns them naturally. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        if (!lobby.settings().noMobs() || !(event.getEntity() instanceof Monster)) {
            return;
        }
        if (event.getLocation().getWorld() == lobby.location().getWorld()
                && event.getSpawnReason() != CreatureSpawnEvent.SpawnReason.CUSTOM
                && event.getSpawnReason() != CreatureSpawnEvent.SpawnReason.COMMAND) {
            event.setCancelled(true);
        }
    }

    /** lobby.clear-weather: no rain or thunder in the lobby world, whatever starts it. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onWeather(WeatherChangeEvent event) {
        if (event.toWeatherState() && lobby.settings().clearWeather() && event.getWorld() == lobby.location().getWorld()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onThunder(ThunderChangeEvent event) {
        if (event.toThunderState() && lobby.settings().clearWeather() && event.getWorld() == lobby.location().getWorld()) {
            event.setCancelled(true);
        }
    }

    // ─── Double jump ──────────────────────────────────────────────────────────

    private boolean canDoubleJump(Player player) {
        GameMode mode = player.getGameMode();
        return lobby.settings().doubleJump() && (mode == GameMode.ADVENTURE || mode == GameMode.SURVIVAL)
                && lobby.isInLobby(player);
    }

    /** Back on the ground: the double jump is ready again. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLand(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (!player.getAllowFlight() && ((Entity) player).isOnGround() && canDoubleJump(player)) {
            player.setAllowFlight(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDoubleJump(PlayerToggleFlightEvent event) {
        Player player = event.getPlayer();
        if (!event.isFlying() || !canDoubleJump(player)) {
            return;
        }
        event.setCancelled(true);
        player.setAllowFlight(false);
        player.setFlying(false);
        Vector push = player.getLocation().getDirection().setY(0);
        if (push.lengthSquared() > 0) {
            push.normalize().multiply(1.1);
        }
        player.setVelocity(push.setY(0.85));
        player.setFallDistance(0);
        player.playSound(DOUBLE_JUMP);
    }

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
