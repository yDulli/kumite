package gg.kumite.paper.arena;

import static gg.kumite.paper.message.MessageService.placeholder;

import gg.kumite.core.arena.ArenaTemplate;
import gg.kumite.core.arena.Box;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.core.scheduler.TaskHandle;
import gg.kumite.paper.menu.Items;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.scheduler.PaperScheduler;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

/**
 * Arena setup for admins: mark two corners with the wand (left/right click), set spawns, bounds, build limit and
 * tags, then save. The selection and spawns are shown with particles while the draft is open.
 */
public final class ArenaDraftService implements Listener {

    private static final Particle.DustOptions REGION = new Particle.DustOptions(Color.fromRGB(0xE5484D), 1.1f);
    private static final Particle.DustOptions BOUNDS = new Particle.DustOptions(Color.fromRGB(0xF5C542), 1.0f);
    private static final Particle.DustOptions SPAWN = new Particle.DustOptions(Color.fromRGB(0x22C55E), 1.3f);
    private static final int MAX_PARTICLES_PER_EDGE = 48;

    /** An arena being set up. Positions are absolute in {@link #world}. */
    static final class Draft {
        final String id;
        World world;
        int[] corner1;
        int[] corner2;
        int[] boundsCorner1;
        int[] boundsCorner2;
        Integer buildLimit;
        final List<Location> spawns = new ArrayList<>();
        final Set<String> tags = new LinkedHashSet<>();
        String displayName;

        Draft(String id) {
            this.id = id;
        }

        Box region() {
            return corner1 == null || corner2 == null ? null
                    : Box.of(corner1[0], corner1[1], corner1[2], corner2[0], corner2[1], corner2[2]);
        }

        Box customBounds() {
            return boundsCorner1 == null || boundsCorner2 == null ? null
                    : Box.of(boundsCorner1[0], boundsCorner1[1], boundsCorner1[2],
                    boundsCorner2[0], boundsCorner2[1], boundsCorner2[2]);
        }
    }

    private final ArenaService arenas;
    private final MessageService messages;
    private final KumiteLogger log;
    private final NamespacedKey wandKey;
    private final Map<UUID, Draft> drafts = new HashMap<>();
    private final TaskHandle previewTask;

    public ArenaDraftService(Plugin plugin, ArenaService arenas, MessageService messages, PaperScheduler scheduler,
                             KumiteLogger log) {
        this.arenas = arenas;
        this.messages = messages;
        this.log = log;
        this.wandKey = new NamespacedKey(plugin, "arena_wand");
        this.previewTask = scheduler.runSyncTimer(this::showPreviews, 10, 10);
    }

    public void shutdown() {
        previewTask.cancel();
        drafts.clear();
    }

    /** Starts a draft; an existing arena is loaded for re-saving. */
    public void begin(Player player, String id) {
        LoadedArena existing = arenas.arena(id).orElse(null);
        Draft draft = new Draft(id);
        draft.world = player.getWorld();
        draft.tags.add("classic");
        draft.displayName = ArenaDefinition.defaultDisplayName(id);
        if (existing != null) {
            ArenaDefinition definition = existing.definition();
            draft.tags.clear();
            draft.tags.addAll(definition.tags());
            draft.displayName = definition.displayName();
            ArenaDefinition.Source source = definition.source();
            World sourceWorld = source == null ? null : Bukkit.getWorld(source.world());
            if (sourceWorld != null) {
                Box region = source.region();
                draft.world = sourceWorld;
                draft.corner1 = new int[] {region.minX(), region.minY(), region.minZ()};
                draft.corner2 = new int[] {region.maxX(), region.maxY(), region.maxZ()};
                for (ArenaDefinition.Spawn spawn : definition.spawns()) {
                    draft.spawns.add(new Location(sourceWorld, region.minX() + spawn.x(), region.minY() + spawn.y(),
                            region.minZ() + spawn.z(), spawn.yaw(), spawn.pitch()));
                }
                Box bounds = definition.bounds().offset(region.minX(), region.minY(), region.minZ());
                draft.boundsCorner1 = new int[] {bounds.minX(), bounds.minY(), bounds.minZ()};
                draft.boundsCorner2 = new int[] {bounds.maxX(), bounds.maxY(), bounds.maxZ()};
                draft.buildLimit = region.minY() + definition.buildLimit();
            }
        }
        drafts.put(player.getUniqueId(), draft);
        giveWand(player);
        messages.send(player, existing != null ? Message.ARENA_DRAFT_EDITING : Message.ARENA_DRAFT_STARTED,
                placeholder("arena", id));
    }

