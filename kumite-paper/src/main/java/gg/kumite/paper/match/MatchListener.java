package gg.kumite.paper.match;

import com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent;
import gg.kumite.core.arena.Box;
import gg.kumite.core.kit.KitRules;
import gg.kumite.core.kit.KnockbackProfile;
import gg.kumite.core.kit.WinCondition;
import gg.kumite.core.match.MatchState;
import gg.kumite.core.scheduler.Scheduler;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.scheduler.PaperScheduler;
import io.papermc.paper.event.entity.EntityKnockbackEvent;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectTypeCategory;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.util.Vector;

/**
 * Applies the kit rules during matches, decides eliminations and records the combat statistics. Every handler
 * returns immediately for players who are not in a match.
 */
public final class MatchListener implements Listener {

    /** Thrown helpful potions that reach the thrower with less intensity than this count as missed. */
    private static final double POTION_HIT_INTENSITY = 0.5;

    /** Health a soup gives back (3.5 hearts). */
    private static final double SOUP_HEALTH = 7;
    /** Blocks of the arena a Spleef kit may break. */
    private static final Set<Material> SPLEEF_BLOCKS = Set.of(Material.SNOW_BLOCK, Material.SNOW);
    private static final Sound SOUP_SOUND = Sound.sound(Key.key("entity.generic.drink"), Sound.Source.PLAYER, 0.6f, 1.2f);

    private final MatchService matches;
    private final MessageService messages;
    private final PaperScheduler scheduler;
    private final Function<Entity, Optional<UUID>> bots;

    /**
     * @param bots the match participant behind a practice bot's entity
     */
    public MatchListener(MatchService matches, MessageService messages, PaperScheduler scheduler,
                         Function<Entity, Optional<UUID>> bots) {
        this.matches = matches;
        this.messages = messages;
        this.scheduler = scheduler;
        this.bots = bots;
    }

    // ─── Damage ───────────────────────────────────────────────────────────────

