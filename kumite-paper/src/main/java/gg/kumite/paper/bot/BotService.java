package gg.kumite.paper.bot;

import static gg.kumite.paper.message.MessageService.component;
import static gg.kumite.paper.message.MessageService.formatted;
import static gg.kumite.paper.message.MessageService.placeholder;

import gg.kumite.core.bot.AttackCooldown;
import gg.kumite.core.bot.BotDifficulty;
import gg.kumite.core.bot.BotMovement;
import gg.kumite.core.kit.WinCondition;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.core.match.MatchState;
import gg.kumite.core.scheduler.TaskHandle;
import gg.kumite.paper.config.BotSettings;
import gg.kumite.paper.kit.KitService;
import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.match.Match;
import gg.kumite.paper.match.MatchService;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.party.PartyService;
import gg.kumite.paper.player.PlayerStateService;
import gg.kumite.paper.scheduler.PaperScheduler;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;
import org.bukkit.util.Vector;

/**
 * Practice bots: a fighter that walks, circles, hits and heals like a player, in a normal match against one player.
 * On servers with mannequins (1.21.9+) the bot looks like a player; older servers get a zombie in the kit's armor.
 * Everything runs on the main thread, one decision per tick.
 */
public final class BotService implements Listener {

    /** Ticks the bot lets knockback play out before it steers again. */
    private static final int KNOCKBACK_TICKS = 8;
    /** Every bot entity carries this scoreboard tag, e.g. for /execute if entity @e[tag=kumite_bot]. */
    public static final String TAG = "kumite_bot";
    private static final Sound HEAL_SOUND = Sound.sound(Key.key("entity.generic.drink"), Sound.Source.HOSTILE, 0.8f, 1f);
    private static final Sound EAT_SOUND = Sound.sound(Key.key("entity.player.burp"), Sound.Source.HOSTILE, 0.8f, 1f);

    /** One bot in one match. */
    private static final class Bot {
        private final UUID participant;
        private Match match;
        private final UUID player;
        private final BotDifficulty difficulty;
        private LivingEntity body;
        private int tick;
        private int nextAttack;
        /** Tick of the last swing: the weapon charges from there (attack cooldown). */
        private int lastSwing = -1000;
        private int steerAgain;
        private int strafing = 1;
        private int switchStrafe;
        private int potions;
        private int apples;
        private int soups;
        private int nextHeal;

        Bot(UUID participant, UUID player, BotDifficulty difficulty) {
            this.participant = participant;
            this.player = player;
            this.difficulty = difficulty;
        }
    }

    private final MatchService matches;
    private final KitService kits;
    private final PlayerStateService states;
    private final PartyService parties;
    private final MessageService messages;
    private final PaperScheduler scheduler;
    private final Supplier<BotSettings> settings;
    private final KumiteLogger log;
    private final Map<UUID, Bot> byParticipant = new HashMap<>();
    private final Map<UUID, Bot> byEntity = new HashMap<>();
    private final EntityType mannequin;
    private TaskHandle ticker;

    public BotService(MatchService matches, KitService kits, PlayerStateService states, PartyService parties,
                      MessageService messages, PaperScheduler scheduler, Supplier<BotSettings> settings,
                      KumiteLogger log) {
        this.matches = matches;
        this.kits = kits;
        this.states = states;
        this.parties = parties;
        this.messages = messages;
        this.scheduler = scheduler;
        this.settings = settings;
        this.log = log;
        // Mannequins exist from 1.21.9 on: looked up by name, so older servers simply fall back to zombies.
        this.mannequin = Registry.ENTITY_TYPE.get(NamespacedKey.minecraft("mannequin"));
    }

    public void start() {
        matches.onRoundStart(this::roundStarted);
        matches.onCleanup(this::cleanup);
        matches.botHealth(participant -> {
            Bot bot = byParticipant.get(participant);
            return bot == null || bot.body == null || !bot.body.isValid() ? 0 : bot.body.getHealth();
        });
        ticker = scheduler.runSyncTimer(this::tick, 1, 1);
        log.info("Practice bots use " + (mannequin != null ? "mannequins (player look)" : "zombies (no mannequins before 1.21.9)"));
    }

