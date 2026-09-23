package gg.kumite.paper.arena;

import gg.kumite.core.arena.ArenaTemplate;
import gg.kumite.core.arena.BlockJournal;
import gg.kumite.core.arena.BlockPositions;
import gg.kumite.core.arena.Box;
import gg.kumite.core.scheduler.TickBudget;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;

/**
 * Main-thread block work, split into small steps that stop when the tick's time budget is used up. None of them
 * trigger physics: blocks are set with {@code applyPhysics = false}.
 */
final class ArenaJobs {

    /** Blocks written between two deadline checks. Writing a block costs microseconds, checking the clock nanoseconds. */
    private static final int WRITE_CHECK_INTERVAL = 1;
    /** Blocks compared between two deadline checks (comparing is much cheaper than writing). */
    private static final int READ_CHECK_INTERVAL = 8;

    private ArenaJobs() {
    }

    /** Iterates a box position by position, resumable. */
    private static final class Cursor {
        private final Box box;
        private final long volume;
        private long index;

        Cursor(Box box) {
            this.box = box;
            this.volume = box.volume();
        }

        boolean hasNext() {
            return index < volume;
        }

        /** Advances; afterwards {@link #x()}, {@link #y()}, {@link #z()} hold the position. */
        private int x;
        private int y;
        private int z;

        void next() {
            long i = index++;
            x = box.minX() + (int) (i % box.sizeX());
            z = box.minZ() + (int) ((i / box.sizeX()) % box.sizeZ());
            y = box.minY() + (int) (i / ((long) box.sizeX() * box.sizeZ()));
        }

        int x() {
            return x;
        }

        int y() {
            return y;
        }

        int z() {
            return z;
        }
    }

    /**
     * Copies an arena into the world.
     *
     * <p>{@code fresh}: the area is empty (new or cleared slot), so only non-air template blocks are set.
     * Otherwise every position of the managed box is compared and corrected (full rebuild).
     */
    static final class Paste implements TickBudget.Job {

        private final World world;
        private final LoadedArena arena;
        private final int[] origin;
        private final boolean fresh;
        private final CompletableFuture<?> chunksReady;
        private final Cursor cursor;
        private int changed;

        Paste(World world, LoadedArena arena, int[] origin, boolean fresh, CompletableFuture<?> chunksReady) {
            this.world = world;
            this.arena = arena;
            this.origin = origin;
            this.fresh = fresh;
            this.chunksReady = chunksReady;
            ArenaTemplate template = arena.template();
            this.cursor = new Cursor(fresh
                    ? new Box(0, 0, 0, template.sizeX() - 1, template.sizeY() - 1, template.sizeZ() - 1)
                    : arena.managedBox());
        }

        @Override
        public boolean work(TickBudget.Deadline deadline) {
            if (!chunksReady.isDone()) {
                return false;
            }
            chunksReady.join(); // rethrows a chunk loading failure
            int steps = 0;
            while (cursor.hasNext()) {
                cursor.next();
                BlockData target = arena.blockAt(cursor.x(), cursor.y(), cursor.z());
                if (!fresh || !target.getMaterial().isAir()) {
                    Block block = world.getBlockAt(origin[0] + cursor.x(), origin[1] + cursor.y(), origin[2] + cursor.z());
                    if (fresh || !block.getBlockData().equals(target)) {
                        block.setBlockData(target, false);
                        changed++;
                    }
                }
                if (++steps % WRITE_CHECK_INTERVAL == 0 && deadline.passed()) {
                    return false;
                }
            }
            applyBlockEntities(world, arena, origin);
            return true;
        }

        int changed() {
            return changed;
        }
    }

    /** Sets every non-air block of a box to air (removes an old arena from a slot). */
    static final class Clear implements TickBudget.Job {

        private final World world;
        private final Cursor cursor;
        private final CompletableFuture<?> chunksReady;

        Clear(World world, Box worldBox, CompletableFuture<?> chunksReady) {
            this.world = world;
            this.cursor = new Cursor(worldBox);
            this.chunksReady = chunksReady;
        }

        @Override
        public boolean work(TickBudget.Deadline deadline) {
            if (!chunksReady.isDone()) {
                return false;
            }
            chunksReady.join();
            int steps = 0;
            while (cursor.hasNext()) {
                cursor.next();
                Block block = world.getBlockAt(cursor.x(), cursor.y(), cursor.z());
                if (!block.getType().isAir()) {
                    block.setBlockData(LoadedArena.air(), false);
                }
                if (++steps % WRITE_CHECK_INTERVAL == 0 && deadline.passed()) {
                    return false;
                }
            }
            return true;
        }
    }

    /**
     * Restores every journaled position from the template. Changes that happen while restoring (e.g. lava still
     * flowing) are journaled too and restored in further rounds.
     */
    static final class Restore implements TickBudget.Job {

        private static final int MAX_ROUNDS = 8;

        private final ArenaInstance instance;
        private long[] positions = new long[0];
        private int next;
        private int rounds;
        private int restored;