    public void cancel(Player player) {
        Draft draft = drafts.remove(player.getUniqueId());
        if (draft == null) {
            messages.send(player, Message.ARENA_NO_DRAFT);
            return;
        }
        messages.send(player, Message.ARENA_DRAFT_CANCELLED, placeholder("arena", draft.id));
    }

    public void giveWand(Player player) {
        ItemStack wand = Items.of(Material.BLAZE_ROD).text(messages.lines(Message.ARENA_WAND)).glow(true).build();
        wand.editMeta(meta -> meta.getPersistentDataContainer().set(wandKey, PersistentDataType.BYTE, (byte) 1));
        player.getInventory().addItem(wand);
    }

    private boolean isWand(ItemStack item) {
        return item != null && !item.isEmpty() && item.getPersistentDataContainer().has(wandKey);
    }

    /** Sets corner 1 or 2 at a block. */
    public void setCorner(Player player, int corner, Block block) {
        Draft draft = draft(player);
        if (draft == null) {
            return;
        }
        if (draft.world != block.getWorld()) {
            draft.world = block.getWorld();
            draft.corner1 = null;
            draft.corner2 = null;
            draft.spawns.clear();
        }
        int[] position = {block.getX(), block.getY(), block.getZ()};
        if (corner == 1) {
            draft.corner1 = position;
        } else {
            draft.corner2 = position;
        }
        Box region = draft.region();
        messages.send(player, Message.ARENA_POS_SET, placeholder("corner", corner),
                placeholder("x", position[0]), placeholder("y", position[1]), placeholder("z", position[2]),
                placeholder("size", region == null ? "-" : size(region)));
    }

    /** Adds a spawn at the player's position, or replaces spawn {@code index} (1-based). */
    public void setSpawn(Player player, Integer index) {
        Draft draft = draft(player);
        if (draft == null) {
            return;
        }
        Location location = player.getLocation();
        location.setYaw(Math.round(location.getYaw() / 45f) * 45f);
        location.setPitch(0);
        int number;
        if (index == null || index > draft.spawns.size()) {
            draft.spawns.add(location);
            number = draft.spawns.size();
        } else {
            draft.spawns.set(index - 1, location);
            number = index;
        }
        messages.send(player, Message.ARENA_SPAWN_SET, placeholder("index", number),
                placeholder("count", draft.spawns.size()));
    }

    /** Sets a corner of the playable bounds at the player's block, or resets the bounds to the region. */
    public void setBounds(Player player, int corner) {
        Draft draft = draft(player);
        if (draft == null) {
            return;
        }
        Block block = player.getLocation().getBlock();
        int[] position = {block.getX(), block.getY(), block.getZ()};
        if (corner == 0) {
            draft.boundsCorner1 = null;
            draft.boundsCorner2 = null;
        } else if (corner == 1) {
            draft.boundsCorner1 = position;
        } else {
            draft.boundsCorner2 = position;
        }
        Box bounds = draft.customBounds() != null ? draft.customBounds() : draft.region();
        messages.send(player, Message.ARENA_BOUNDS_SET, placeholder("size", bounds == null ? "-" : size(bounds)));
    }