    public void shutdown() {
        if (ticker != null) {
            ticker.cancel();
        }
        byEntity.values().forEach(bot -> {
            if (bot.body != null) {
                bot.body.remove();
            }
        });
        byEntity.clear();
        byParticipant.clear();
    }

    public BotSettings settings() {
        return settings.get();
    }

    /** Kits that bots can fight in. */
    public List<LoadedKit> kits() {
        List<String> allowed = settings.get().kits();
        return kits.kits().stream().filter(kit -> allowed.isEmpty() || allowed.contains(kit.id())).toList();
    }

    /** The participant of a bot entity, if the entity is a bot. */
    public Optional<UUID> participantOf(Entity entity) {
        return Optional.ofNullable(byEntity.get(entity.getUniqueId())).map(bot -> bot.participant);
    }

    /** Starts a fight of the player against a bot. */
    public void fight(Player player, LoadedKit kit, BotDifficulty difficulty) {
        if (!settings.get().enabled()) {
            messages.send(player, Message.BOT_DISABLED);
            return;
        }
        if (parties.party(player).isPresent()) {
            messages.send(player, Message.PARTY_BLOCKS_SOLO);
            return;
        }
        if (!kits().contains(kit)) {
            messages.send(player, Message.BOT_KIT_NOT_ALLOWED, formatted("kit", kit.kit().displayName()));
            return;
        }
        if (states.isBusy(player)) {
            messages.send(player, Message.GENERAL_BUSY);
            return;
        }
        UUID id = UUID.randomUUID();
        String name = PlainTextComponentSerializer.plainText().serialize(messages.render(Message.BOT_PLAIN_NAME,
                component("difficulty", difficultyName(difficulty))));
        String rematch = "/bot " + kit.id() + " " + difficulty.id();
        // Registered before the match starts: the first round may begin right away (a ready arena copy).
        byParticipant.put(id, new Bot(id, player.getUniqueId(), difficulty));
        MatchService.StartResult result = matches.startBot(player, kit, id, name, rematch);
        if (result != MatchService.StartResult.STARTED) {
            byParticipant.remove(id);
            switch (result) {
                case NO_ARENA -> messages.send(player, Message.MATCH_NO_ARENA, formatted("kit", kit.kit().displayName()));
                default -> messages.send(player, Message.GENERAL_BUSY);
            }
        }
    }

    /** The difficulty's name in the message files. */
    private static Message label(BotDifficulty difficulty) {
        return switch (difficulty.id()) {
            case "easy" -> Message.BOT_DIFFICULTY_EASY;
            case "medium" -> Message.BOT_DIFFICULTY_MEDIUM;
            case "hard" -> Message.BOT_DIFFICULTY_HARD;
            case "expert" -> Message.BOT_DIFFICULTY_EXPERT;
            default -> Message.BOT_DIFFICULTY_CUSTOM;
        };
    }

    // ─── Rounds ───────────────────────────────────────────────────────────────

    /** Brings the bot (back) to its start position with full health and the kit's armor and weapon. */
    private void roundStarted(Match match) {
        for (UUID participant : match.bots()) {
            Bot bot = byParticipant.get(participant);
            if (bot == null) {
                continue;
            }
            bot.match = match;
            Location spawn = match.spawnOf(participant);
            if (bot.body == null || !bot.body.isValid()) {
                spawn(bot, spawn);
            } else {
                bot.body.teleport(spawn);
            }
            prepare(bot);
        }
    }

    private void spawn(Bot bot, Location location) {
        LivingEntity body;
        if (mannequin != null) {
            body = (LivingEntity) location.getWorld().spawnEntity(location, mannequin);
        } else {
            Zombie zombie = location.getWorld().spawn(location, Zombie.class, spawned -> {
                spawned.setAdult();
                spawned.setShouldBurnInDay(false);
                spawned.setCanPickupItems(false);
            });
            body = zombie;
        }
        body.setPersistent(false);
        body.addScoreboardTag(TAG);
        body.setRemoveWhenFarAway(false);
        body.setSilent(mannequin == null);
        body.customName(messages.render(Message.BOT_NAME, component("difficulty", difficultyName(bot.difficulty))));
        body.setCustomNameVisible(true);
        if (body instanceof Mob mob) {
            // No vanilla AI: Kumite steers; physics (gravity, knockback) still apply.
            mob.setAware(false);
        }
        bot.body = body;
        byEntity.put(body.getUniqueId(), bot);
    }

