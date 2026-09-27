package gg.kumite.paper.arena;

import gg.kumite.core.arena.ArenaPool;
import gg.kumite.core.arena.ArenaTemplate;
import gg.kumite.core.arena.Box;
import gg.kumite.core.arena.SlotGrid;
import gg.kumite.core.log.DebugCategory;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.core.scheduler.TaskHandle;
import gg.kumite.core.scheduler.TickBudget;
import gg.kumite.paper.config.ArenaSettings;
import gg.kumite.paper.scheduler.PaperScheduler;
import java.io.IOException;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.BoundingBox;

/**
 * Arena templates and their instances. Instances live in slots of the void world {@code kumite_arenas}; a slot is
 * built once from its template, handed out for a match, and restored from the journal afterwards so the next match
 * can start instantly. All methods run on the main thread; heavy block work is spread over ticks.
 */
public final class ArenaService {

    /** Outcome of building copies ahead of time. */
    public record BuildReport(int built, long elapsedMillis, long maxTickNanos, long budgetNanos) {
    }

    /** Outcome of a reset. */
    public record ResetReport(int changedBlocks, boolean rebuilt, int verifyDifferences, long elapsedMillis) {
    }

    /** Outcome of a verification. */
    public record VerifyReport(int slot, long checked, int differences, long elapsedMillis) {
    }

