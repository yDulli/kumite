package gg.kumite.paper.arena;

import com.destroystokyo.paper.event.block.BlockDestroyEvent;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import io.papermc.paper.event.block.BlockBreakBlockEvent;
import java.util.List;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Directional;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockRedstoneEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.block.CauldronLevelChangeEvent;
import org.bukkit.event.block.FluidLevelChangeEvent;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.block.SpongeAbsorbEvent;
import org.bukkit.event.block.TNTPrimeEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.StructureGrowEvent;

/**
 * Guards the arena world and feeds the block journals.
 *
 * <p>In {@code kumite_arenas} a block may only change inside an instance that is currently recording (in a match
 * or an admin test), and players may only place blocks inside its bounds and below its build limit. Every change
 * that is allowed is recorded in the instance's journal, so the reset can restore exactly those blocks. Recording
 * a position that did not really change is harmless (restoring it is a no-op), so all handlers record eagerly.
 */
public final class ArenaListener implements Listener {

    private final ArenaService arenas;
    private final MessageService messages;

    public ArenaListener(ArenaService arenas, MessageService messages) {
        this.arenas = arenas;
        this.messages = messages;
    }

    /** Records a change at the block, or cancels the event if the block is not part of a recording instance. */
    private boolean track(Block block, Cancellable event) {
        World world = block.getWorld();
        if (world != arenas.world()) {
            return true;
        }
        ArenaInstance instance = arenas.instanceAt(world, block.getX(), block.getZ());
        if (instance != null && instance.isRecording() && instance.record(block.getX(), block.getY(), block.getZ())) {
            return true;
        }
        if (event != null) {
            event.setCancelled(true);
        }
        return false;
    }

    private boolean trackColumn(Block block, Cancellable event) {
        if (!track(block, event)) {
            return false;
        }
        if (block.getWorld() == arenas.world()) {
            ArenaInstance instance = arenas.instanceAt(block.getWorld(), block.getX(), block.getZ());
            instance.recordColumn(block.getX(), block.getY(), block.getZ());
        }
        return true;
    }

    private void trackStates(List<BlockState> states, Cancellable event) {
        for (BlockState state : states) {
            if (!track(state.getBlock(), event)) {
                return;
            }
        }
    }

    // ─── Players ──────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        Block block = event.getBlockPlaced();
        if (block.getWorld() != arenas.world()) {
            return;
        }
        ArenaInstance instance = arenas.instanceAt(block.getWorld(), block.getX(), block.getZ());
        if (instance == null || !instance.isRecording() || !instance.canBuild(block.getX(), block.getY(), block.getZ())) {
            event.setCancelled(true);
            messages.send(event.getPlayer(), Message.ARENA_BUILD_DENIED);
            return;
        }
        // Covers both halves of beds and doors (BlockMultiPlaceEvent shares this handler list).
        trackColumn(block, event);
        if (event instanceof BlockMultiPlaceEvent multi) {
            trackStates(multi.getReplacedBlockStates(), event);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        trackColumn(event.getBlock(), event);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent event) {
        Block block = event.getBlock();
        if (block.getWorld() == arenas.world()) {
            ArenaInstance instance = arenas.instanceAt(block.getWorld(), block.getX(), block.getZ());
            if (instance == null || !instance.isRecording()
                    || !instance.canBuild(block.getX(), block.getY(), block.getZ())) {
                event.setCancelled(true);
                messages.send(event.getPlayer(), Message.ARENA_BUILD_DENIED);
                return;
            }
        }
        trackColumn(block, event);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent event) {
        trackColumn(event.getBlock(), event);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (block == null || block.getWorld() != arenas.world()) {
            return;
        }
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK || event.getAction() == Action.PHYSICAL) {
            // Doors, trapdoors, levers, cake, farmland, … change their block state without a dedicated event.
            ArenaInstance instance = arenas.instanceAt(block.getWorld(), block.getX(), block.getZ());
            if (instance == null || !instance.isRecording() || !instance.managedBox().contains(block.getX(), block.getY(), block.getZ())) {
                event.setUseInteractedBlock(Event.Result.DENY);
                return;
            }
            instance.recordColumn(block.getX(), block.getY(), block.getZ());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSign(SignChangeEvent event) {
        track(event.getBlock(), event);
    }

    // ─── Explosions and fire ──────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        if (event.getLocation().getWorld() == arenas.world()) {
            event.blockList().removeIf(block -> !trackColumn(block, null));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        if (event.getBlock().getWorld() == arenas.world()) {
            track(event.getBlock(), null);
            event.blockList().removeIf(block -> !trackColumn(block, null));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPrime(TNTPrimeEvent event) {
        track(event.getBlock(), event);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent event) {
        track(event.getBlock(), event);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent event) {
        trackColumn(event.getBlock(), event);
    }

    // ─── Liquids, physics and natural changes ─────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFlow(BlockFromToEvent event) {
        trackColumn(event.getToBlock(), event);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFluidLevel(FluidLevelChangeEvent event) {
        track(event.getBlock(), event);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onForm(BlockFormEvent event) {
        track(event.getBlock(), event);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpread(BlockSpreadEvent event) {
        track(event.getBlock(), event);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFade(BlockFadeEvent event) {
        trackColumn(event.getBlock(), event);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDecay(LeavesDecayEvent event) {
        track(event.getBlock(), event);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDestroy(BlockDestroyEvent event) {
        trackColumn(event.getBlock(), event);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onBreakByBlock(BlockBreakBlockEvent event) {
        track(event.getBlock(), null);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityChangeBlock(EntityChangeBlockEvent event) {
        trackColumn(event.getBlock(), event);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        trackPiston(event.getBlock(), event.getBlocks(), event.getDirection(), event);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        trackPiston(event.getBlock(), event.getBlocks(), event.getDirection(), event);
    }

    private void trackPiston(Block piston, List<Block> moved, BlockFace direction, Cancellable event) {
        if (!track(piston, event) || !track(piston.getRelative(direction), event)) {
            return;
        }
        for (Block block : moved) {
            if (!track(block, event) || !track(block.getRelative(direction), event)) {
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onGrow(BlockGrowEvent event) {
        track(event.getBlock(), event);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onStructureGrow(StructureGrowEvent event) {
        if (event.getWorld() == arenas.world()) {
            trackStates(event.getBlocks(), event);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFertilize(BlockFertilizeEvent event) {
        track(event.getBlock(), event);
        trackStates(event.getBlocks(), event);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSponge(SpongeAbsorbEvent event) {
        track(event.getBlock(), event);
        trackStates(event.getBlocks(), event);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent event) {
        Block block = event.getBlock();
        if (block.getWorld() == arenas.world() && block.getBlockData() instanceof Directional directional) {
            trackColumn(block.getRelative(directional.getFacing()), event);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCauldron(CauldronLevelChangeEvent event) {
        track(event.getBlock(), event);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRedstone(BlockRedstoneEvent event) {
        track(event.getBlock(), null);
    }

    // ─── Mobs ─────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        if (event.getLocation().getWorld() == arenas.world()
                && event.getSpawnReason() != CreatureSpawnEvent.SpawnReason.CUSTOM) {
            event.setCancelled(true);
        }
    }
}