    /** Which damage may happen at all. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }
        Match match = matches.match(victim.getUniqueId());
        if (match == null) {
            return;
        }
        if (match.state() != MatchState.FIGHTING || !match.core().isStanding(victim.getUniqueId())) {
            event.setCancelled(true);
            return;
        }
        KitRules rules = match.kit().kit().rules();
        switch (event.getCause()) {
            case FALL -> {
                if (!rules.fallDamage()) {
                    event.setCancelled(true);
                    return;
                }
            }
            case VOID -> {
                event.setCancelled(true);
                matches.eliminate(match, victim);
                return;
            }
            default -> {
            }
        }
        if (event instanceof EntityDamageByEntityEvent byEntity) {
            Player attacker = attacker(byEntity.getDamager());
            if (attacker != null && !attacker.equals(victim) && (matches.match(attacker.getUniqueId()) != match
                    || !match.core().isStanding(attacker.getUniqueId())
                    || match.sameTeam(attacker.getUniqueId(), victim.getUniqueId()))) {
                event.setCancelled(true);
            }
        }
    }

    /** Statistics and eliminations, once the final damage is known. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamageApplied(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }
        Match match = matches.match(victim.getUniqueId());
        if (match == null || match.state() != MatchState.FIGHTING) {
            return;
        }
        WinCondition win = match.kit().kit().winCondition();
        if (win == WinCondition.FALL || win == WinCondition.HITS) {
            // Sumo and Boxing: hits push, but nobody can be beaten down – falling off or the hit count decides.
            event.setDamage(0);
        }
        double damage = event.getFinalDamage();
        double left = victim.getHealth() + victim.getAbsorptionAmount();
        double dealt = Math.min(damage, left);
        Match.Participant attacker = null;
        if (event instanceof EntityDamageByEntityEvent byEntity) {
            Player player = attacker(byEntity.getDamager());
            attacker = player == null || player.equals(victim) ? null : match.participant(player.getUniqueId());
            if (player == null) {
                // A practice bot's hit.
                attacker = bots.apply(byEntity.getDamager()).map(match::participant).orElse(null);
                if (attacker != null) {
                    attacker.stats().meleeHit(dealt, false);
                }
            } else if (attacker != null) {
                Entity damager = byEntity.getDamager();
                if (damager instanceof Player) {
                    attacker.stats().meleeHit(dealt, byEntity.isCritical());
                } else if (damager instanceof AbstractArrow) {
                    attacker.stats().arrowHit(dealt);
                } else {
                    attacker.stats().otherDamage(dealt);
                }
            }
        }
        Match.Participant hurt = match.participant(victim.getUniqueId());
        hurt.stats().damaged(dealt, attacker != null);
        if (attacker != null) {
            hurt.attackedBy(attacker.uuid(), System.currentTimeMillis());
            if (win == WinCondition.HITS && attacker.stats().hits() >= match.kit().kit().rules().hitsToWin()) {
                // Boxing: the one who got hit last loses the round.
                event.setCancelled(true);
                matches.eliminate(match, victim);
                return;
            }
        }
        if (damage >= left && !holdsTotem(victim)) {
            event.setCancelled(true);
            matches.eliminate(match, victim);
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onKnockback(EntityKnockbackEvent event) {
        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }
        Match match = matches.match(victim.getUniqueId());
        if (match == null) {
            return;
        }
        KnockbackProfile profile = matches.knockback(match);
        if (profile.equals(KnockbackProfile.VANILLA)) {
            return;
        }
        Vector knockback = event.getKnockback().clone();
        switch (event.getCause()) {
            // The base knockback of every hit.
            case DAMAGE -> knockback.setX(knockback.getX() * profile.horizontal())
                    .setY(knockback.getY() * profile.vertical())
                    .setZ(knockback.getZ() * profile.horizontal());
            // The extra knockback of sprint hits and the Knockback enchantment.
            case ENTITY_ATTACK -> knockback.setX(knockback.getX() * profile.horizontal() * profile.sprintBonus())
                    .setY(knockback.getY() * profile.vertical())
                    .setZ(knockback.getZ() * profile.horizontal() * profile.sprintBonus());
            default -> {
                return;
            }
        }
        event.setKnockback(knockback);
    }

    /** Fallback if a player dies anyway (e.g. /kill): no drops, no death screen items. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getPlayer();
        Match match = matches.match(player.getUniqueId());
        if (match == null) {
            return;
        }
        event.getDrops().clear();
        event.setDroppedExp(0);
        event.deathMessage(null);
        matches.eliminate(match, player);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        Match match = matches.match(player.getUniqueId());
        if (match == null || match.arena() == null) {
            return;
        }
        event.setRespawnLocation(match.spawnOf(player.getUniqueId()));
        scheduler.runForEntity(player, () -> {
            if (matches.match(player.getUniqueId()) == match && !match.core().isStanding(player.getUniqueId())) {
                matches.ghost(player);
            }
        }, null);
    }

    // ─── Movement ─────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!event.hasChangedPosition()) {
            return;
        }
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        Match match = matches.match(id);
        if (match != null) {
            moveFighter(event, player, match);
            return;
        }
        Match watched = matches.spectating(id);
        if (watched != null && watched.arena() != null && !contains(matches.spectatorArea(watched), event.getTo())) {
            event.setTo(event.getFrom());
        }
    }

    private void moveFighter(PlayerMoveEvent event, Player player, Match match) {
        if (match.arena() == null || player.getWorld() != match.arena().world()) {
            return;
        }
        Location from = event.getFrom();
        Location to = event.getTo();
        if (match.state() == MatchState.COUNTDOWN) {
            // Frozen on the spawn: looking around and falling are fine, walking is not.
            if (from.getX() != to.getX() || from.getZ() != to.getZ()) {
                Location frozen = from.clone();
                frozen.setY(to.getY());
                frozen.setYaw(to.getYaw());
                frozen.setPitch(to.getPitch());
                event.setTo(frozen);
            }
            return;
        }
        Box bounds = match.arena().bounds();
        boolean standing = match.state() == MatchState.FIGHTING && match.core().isStanding(player.getUniqueId());
        if (standing) {
            if (to.getY() < bounds.minY()
                    || match.kit().kit().winCondition() == WinCondition.FALL && to.getY() < match.fallLevel()) {
                matches.eliminate(match, player);
            } else if (!insideHorizontally(bounds, to) || to.getY() > bounds.maxY() + 1) {
                // An invisible wall: stop the sideways (and upward) movement but let the player fall. Holding
                // them in the air would get them kicked for flying.
                Location stopped = from.clone();
                stopped.setY(Math.min(from.getY(), to.getY()));
                stopped.setYaw(to.getYaw());
                stopped.setPitch(to.getPitch());
                event.setTo(stopped);
            }
            return;
        }
        // Waiting (defeated, between rounds, after the end): stay near the arena.
        if (!contains(matches.spectatorArea(match), to)) {
            event.setTo(match.spawnOf(player.getUniqueId()));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        Match match = matches.match(id);
        PlayerTeleportEvent.TeleportCause cause = event.getCause();
        if (match != null && match.arena() != null && cause == PlayerTeleportEvent.TeleportCause.ENDER_PEARL) {
            if (event.getTo().getWorld() != match.arena().world() || !insideHorizontally(match.arena().bounds(), event.getTo())) {
                event.setCancelled(true);
            }
            return;
        }
        Match watched = matches.spectating(id);
        if (watched != null && watched.arena() != null && cause == PlayerTeleportEvent.TeleportCause.SPECTATE
                && (event.getTo().getWorld() != watched.arena().world()
                || !contains(matches.spectatorArea(watched), event.getTo()))) {
            event.setCancelled(true);
        }
    }

    // ─── Kit rules ────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onHunger(FoodLevelChangeEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        Match match = matches.match(player.getUniqueId());
        if (match != null && event.getFoodLevel() < player.getFoodLevel()
                && (!match.kit().kit().rules().hunger() || match.state() != MatchState.FIGHTING)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onRegain(EntityRegainHealthEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        Match match = matches.match(player.getUniqueId());
        if (match != null && !match.kit().kit().rules().naturalRegen()
                && (event.getRegainReason() == EntityRegainHealthEvent.RegainReason.SATIATED
                || event.getRegainReason() == EntityRegainHealthEvent.RegainReason.REGEN)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        Match match = matches.match(event.getPlayer().getUniqueId());
        if (match != null && (match.state() != MatchState.FIGHTING || !match.kit().kit().rules().build())) {
            event.setCancelled(true);
            messages.send(event.getPlayer(), Message.ARENA_BUILD_DENIED);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlaced(BlockPlaceEvent event) {
        Match match = matches.match(event.getPlayer().getUniqueId());
        if (match != null) {
            Block block = event.getBlockPlaced();
            match.placed(block.getX(), block.getY(), block.getZ());
        }
    }

    /**
     * Only blocks placed during the match can be broken; the arena itself stays intact. Spleef kits may also break the
     * arena's snow (it drops nothing; the journal restores it after the match).
     */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Match match = matches.match(event.getPlayer().getUniqueId());
        if (match == null) {
            return;
        }
        Block block = event.getBlock();
        KitRules rules = match.kit().kit().rules();
        if (match.state() == MatchState.FIGHTING && rules.spleef() && SPLEEF_BLOCKS.contains(block.getType())) {
            event.setDropItems(false);
            return;
        }
        if (match.state() != MatchState.FIGHTING || !rules.build()
                || !match.wasPlaced(block.getX(), block.getY(), block.getZ())) {
            event.setCancelled(true);
            messages.send(event.getPlayer(), Message.ARENA_BUILD_DENIED);
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onBucket(PlayerBucketEmptyEvent event) {
        Match match = matches.match(event.getPlayer().getUniqueId());
        if (match == null) {
            return;
        }
        if (match.state() != MatchState.FIGHTING || !match.kit().kit().rules().build()) {
            event.setCancelled(true);
            messages.send(event.getPlayer(), Message.ARENA_BUILD_DENIED);
            return;
        }
        Block block = event.getBlock();
        match.placed(block.getX(), block.getY(), block.getZ());
    }

    // ─── Items and statistics ─────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onLaunch(PlayerLaunchProjectileEvent event) {
        Match match = matches.match(event.getPlayer().getUniqueId());
        if (match != null && match.state() != MatchState.FIGHTING) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLaunched(PlayerLaunchProjectileEvent event) {
        Player player = event.getPlayer();
        Match match = matches.match(player.getUniqueId());
        if (match == null) {
            return;
        }
        Match.Participant participant = match.participant(player.getUniqueId());
        if (event.getProjectile() instanceof EnderPearl) {
            participant.stats().pearlThrown();
            Duration cooldown = match.kit().kit().rules().pearlCooldown();
            if (!cooldown.isZero()) {
                ItemStack pearl = event.getItemStack().clone();
                // Next tick: vanilla sets its own short pearl cooldown after this event.
                scheduler.runForEntity(player, () -> player.setCooldown(pearl, (int) Scheduler.toTicks(cooldown)), null);
            }
        } else if (event.getProjectile() instanceof ThrownPotion) {
            participant.stats().potionThrown();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSplash(PotionSplashEvent event) {
        ThrownPotion potion = event.getPotion();
        if (!(potion.getShooter() instanceof Player thrower)) {
            return;
        }
        Match match = matches.match(thrower.getUniqueId());
        if (match == null || match.participant(thrower.getUniqueId()) == null) {
            return;
        }
        boolean helpful = !potion.getEffects().isEmpty() && potion.getEffects().stream()
                .map(PotionEffect::getType)
                .allMatch(type -> type.getCategory() == PotionEffectTypeCategory.BENEFICIAL);
        boolean hit;
        if (helpful) {
            hit = event.getAffectedEntities().contains(thrower) && event.getIntensity(thrower) >= POTION_HIT_INTENSITY;
        } else {
            hit = false;
            for (LivingEntity entity : event.getAffectedEntities()) {
                if (entity instanceof Player target && !target.equals(thrower)
                        && matches.match(target.getUniqueId()) == match
                        && !match.sameTeam(thrower.getUniqueId(), target.getUniqueId())
                        && event.getIntensity(target) >= POTION_HIT_INTENSITY) {
                    hit = true;
                    break;
                }
            }
        }
        if (!hit) {
            match.participant(thrower.getUniqueId()).stats().potionMissed();
        }
    }

    /** Soup kits: mushroom stew heals 3.5 hearts right away and leaves the bowl. */
    @EventHandler(priority = EventPriority.NORMAL)
    public void onSoup(PlayerInteractEvent event) {
        ItemStack item = event.getItem();
        if (item == null || item.getType() != Material.MUSHROOM_STEW || event.getHand() != EquipmentSlot.HAND
                || (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK)) {
            return;
        }
        Player player = event.getPlayer();
        Match match = matches.match(player.getUniqueId());
        if (match == null || match.state() != MatchState.FIGHTING || !match.kit().kit().rules().soup()) {
            return;
        }
        event.setCancelled(true);
        AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
        double max = maxHealth == null ? 20 : maxHealth.getValue();
        if (player.getHealth() >= max) {
            return;
        }
        player.setHealth(Math.min(max, player.getHealth() + SOUP_HEALTH));
        player.getInventory().setItemInMainHand(new ItemStack(Material.BOWL));
        player.getWorld().playSound(SOUP_SOUND, player.getX(), player.getY(), player.getZ());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent event) {
        Material type = event.getItem().getType();
        if (type != Material.GOLDEN_APPLE && type != Material.ENCHANTED_GOLDEN_APPLE) {
            return;
        }
        Match match = matches.match(event.getPlayer().getUniqueId());
        if (match != null) {
            match.participant(event.getPlayer().getUniqueId()).stats().goldenAppleEaten();
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        Match match = matches.match(player.getUniqueId());
        if (match != null && match.state() != MatchState.FIGHTING) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShot(EntityShootBowEvent event) {
        if (event.getEntity() instanceof Player player) {
            Match match = matches.match(player.getUniqueId());
            if (match != null) {
                match.participant(player.getUniqueId()).stats().arrowShot();
            }
        }
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────

    /** The player behind a hit: the attacker itself or the shooter of a projectile. */
    private static Player attacker(Entity damager) {
        if (damager instanceof Player player) {
            return player;
        }
        if (damager instanceof Projectile projectile) {
            ProjectileSource shooter = projectile.getShooter();
            return shooter instanceof Player player ? player : null;
        }
        return null;
    }

    private static boolean holdsTotem(Player player) {
        return player.getInventory().getItem(EquipmentSlot.HAND).getType() == Material.TOTEM_OF_UNDYING
                || player.getInventory().getItem(EquipmentSlot.OFF_HAND).getType() == Material.TOTEM_OF_UNDYING;
    }

    private static boolean insideHorizontally(Box box, Location location) {
        int x = location.getBlockX();
        int z = location.getBlockZ();
        return x >= box.minX() && x <= box.maxX() && z >= box.minZ() && z <= box.maxZ();
    }

    private static boolean contains(Box box, Location location) {
        return box.contains(location.getBlockX(), location.getBlockY(), location.getBlockZ());
    }
}