    /** No slot is free and the grid is full. */
    public static final class PoolFullException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        PoolFullException() {
            super("All arena instances are in use");
        }
    }

    private final Plugin plugin;
    private final ArenaSettings settings;
    private final Path folder;
    private final ArenaStore store;
    private final Executor io;
    private final PaperScheduler scheduler;
    private final KumiteLogger log;
    private final SlotGrid grid;
    private final ArenaPool pool;
    private final ArenaInstance[] instances;
    private final TickBudget budget = new TickBudget(System::nanoTime);
    private final Map<String, LoadedArena> arenas = new TreeMap<>();
    private World world;
    private TaskHandle tickTask;
    private TaskHandle idleTask;
    /** Set on shutdown: unfinished jobs are cancelled on purpose (the arena world is rebuilt on the next start). */
    private boolean stopping;

    public ArenaService(Plugin plugin, ArenaSettings settings, Path dataFolder, Executor io, PaperScheduler scheduler,
                        KumiteLogger log) {
        this.plugin = plugin;
        this.settings = settings;
        this.folder = dataFolder.resolve("arenas");
        this.store = new ArenaStore(folder);
        this.io = io;
        this.scheduler = scheduler;
        this.log = log;
        int columns = (int) Math.ceil(Math.sqrt(settings.maxInstances()));
        this.grid = new SlotGrid(settings.slotSpacing(), columns, settings.baseY());
        this.pool = new ArenaPool(settings.maxInstances());
        this.instances = new ArenaInstance[settings.maxInstances()];
    }

    /**
     * Creates the arena world and loads all templates. Startup only (blocking file reads are fine before the
     * server ticks).
     *
     * @return warnings about arenas that could not be loaded
     */
    public List<String> start() throws IOException {
        world = ArenaWorld.create(settings);
        // Outside the slot grid (negative coordinates belong to no slot).
        BlockEntityCodecs.warmUp(world.getBlockAt(-64, settings.baseY(), -64));
        long budgetNanos = settings.tickBudget().toNanos();
        tickTask = scheduler.runSyncTimer(() -> {
            if (!log.isDebug(DebugCategory.ARENAS)) {
                budget.tick(budgetNanos);
                return;
            }
            // Debug only: report slow ticks, separating garbage collection pauses from Kumite's own work.
            long gcBefore = gcMillis();
            budget.tick(budgetNanos);
            if (budget.lastTickNanos() > 2 * budgetNanos) {
                long gc = gcMillis() - gcBefore;
                log.debug(DebugCategory.ARENAS, () -> String.format(Locale.ROOT,
                        "Arena work took %.2f ms in one tick (%s), of which %d ms garbage collection",
                        budget.lastTickNanos() / 1e6, budget.lastTickSlowestJob(), gc));
            }
        }, 1, 1);
        if (!settings.idleRelease().isZero()) {
            idleTask = scheduler.runSyncTimer(this::releaseIdle, 20 * 60, 20 * 60);
        }
        boolean firstStart = Files.notExists(folder);
        List<String> warnings = new ArrayList<>();
        for (ArenaStore.RawArena raw : store.loadAll(warnings)) {
            register(raw.definition(), raw.template(), warnings);
        }
        if (firstStart) {
            List<String> installed = new ArrayList<>();
            for (DefaultArenas.Generated arena : DefaultArenas.all()) {
                store.save(arena.definition(), arena.template());
                register(arena.definition(), arena.template(), warnings);
                installed.add(arena.definition().id());
            }
            log.info("First start: installed " + installed.size() + " premade arena(s): " + String.join(", ", installed));
        }
        log.debug(DebugCategory.ARENAS, () -> "Loaded " + arenas.size() + " arena(s): " + String.join(", ", arenas.keySet()));
        hintSmallerSpacing();
        return warnings;
    }

    /** Installations from before M8 keep slot-spacing 1024; with every arena fitting 256 that wastes memory. */
    private void hintSmallerSpacing() {
        int widest = arenas.values().stream().map(LoadedArena::managedBox)
                .mapToInt(box -> Math.max(box.sizeX(), box.sizeZ())).max().orElse(0);
        int suggested = 256;
        if (settings.slotSpacing() > suggested && widest <= suggested - 2 * ArenaSettings.CELL_MARGIN) {
            log.info("Arenas: all arenas fit into arenas.slot-spacing: " + suggested + " (now " + settings.slotSpacing()
                    + "). Close copies share loaded chunks – with many matches at once that saves a lot of memory.");
        }
    }

    /**
     * Installs every premade arena whose id is not taken. Existing arenas are never touched.
     *
     * @return the ids of the installed arenas
     */
    public CompletableFuture<List<String>> installDefaults() {
        List<String> installed = new ArrayList<>();
        List<CompletableFuture<Long>> saves = new ArrayList<>();
        for (DefaultArenas.Generated arena : DefaultArenas.all()) {
            if (!arenas.containsKey(arena.definition().id())) {
                installed.add(arena.definition().id());
                saves.add(save(arena.definition(), arena.template()));
            }
        }
        return CompletableFuture.allOf(saves.toArray(CompletableFuture[]::new)).thenApply(ignored -> installed);
    }

    /**
     * Re-reads all arena files. Arenas whose settings or blocks changed get fresh copies; removed files remove the
     * arena. Files are read off the main thread.
     *
     * @return warnings about arenas that could not be loaded
     */
    public CompletableFuture<List<String>> reload() {
        return CompletableFuture.supplyAsync(() -> {
            List<String> warnings = new ArrayList<>();
            try {
                return new Reloaded(store.loadAll(warnings), warnings);
            } catch (IOException e) {
                throw new CompletionException(e);
            }
        }, io).thenApplyAsync(result -> {
            List<String> warnings = new ArrayList<>(result.warnings());
            Set<String> seen = new HashSet<>();
            for (ArenaStore.RawArena raw : result.arenas()) {
                String id = raw.definition().id();
                seen.add(id);
                LoadedArena current = arenas.get(id);
                if (current != null && current.definition().equals(raw.definition())
                        && current.template().hash().equals(raw.template().hash())) {
                    continue;
                }
                register(raw.definition(), raw.template(), warnings);
                pool.invalidate(id);
                warm(id, settings.warmInstances());
            }
            for (String id : List.copyOf(arenas.keySet())) {
                if (!seen.contains(id)) {
                    arenas.remove(id);
                    pool.invalidate(id);
                }
            }
            return warnings;
        }, scheduler.syncExecutor());
    }

    private record Reloaded(List<ArenaStore.RawArena> arenas, List<String> warnings) {
    }

    /** Builds the configured number of ready copies of every arena. */
    public void warmAll() {
        for (String id : arenas.keySet()) {
            warm(id, settings.warmInstances());
        }
    }

    /** Stops all work and unloads the arena world without saving. Players must have left it before. */
    public void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
        }
        if (idleTask != null) {
            idleTask.cancel();
        }
        stopping = true;
        budget.cancelAll();
        if (world != null) {
            World fallback = Bukkit.getWorlds().getFirst();
            for (Player player : world.getPlayers()) {
                player.teleport(fallback.getSpawnLocation());
            }
            ArenaWorld.unload(world);
        }
    }

    private void register(ArenaDefinition definition, ArenaTemplate template, List<String> warnings) {
        LoadedArena arena = LoadedArena.resolve(definition, template);
        if (arena.unknownStates() > 0) {
            warnings.add("arenas/" + definition.id() + ": " + arena.unknownStates()
                    + " block state(s) are unknown to this server version and were replaced by air");
        }
        Box managed = arena.managedBox();
        int width = Math.max(managed.sizeX(), managed.sizeZ());
        if (width > settings.maxArenaWidth()) {
            warnings.add("arenas/" + definition.id() + " is wider than " + settings.maxArenaWidth()
                    + " blocks (arenas.slot-spacing is too small), skipped");
            return;
        }
        // Players see about one chunk further than the view distance: neighboring copies closer than that show up.
        int viewDistance = settings.viewDistance() > 0 ? settings.viewDistance() : Bukkit.getViewDistance();
        int visible = (viewDistance + 1) * 16;
        if (settings.slotSpacing() - width < visible) {
            warnings.add("arenas/" + definition.id() + ": copies are only " + (settings.slotSpacing() - width)
                    + " blocks apart, players see about " + visible + " – raise arenas.slot-spacing or lower"
                    + " arenas.view-distance");
        }
        arenas.put(definition.id(), arena);
    }

    public World world() {
        return world;
    }

    public ArenaSettings settings() {
        return settings;
    }

    public Collection<LoadedArena> arenas() {
        return List.copyOf(arenas.values());
    }

    public Optional<LoadedArena> arena(String id) {
        return Optional.ofNullable(arenas.get(id));
    }

    /** The instance whose slot contains the position, or {@code null}. Hot path: no allocation. */
    public ArenaInstance instanceAt(World world, int x, int z) {
        if (world != this.world) {
            return null;
        }
        int slot = grid.slotAt(x, z);
        return slot < 0 || slot >= instances.length ? null : instances[slot];
    }

    public Optional<ArenaInstance> instance(int slot) {
        return slot >= 0 && slot < instances.length ? Optional.ofNullable(instances[slot]) : Optional.empty();
    }

    public List<ArenaPool.Slot> slots() {
        return pool.slots();
    }

    public long count(String arenaId, ArenaPool.State state) {
        return pool.count(arenaId, state);
    }

    public long maxTickNanos() {
        return budget.maxTickNanos();
    }

    // ─── Templates ────────────────────────────────────────────────────────────

    /**
     * Captures a region of a world as a template. Chunks are loaded asynchronously, snapshots are taken on the main
     * thread within the tick budget, and the template is built off the main thread.
     */
    public CompletableFuture<ArenaTemplate> capture(World source, Box region) {
        List<CompletableFuture<Chunk>> loading = new ArrayList<>();
        for (int cx = region.minX() >> 4; cx <= region.maxX() >> 4; cx++) {
            for (int cz = region.minZ() >> 4; cz <= region.maxZ() >> 4; cz++) {
                loading.add(source.getChunkAtAsync(cx, cz, true));
            }
        }
        CompletableFuture<Void> loaded = CompletableFuture.allOf(loading.toArray(CompletableFuture[]::new));
        return loaded.thenComposeAsync(ignored -> {
            List<Chunk> chunks = loading.stream().map(CompletableFuture::join).toList();
            ArenaJobs.Capture job = new ArenaJobs.Capture(chunks, region, CompletableFuture.completedFuture(null));
            return budget.submit("capture", job).thenApply(stats -> job);
        }, scheduler.syncExecutor()).thenApplyAsync(job -> build(region, job), io);
    }

    private static ArenaTemplate build(Box region, ArenaJobs.Capture job) {
        Map<Long, ChunkSnapshot> snapshots = new HashMap<>();
        for (ChunkSnapshot snapshot : job.snapshots()) {
            snapshots.put(chunkKey(snapshot.getX(), snapshot.getZ()), snapshot);
        }
        ArenaTemplate.Builder builder = ArenaTemplate.builder(region.sizeX(), region.sizeY(), region.sizeZ());
        Map<BlockData, String> names = new HashMap<>();
        for (int y = region.minY(); y <= region.maxY(); y++) {
            for (int z = region.minZ(); z <= region.maxZ(); z++) {
                for (int x = region.minX(); x <= region.maxX(); x++) {
                    ChunkSnapshot snapshot = snapshots.get(chunkKey(x >> 4, z >> 4));
                    BlockData data = snapshot.getBlockData(x & 15, y, z & 15);
                    if (data.getMaterial() == Material.AIR) {
                        continue;
                    }
                    builder.set(x - region.minX(), y - region.minY(), z - region.minZ(),
                            names.computeIfAbsent(data, BlockData::getAsString));
                }
            }
        }
        job.blockEntities().forEach(builder::blockEntity);
        return builder.build();
    }

    /**
     * Stores an arena, replaces a previous version and builds fresh copies. Ready copies of the old version are
     * discarded; copies in use finish their match and are cleared afterwards.
     *
     * @return the block file size in bytes
     */
    public CompletableFuture<Long> save(ArenaDefinition definition, ArenaTemplate template) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return store.save(definition, template);
            } catch (IOException e) {
                throw new CompletionException(e);
            }
        }, io).thenApplyAsync(size -> {
            List<String> warnings = new ArrayList<>();
            register(definition, template, warnings);
            warnings.forEach(log::warn);
            pool.invalidate(definition.id());
            warm(definition.id(), settings.warmInstances());
            return size;
        }, scheduler.syncExecutor());
    }

    /** Deletes an arena. Copies in use finish their match and are cleared afterwards. */
    public CompletableFuture<Void> delete(String id) {
        arenas.remove(id);
        pool.invalidate(id);
        return CompletableFuture.runAsync(() -> {
            try {
                store.delete(id);
            } catch (IOException e) {
                throw new CompletionException(e);
            }
        }, io);
    }

    // ─── Instances ────────────────────────────────────────────────────────────

    /** Builds up to {@code count} spare copies of an arena (never replaces other arenas' copies). */
    public CompletableFuture<BuildReport> warm(String arenaId, int count) {
        LoadedArena arena = arenas.get(arenaId);
        if (arena == null || count <= 0) {
            return CompletableFuture.completedFuture(new BuildReport(0, 0, 0, settings.tickBudget().toNanos()));
        }
        long started = System.nanoTime();
        List<CompletableFuture<TickBudget.Stats>> builds = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ArenaPool.Allocation allocation = pool.allocate(arenaId, arena.template().hash(), false, System.currentTimeMillis());
            if (!(allocation instanceof ArenaPool.Allocation.Build build)) {
                break;
            }
            builds.add(build(build.slot(), arena, build.previousContent() != null));
        }
        return CompletableFuture.allOf(builds.toArray(CompletableFuture[]::new)).handle((ignored, error) -> {
            long maxTick = builds.stream().filter(future -> !future.isCompletedExceptionally())
                    .mapToLong(future -> future.join().maxTickNanos()).max().orElse(0);
            long built = builds.stream().filter(future -> !future.isCompletedExceptionally()).count();
            return new BuildReport((int) built, (System.nanoTime() - started) / 1_000_000, maxTick,
                    settings.tickBudget().toNanos());
        });
    }

    /**
     * Hands out an instance of an arena for a match: a ready copy immediately, otherwise a new copy once it is built.
     * The returned instance records all block changes until {@link #release} is called.
     */
    public CompletableFuture<ArenaInstance> acquire(String arenaId) {
        LoadedArena arena = arenas.get(arenaId);
        if (arena == null) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("Unknown arena " + arenaId));
        }
        ArenaPool.Allocation allocation = pool.allocate(arenaId, arena.template().hash(), true, System.currentTimeMillis());
        return switch (allocation) {
            case ArenaPool.Allocation.Reuse reuse -> {
                ArenaInstance instance = instances[reuse.slot().index()];
                instance.startRecording();
                log.debug(DebugCategory.ARENAS, () -> "Handed out ready slot #" + reuse.slot().index() + " (" + arenaId + ")");
                yield CompletableFuture.completedFuture(instance);
            }
            case ArenaPool.Allocation.Build build -> build(build.slot(), arena, build.previousContent() != null)
                    .thenApply(stats -> {
                        pool.markInUse(build.slot(), System.currentTimeMillis());
                        ArenaInstance instance = instances[build.slot().index()];
                        instance.startRecording();
                        return instance;
                    });
            case ArenaPool.Allocation.Unavailable unavailable -> CompletableFuture.failedFuture(new PoolFullException());
        };
    }

    /**
     * Returns an instance after its match: removes left-over entities and restores the blocks (journal, or a full
     * rebuild after too many changes), then optionally verifies every block against the template.
     */
    public CompletableFuture<ResetReport> release(ArenaInstance instance) {
        ArenaPool.Slot slot = instance.poolSlot();
        pool.markResetting(slot);
        long started = System.nanoTime();
        removeEntities(instance);
        LoadedArena current = arenas.get(instance.arena().id());
        if (current == null || pool.isOutdated(slot, current.template().hash())) {
            // The arena was deleted or re-saved meanwhile: empty the slot instead of restoring the old version.
            instance.stopRecording();
            return budget.submit("clear #" + slot.index(), new ArenaJobs.Clear(world, instance.managedBox(),
                    CompletableFuture.completedFuture(null))).thenApply(stats -> {
                pool.markCleared(slot);
                instances[slot.index()] = null;
                return new ResetReport(0, true, 0, (System.nanoTime() - started) / 1_000_000);
            });
        }
        boolean rebuild = instance.journal().overflowed();
        int journaled = instance.journal().size();
        TickBudget.Job restore = rebuild
                ? new ArenaJobs.Paste(world, instance.arena(), origin(instance), false, CompletableFuture.completedFuture(null))
                : new ArenaJobs.Restore(instance);
        CompletableFuture<TickBudget.Stats> restored = budget.submit("reset #" + slot.index(), restore);
        CompletableFuture<Integer> verified = settings.verifyAfterReset()
                ? restored.thenCompose(stats -> {
                    ArenaJobs.Verify verify = new ArenaJobs.Verify(instance, true);
                    return budget.submit("verify #" + slot.index(), verify).thenApply(ignored -> verify.differences());
                })
                : restored.thenApply(stats -> 0);
        return verified.handle((differences, error) -> {
            instance.stopRecording();
            if (error != null) {
                pool.markBroken(slot);
                if (stopping) {
                    log.debug(DebugCategory.ARENAS, () -> "Reset of slot #" + slot.index() + " cancelled by the shutdown");
                } else {
                    log.error("Resetting arena slot #" + slot.index() + " failed; the slot is disabled until restart", error);
                }
                throw new CompletionException(error);
            }
            if (differences > 0) {
                log.warn("Arena slot #" + slot.index() + " (" + instance.arena().id() + "): " + differences
                        + " block(s) were not journaled and got repaired by the verification");
            }
            pool.markReset(slot, System.currentTimeMillis());
            int changed = rebuild ? -1 : journaled;
            long millis = (System.nanoTime() - started) / 1_000_000;
            log.debug(DebugCategory.ARENAS, () -> "Reset slot #" + slot.index() + " in " + millis + " ms ("
                    + (rebuild ? "rebuilt" : journaled + " journaled block(s)") + ", " + differences + " repaired)");
            return new ResetReport(changed, rebuild, differences, millis);
        });
    }

    /**
     * Restores an instance that is still in use, e.g. between the rounds of a best-of match. The instance keeps
     * recording, so the final reset after the match still covers every change.
     */
    public CompletableFuture<Void> restore(ArenaInstance instance) {
        removeEntities(instance);
        boolean rebuild = instance.journal().overflowed();
        TickBudget.Job job = rebuild
                ? new ArenaJobs.Paste(world, instance.arena(), origin(instance), false, CompletableFuture.completedFuture(null))
                : new ArenaJobs.Restore(instance);
        return budget.submit("round reset #" + instance.slot(), job).thenRun(() -> {
            if (rebuild) {
                instance.journal().clear();
            }
        });
    }

    /** Checks every block of a ready instance against its template and repairs differences. */
    public CompletableFuture<VerifyReport> verify(int slotIndex) {
        ArenaInstance instance = slotIndex >= 0 && slotIndex < instances.length ? instances[slotIndex] : null;
        if (instance == null || instance.poolSlot().state() != ArenaPool.State.READY) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("Slot " + slotIndex + " is not ready"));
        }
        long started = System.nanoTime();
        ArenaJobs.Verify verify = new ArenaJobs.Verify(instance, true);
        return budget.submit("verify #" + slotIndex, verify).thenApply(stats -> new VerifyReport(slotIndex,
                verify.checked(), verify.differences(), (System.nanoTime() - started) / 1_000_000));
    }

    private CompletableFuture<TickBudget.Stats> build(ArenaPool.Slot slot, LoadedArena arena, boolean hasOldContent) {
        ArenaInstance old = instances[slot.index()];
        int[] origin = grid.placement(slot.index(), arena.template().sizeX(), arena.template().sizeZ());
        Box newBox = arena.managedBox().offset(origin[0], origin[1], origin[2]);
        CompletableFuture<Void> chunks = loadChunks(newBox);
        long started = System.nanoTime();
        if (hasOldContent && old != null) {
            budget.submit("clear #" + slot.index(), new ArenaJobs.Clear(world, old.managedBox(), loadChunks(old.managedBox())));
        }
        ArenaJobs.Paste paste = new ArenaJobs.Paste(world, arena, origin, true, chunks);
        return budget.submit("build #" + slot.index(), paste).whenComplete((stats, error) -> {
            if (error != null) {
                pool.markBroken(slot);
                instances[slot.index()] = null;
                if (stopping) {
                    // A server stopped right after starting: the pool was still being built.
                    log.debug(DebugCategory.ARENAS, () -> "Building slot #" + slot.index() + " cancelled by the shutdown");
                } else {
                    log.error("Building arena '" + arena.id() + "' in slot #" + slot.index() + " failed", error);
                }
                return;
            }
            instances[slot.index()] = new ArenaInstance(slot, arena, world, origin, settings.maxJournalEntries());
            pool.markBuilt(slot, System.currentTimeMillis());
            log.debug(DebugCategory.ARENAS, () -> String.format(Locale.ROOT,
                    "Built slot #%d (%s): %d blocks in %d ms over %d ticks, max %.2f ms/tick (budget %.2f ms)",
                    slot.index(), arena.id(), paste.changed(), (System.nanoTime() - started) / 1_000_000,
                    stats.ticks(), stats.maxTickNanos() / 1e6, settings.tickBudget().toNanos() / 1e6));
        });
    }

    /**
     * Gives up ready copies beyond the warm ones that nobody used for a while: their chunk tickets go, so the server
     * can unload them (a copy keeps a ring of chunks in memory, see M8). The slot is rebuilt when needed.
     */
    private void releaseIdle() {
        int released = 0;
        for (ArenaPool.Slot slot : pool.idle(System.currentTimeMillis(), settings.idleRelease().toMillis(),
                settings.warmInstances())) {
            ArenaInstance instance = instances[slot.index()];
            if (instance != null) {
                unloadChunks(instance.managedBox());
            }
            pool.markReleased(slot);
            released++;
        }
        if (released > 0) {
            int count = released;
            log.debug(DebugCategory.ARENAS, () -> "Released " + count + " idle arena cop" + (count == 1 ? "y" : "ies"));
        }
    }

    /** Removes the plugin tickets of a world box (the counterpart of {@link #loadChunks}). */
    private void unloadChunks(Box box) {
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
                world.removePluginChunkTicket(cx, cz, plugin);
            }
        }
    }

    /** Loads the chunks of a world box asynchronously and keeps them loaded with a plugin ticket. */
    private CompletableFuture<Void> loadChunks(Box box) {
        List<CompletableFuture<Chunk>> futures = new ArrayList<>();
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
                futures.add(world.getChunkAtAsync(cx, cz, true).thenApply(chunk -> {
                    chunk.addPluginChunkTicket(plugin);
                    return chunk;
                }));
            }
        }
        return CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new));
    }

    private void removeEntities(ArenaInstance instance) {
        Box box = instance.managedBox().expand(16);
        BoundingBox bounds = new BoundingBox(box.minX(), box.minY(), box.minZ(), box.maxX() + 1, box.maxY() + 1, box.maxZ() + 1);
        for (Entity entity : world.getNearbyEntities(bounds)) {
            if (!(entity instanceof Player)) {
                entity.remove();
            }
        }
    }

    private static long gcMillis() {
        long total = 0;
        for (GarbageCollectorMXBean collector : ManagementFactory.getGarbageCollectorMXBeans()) {
            total += Math.max(0, collector.getCollectionTime());
        }
        return total;
    }

    private static int[] origin(ArenaInstance instance) {
        return new int[] {instance.originX(), instance.originY(), instance.originZ()};
    }

    private static long chunkKey(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }
}