    /** Sets the build limit to an absolute y, or the player's feet when {@code null}. */
    public void setBuildLimit(Player player, Integer y) {
        Draft draft = draft(player);
        if (draft == null) {
            return;
        }
        draft.buildLimit = y != null ? y : player.getLocation().getBlockY();
        messages.send(player, Message.ARENA_BUILDLIMIT_SET, placeholder("height", draft.buildLimit));
    }

    public void tag(Player player, String tag, boolean add) {
        Draft draft = draft(player);
        if (draft == null) {
            return;
        }
        if (add) {
            draft.tags.add(tag);
        } else {
            draft.tags.remove(tag);
        }
        if (draft.tags.isEmpty()) {
            draft.tags.add("classic");
        }
        messages.send(player, Message.ARENA_TAGS_SET, placeholder("tags", String.join(", ", draft.tags)));
    }

    /** Validates the draft, captures the region and stores the arena. */
    public void save(Player player) {
        Draft draft = draft(player);
        if (draft == null) {
            return;
        }
        Box region = draft.region();
        if (region == null) {
            messages.send(player, Message.ARENA_NEED_CORNERS);
            return;
        }
        int maxWidth = arenas.settings().maxArenaWidth();
        Box customBounds = draft.customBounds();
        Box area = customBounds == null ? region : region.union(customBounds);
        if (Math.max(area.sizeX(), area.sizeZ()) > maxWidth || region.volume() > ArenaTemplate.MAX_VOLUME) {
            messages.send(player, Message.ARENA_TOO_LARGE, placeholder("size", size(area)),
                    placeholder("max", maxWidth + "×" + maxWidth));
            return;
        }
        if (draft.spawns.size() < 2) {
            messages.send(player, Message.ARENA_NEED_SPAWNS, placeholder("count", draft.spawns.size()));
            return;
        }
        Box bounds = customBounds != null ? customBounds
                : new Box(region.minX(), region.minY(), region.minZ(), region.maxX(), region.maxY() + 8, region.maxZ());
        for (int i = 0; i < draft.spawns.size(); i++) {
            Location spawn = draft.spawns.get(i);
            if (spawn.getWorld() != draft.world || !bounds.contains(spawn.getX(), spawn.getY(), spawn.getZ())) {
                messages.send(player, Message.ARENA_SPAWN_OUTSIDE, placeholder("index", i + 1));
                return;
            }
        }
        List<ArenaDefinition.Spawn> spawns = draft.spawns.stream().map(spawn -> new ArenaDefinition.Spawn(
                spawn.getX() - region.minX(), spawn.getY() - region.minY(), spawn.getZ() - region.minZ(),
                spawn.getYaw(), spawn.getPitch())).toList();
        int buildLimit = (draft.buildLimit != null ? draft.buildLimit : region.maxY()) - region.minY();
        ArenaDefinition definition = new ArenaDefinition(draft.id, draft.displayName, draft.tags, spawns,
                bounds.offset(-region.minX(), -region.minY(), -region.minZ()), buildLimit,
                new ArenaDefinition.Source(draft.world.getName(), region), player.getName(), System.currentTimeMillis());

        messages.send(player, Message.ARENA_SAVING, placeholder("arena", draft.id));
        long started = System.nanoTime();
        drafts.remove(player.getUniqueId());
        arenas.capture(draft.world, region)
                .thenCompose(template -> arenas.save(definition, template).thenApply(bytes -> new Saved(template, bytes)))
                .whenComplete((result, error) -> {
                    if (error != null) {
                        drafts.put(player.getUniqueId(), draft);
                        Throwable cause = error.getCause() != null ? error.getCause() : error;
                        log.error("Saving arena " + draft.id + " failed", cause);
                        messages.send(player, Message.ARENA_SAVE_FAILED, placeholder("reason", String.valueOf(cause.getMessage())));
                        return;
                    }
                    ArenaTemplate template = result.template();
                    long bytes = result.bytes();
                    log.info(player.getName() + " saved arena " + draft.id + " (" + size(region) + ", "
                            + template.solidBlocks() + " blocks)");
                    messages.send(player, Message.ARENA_SAVED, placeholder("arena", draft.id),
                            placeholder("size", size(region)),
                            placeholder("blocks", NumberFormat.getIntegerInstance(Locale.ROOT).format(template.solidBlocks())),
                            placeholder("kb", Math.max(1, (bytes + 512) / 1024)),
                            placeholder("time", (System.nanoTime() - started) / 1_000_000));
                });
    }