        Restore(ArenaInstance instance) {
            this.instance = instance;
        }

        @Override
        public boolean work(TickBudget.Deadline deadline) {
            BlockJournal journal = instance.journal();
            LoadedArena arena = instance.arena();
            World world = instance.world();
            int steps = 0;
            while (true) {
                if (next >= positions.length) {
                    if (journal.isEmpty() || rounds >= MAX_ROUNDS) {
                        return true;
                    }
                    positions = journal.toArray();
                    journal.clear();
                    next = 0;
                    rounds++;
                }
                long packed = positions[next++];
                int x = BlockPositions.x(packed);
                int y = BlockPositions.y(packed);
                int z = BlockPositions.z(packed);
                int rx = x - instance.originX();
                int ry = y - instance.originY();
                int rz = z - instance.originZ();
                BlockData target = arena.blockAt(rx, ry, rz);
                Block block = world.getBlockAt(x, y, z);
                if (!block.getBlockData().equals(target)) {
                    block.setBlockData(target, false);
                    restored++;
                }
                ArenaTemplate.BlockEntity entity = arena.blockEntityAt(rx, ry, rz);
                if (entity != null) {
                    BlockEntityCodecs.apply(block, entity.type(), entity.data());
                }
                if (++steps % WRITE_CHECK_INTERVAL == 0 && deadline.passed()) {
                    return false;
                }
            }
        }

        int restored() {
            return restored;
        }
    }

    /** Compares every block of an instance with its template; optionally repairs differences. */
    static final class Verify implements TickBudget.Job {

        private final ArenaInstance instance;
        private final boolean repair;
        private final Cursor cursor;
        private int differences;
        private long checked;

        Verify(ArenaInstance instance, boolean repair) {
            this.instance = instance;
            this.repair = repair;
            this.cursor = new Cursor(instance.arena().managedBox());
        }

        @Override
        public boolean work(TickBudget.Deadline deadline) {
            LoadedArena arena = instance.arena();
            World world = instance.world();
            int steps = 0;
            while (cursor.hasNext()) {
                cursor.next();
                BlockData target = arena.blockAt(cursor.x(), cursor.y(), cursor.z());
                Block block = world.getBlockAt(instance.originX() + cursor.x(), instance.originY() + cursor.y(),
                        instance.originZ() + cursor.z());
                checked++;
                if (!block.getBlockData().equals(target)) {
                    differences++;
                    if (repair) {
                        block.setBlockData(target, false);
                    }
                }
                if (++steps % READ_CHECK_INTERVAL == 0 && deadline.passed()) {
                    return false;
                }
            }
            if (repair) {
                applyBlockEntities(world, arena, new int[] {instance.originX(), instance.originY(), instance.originZ()});
            }
            return true;
        }

        int differences() {
            return differences;
        }

        long checked() {
            return checked;
        }
    }

    /**
     * Main-thread half of capturing a region: takes chunk snapshots and block entity data chunk by chunk. Building
     * the template from the snapshots happens off the main thread.
     */
    static final class Capture implements TickBudget.Job {

        private final List<Chunk> chunks;
        private final Box region;
        private final CompletableFuture<?> chunksReady;
        private final List<ChunkSnapshot> snapshots = new ArrayList<>();
        private final List<ArenaTemplate.BlockEntity> blockEntities = new ArrayList<>();
        private int next;

        Capture(List<Chunk> chunks, Box region, CompletableFuture<?> chunksReady) {
            this.chunks = chunks;
            this.region = region;
            this.chunksReady = chunksReady;
        }

        @Override
        public boolean work(TickBudget.Deadline deadline) {
            if (!chunksReady.isDone()) {
                return false;
            }
            chunksReady.join();
            while (next < chunks.size()) {
                Chunk chunk = chunks.get(next++);
                snapshots.add(chunk.getChunkSnapshot(false, false, false));
                for (BlockState state : chunk.getTileEntities(block -> region.contains(block.getX(), block.getY(),
                        block.getZ()), false)) {
                    BlockEntityCodecs.capture(state).ifPresent(captured -> blockEntities.add(new ArenaTemplate.BlockEntity(
                            state.getX() - region.minX(), state.getY() - region.minY(), state.getZ() - region.minZ(),
                            captured.type(), captured.data())));
                }
                if (deadline.passed()) {
                    return next >= chunks.size();
                }
            }
            return true;
        }

        List<ChunkSnapshot> snapshots() {
            return snapshots;
        }

        List<ArenaTemplate.BlockEntity> blockEntities() {
            return blockEntities;
        }
    }

    private static void applyBlockEntities(World world, LoadedArena arena, int[] origin) {
        for (ArenaTemplate.BlockEntity entity : arena.template().blockEntities()) {
            Block block = world.getBlockAt(origin[0] + entity.x(), origin[1] + entity.y(), origin[2] + entity.z());
            BlockEntityCodecs.apply(block, entity.type(), entity.data());
        }
    }
}