    /** Full health, the kit's armor and weapon, potions and golden apples counted. */
    private void prepare(Bot bot) {
        LivingEntity body = bot.body;
        AttributeInstance maxHealth = body.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth != null) {
            maxHealth.setBaseValue(20);
        }
        body.setHealth(20);
        body.clearActivePotionEffects();
        body.setFireTicks(0);
        body.setVelocity(new Vector());
        ItemStack[] items = bot.match.kit().contents();
        EntityEquipment equipment = body.getEquipment();
        if (equipment != null) {
            equipment.setBoots(items[36]);
            equipment.setLeggings(items[37]);
            equipment.setChestplate(items[38]);
            equipment.setHelmet(items[39]);
            equipment.setItemInMainHand(weapon(items));
            equipment.setItemInOffHand(items[40]);
            if (body instanceof Mob) {
                equipment.setHelmetDropChance(0);
                equipment.setChestplateDropChance(0);
                equipment.setLeggingsDropChance(0);
                equipment.setBootsDropChance(0);
                equipment.setItemInMainHandDropChance(0);
                equipment.setItemInOffHandDropChance(0);
            }
        }
        bot.potions = 0;
        bot.apples = 0;
        bot.soups = 0;
        for (int slot = 0; slot < 36; slot++) {
            ItemStack item = items[slot];
            if (item == null) {
                continue;
            }
            if (item.getType() == Material.MUSHROOM_STEW) {
                bot.soups += item.getAmount();
            } else if (isHealingPotion(item)) {
                bot.potions += item.getAmount();
            } else if (item.getType() == Material.GOLDEN_APPLE || item.getType() == Material.ENCHANTED_GOLDEN_APPLE) {
                bot.apples += item.getAmount();
            }
        }
        bot.steerAgain = 0;
        bot.nextHeal = 0;
        bot.lastSwing = bot.tick - 1000;
    }

    /** The best melee weapon of the kit's hotbar (swords and axes), else nothing. */
    private static ItemStack weapon(ItemStack[] items) {
        ItemStack best = null;
        double bestDamage = 0;
        for (int slot = 0; slot < 9; slot++) {
            ItemStack item = items[slot];
            double damage = item == null ? 0 : BotWeapons.baseDamage(item.getType());
            if (damage > bestDamage) {
                best = item;
                bestDamage = damage;
            }
        }
        return best;
    }

    private static boolean isHealingPotion(ItemStack item) {
        if (item.getType() != Material.SPLASH_POTION || !(item.getItemMeta() instanceof PotionMeta meta)) {
            return false;
        }
        PotionType type = meta.getBasePotionType();
        return type == PotionType.HEALING || type == PotionType.STRONG_HEALING;
    }

    private void cleanup(Match match) {
        for (UUID participant : match.bots()) {
            Bot bot = byParticipant.remove(participant);
            if (bot != null && bot.body != null) {
                byEntity.remove(bot.body.getUniqueId());
                bot.body.remove();
            }
        }
    }

    // ─── Thinking ─────────────────────────────────────────────────────────────

    private void tick() {
        for (Bot bot : List.copyOf(byParticipant.values())) {
            if (bot.match == null || bot.body == null || !bot.body.isValid()) {
                continue;
            }
            try {
                think(bot);
            } catch (RuntimeException e) {
                log.error("Practice bot of match " + bot.match.id() + " failed", e);
                matches.eliminateBot(bot.match, bot.participant, 0);
            }
        }
    }

    private void think(Bot bot) {
        bot.tick++;
        LivingEntity body = bot.body;
        Match match = bot.match;
        Player target = Bukkit.getPlayer(bot.player);
        boolean fighting = match.state() == MatchState.FIGHTING && match.core().isStanding(bot.participant);
        if (fighting && fellOff(bot)) {
            matches.eliminateBot(match, bot.participant, 0);
            return;
        }
        if (target == null || target.getWorld() != body.getWorld()) {
            return;
        }
        Location eye = body.getEyeLocation();
        Location targetEye = target.getEyeLocation();
        double dx = targetEye.getX() - eye.getX();
        double dz = targetEye.getZ() - eye.getZ();
        double distance = Math.sqrt(dx * dx + dz * dz);
        body.setRotation(BotMovement.yaw(dx, dz), BotMovement.pitch(targetEye.getY() - eye.getY(), distance));
        if (!fighting || !match.core().isStanding(bot.player)) {
            // Countdown, round break, defeated: stand still and watch.
            Vector velocity = body.getVelocity();
            body.setVelocity(new Vector(0, Math.min(velocity.getY(), 0), 0));
            return;
        }
        heal(bot);
        steer(bot, dx, dz);
        attack(bot, target, distance);
    }

    /** Sumo: off the platform; every kit: below the arena. */
    private static boolean fellOff(Bot bot) {
        Location location = bot.body.getLocation();
        if (bot.match.kit().kit().winCondition() == WinCondition.FALL && location.getY() < bot.match.fallLevel()) {
            return true;
        }
        return location.getY() < bot.match.arena().bounds().minY();
    }

    private void steer(Bot bot, double dx, double dz) {
        LivingEntity body = bot.body;
        if (bot.tick < bot.steerAgain) {
            return;
        }
        if (bot.tick >= bot.switchStrafe) {
            bot.strafing = ThreadLocalRandom.current().nextBoolean() ? 1 : -1;
            bot.switchStrafe = bot.tick + 20 + ThreadLocalRandom.current().nextInt(40);
        }
        double[] horizontal = BotMovement.velocity(dx, dz, bot.difficulty, bot.strafing);
        Vector velocity = body.getVelocity();
        double vy = velocity.getY();
        if (body.isOnGround() && blocked(body, horizontal)) {
            vy = 0.42;
        }
        body.setVelocity(new Vector(horizontal[0], vy, horizontal[1]));
    }

    /** A solid block right in front at foot height: jump over it. */
    private static boolean blocked(LivingEntity body, double[] horizontal) {
        double length = Math.hypot(horizontal[0], horizontal[1]);
        if (length < 1e-6) {
            return false;
        }
        Location ahead = body.getLocation().add(horizontal[0] / length * 0.8, 0.1, horizontal[1] / length * 0.8);
        return ahead.getBlock().isSolid();
    }

    /**
     * Swings once the weapon is charged as far as the difficulty waits for (attack cooldown of 1.9+, like players);
     * earlier swings do less damage.
     */
    private void attack(Bot bot, Player target, double distance) {
        ItemStack weapon = bot.body.getEquipment() == null ? null : bot.body.getEquipment().getItemInMainHand();
        double speed = BotWeapons.attackSpeed(weapon);
        double charge = AttackCooldown.charge(bot.tick - bot.lastSwing, speed);
        if (bot.tick < bot.nextAttack || charge < bot.difficulty.charge() || distance > bot.difficulty.reach()
                || !bot.body.hasLineOfSight(target)) {
            return;
        }
        bot.lastSwing = bot.tick;
        // A short reaction time on top of the cooldown, so the rhythm is not machine-exact.
        bot.nextAttack = bot.tick + (int) Math.ceil(AttackCooldown.ticks(speed) * bot.difficulty.charge())
                + ThreadLocalRandom.current().nextInt(3);
        bot.body.swingMainHand();
        if (ThreadLocalRandom.current().nextDouble() >= bot.difficulty.accuracy()) {
            return;
        }
        target.damage(BotWeapons.damage(weapon, charge) * bot.difficulty.damage(), bot.body);
    }

    private void heal(Bot bot) {
        LivingEntity body = bot.body;
        if (bot.difficulty.healAt() <= 0 || bot.tick < bot.nextHeal || body.getHealth() > 20 * bot.difficulty.healAt()) {
            return;
        }
        if (bot.soups > 0) {
            // Soup heals 3.5 hearts at once, like for players.
            bot.soups--;
            AttributeInstance max = body.getAttribute(Attribute.MAX_HEALTH);
            body.setHealth(Math.min(max == null ? 20 : max.getValue(), body.getHealth() + 7));
            body.getWorld().playSound(HEAL_SOUND, body.getX(), body.getY(), body.getZ());
            bot.nextHeal = bot.tick + 8;
        } else if (bot.potions > 0) {
            bot.potions--;
            ThrownPotion potion = body.launchProjectile(ThrownPotion.class, new Vector(0, -0.6, 0));
            ItemStack item = new ItemStack(Material.SPLASH_POTION);
            item.editMeta(PotionMeta.class, meta -> meta.setBasePotionType(PotionType.STRONG_HEALING));
            potion.setItem(item);
            body.getWorld().playSound(HEAL_SOUND, body.getX(), body.getY(), body.getZ());
            bot.nextHeal = bot.tick + 30;
        } else if (bot.apples > 0) {
            bot.apples--;
            body.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 100, 1));
            body.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 2400, 0));
            body.getWorld().playSound(EAT_SOUND, body.getX(), body.getY(), body.getZ());
            bot.nextHeal = bot.tick + 60;
        }
    }

    // ─── Events ───────────────────────────────────────────────────────────────

    /** Damage to a bot: only from its opponent while fighting; a lethal hit ends the round. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        Bot bot = byEntity.get(event.getEntity().getUniqueId());
        if (bot == null) {
            return;
        }
        Match match = bot.match;
        if (match == null || match.state() != MatchState.FIGHTING || !match.core().isStanding(bot.participant)) {
            event.setCancelled(true);
            return;
        }
        if (event.getCause() == EntityDamageEvent.DamageCause.FALL && !match.kit().kit().rules().fallDamage()
                || event.getCause() == EntityDamageEvent.DamageCause.SUFFOCATION) {
            event.setCancelled(true);
            return;
        }
        Player attacker = null;
        if (event instanceof EntityDamageByEntityEvent byEntity) {
            attacker = byEntity.getDamager() instanceof Player player ? player
                    : byEntity.getDamager() instanceof Projectile projectile
                    && projectile.getShooter() instanceof Player shooter ? shooter : null;
            if (attacker == null || !attacker.getUniqueId().equals(bot.player)) {
                event.setCancelled(true);
                return;
            }
        }
        WinCondition win = match.kit().kit().winCondition();
        if (win == WinCondition.FALL || win == WinCondition.HITS) {
            event.setDamage(0);
        }
        double left = bot.body.getHealth() + bot.body.getAbsorptionAmount();
        double dealt = Math.min(event.getFinalDamage(), left);
        Match.Participant self = match.participant(bot.participant);
        if (attacker != null) {
            Match.Participant hitter = match.participant(attacker.getUniqueId());
            if (hitter != null) {
                hitter.stats().meleeHit(dealt, event instanceof EntityDamageByEntityEvent byEntity && byEntity.isCritical());
                self.attackedBy(hitter.uuid(), System.currentTimeMillis());
                if (win == WinCondition.HITS && hitter.stats().hits() >= match.kit().kit().rules().hitsToWin()) {
                    event.setCancelled(true);
                    matches.eliminateBot(match, bot.participant, bot.body.getHealth());
                    return;
                }
            }
            bot.steerAgain = bot.tick + KNOCKBACK_TICKS;
            if (bot.difficulty.jumpReset() && bot.body.isOnGround()) {
                scheduler.runForEntity(bot.body, () -> {
                    Vector velocity = bot.body.getVelocity();
                    bot.body.setVelocity(new Vector(velocity.getX() * 0.6, 0.42, velocity.getZ() * 0.6));
                }, null);
            }
        }
        self.stats().damaged(dealt, attacker != null);
        if (event.getFinalDamage() >= left) {
            event.setCancelled(true);
            matches.eliminateBot(match, bot.participant, 0);
            bot.body.setHealth(Math.max(1, bot.body.getHealth()));
        }
    }

    @EventHandler
    public void onDeath(EntityDeathEvent event) {
        Bot bot = byEntity.get(event.getEntity().getUniqueId());
        if (bot != null) {
            event.getDrops().clear();
            event.setDroppedExp(0);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onCombust(EntityCombustEvent event) {
        if (byEntity.containsKey(event.getEntity().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onTarget(EntityTargetEvent event) {
        if (byEntity.containsKey(event.getEntity().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    /** The difficulty's name from the message files; own difficulties show their id. */
    public Component difficultyName(BotDifficulty difficulty) {
        return messages.render(label(difficulty), placeholder("id", difficulty.id()));
    }

}