    private record Saved(ArenaTemplate template, long bytes) {
    }

    private Draft draft(Player player) {
        Draft draft = drafts.get(player.getUniqueId());
        if (draft == null) {
            messages.send(player, Message.ARENA_NO_DRAFT);
        }
        return draft;
    }

    static String size(Box box) {
        return box.sizeX() + "×" + box.sizeY() + "×" + box.sizeZ();
    }

    // ─── Wand and preview ─────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || !isWand(event.getItem()) || event.getClickedBlock() == null) {
            return;
        }
        if (!drafts.containsKey(event.getPlayer().getUniqueId())) {
            return;
        }
        if (event.getAction() == Action.LEFT_CLICK_BLOCK) {
            event.setCancelled(true);
            setCorner(event.getPlayer(), 1, event.getClickedBlock());
        } else if (event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            event.setCancelled(true);
            setCorner(event.getPlayer(), 2, event.getClickedBlock());
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBreak(BlockBreakEvent event) {
        if (isWand(event.getPlayer().getInventory().getItemInMainHand())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        drafts.remove(event.getPlayer().getUniqueId());
    }

    private void showPreviews() {
        for (Map.Entry<UUID, Draft> entry : drafts.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            Draft draft = entry.getValue();
            if (player == null || player.getWorld() != draft.world) {
                continue;
            }
            Box region = draft.region();
            if (region != null) {
                outline(player, region, REGION);
            }
            Box bounds = draft.customBounds();
            if (bounds != null) {
                outline(player, bounds, BOUNDS);
            }
            for (Location spawn : draft.spawns) {
                for (double dy = 0; dy < 2; dy += 0.5) {
                    player.spawnParticle(Particle.DUST, spawn.getX(), spawn.getY() + dy, spawn.getZ(), 1, 0, 0, 0, 0, SPAWN);
                }
            }
        }
    }

    /** Draws the 12 edges of a box. */
    private static void outline(Player player, Box box, Particle.DustOptions dust) {
        double x1 = box.minX();
        double y1 = box.minY();
        double z1 = box.minZ();
        double x2 = box.maxX() + 1;
        double y2 = box.maxY() + 1;
        double z2 = box.maxZ() + 1;
        double[][] edges = {
                {x1, y1, z1, x2, y1, z1}, {x1, y1, z2, x2, y1, z2}, {x1, y2, z1, x2, y2, z1}, {x1, y2, z2, x2, y2, z2},
                {x1, y1, z1, x1, y1, z2}, {x2, y1, z1, x2, y1, z2}, {x1, y2, z1, x1, y2, z2}, {x2, y2, z1, x2, y2, z2},
                {x1, y1, z1, x1, y2, z1}, {x2, y1, z1, x2, y2, z1}, {x1, y1, z2, x1, y2, z2}, {x2, y1, z2, x2, y2, z2}};
        for (double[] edge : edges) {
            double length = Math.max(Math.abs(edge[3] - edge[0]), Math.max(Math.abs(edge[4] - edge[1]), Math.abs(edge[5] - edge[2])));
            int points = (int) Math.min(MAX_PARTICLES_PER_EDGE, Math.max(1, length));
            for (int i = 0; i <= points; i++) {
                double t = (double) i / points;
                player.spawnParticle(Particle.DUST, edge[0] + (edge[3] - edge[0]) * t, edge[1] + (edge[4] - edge[1]) * t,
                        edge[2] + (edge[5] - edge[2]) * t, 1, 0, 0, 0, 0, dust);
            }
        }
    }
}
