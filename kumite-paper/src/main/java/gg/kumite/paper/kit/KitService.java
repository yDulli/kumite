package gg.kumite.paper.kit;

import gg.kumite.core.kit.Kit;
import gg.kumite.core.kit.KnockbackProfile;
import gg.kumite.core.log.DebugCategory;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.paper.scheduler.PaperScheduler;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import org.bukkit.inventory.ItemStack;

/**
 * All kits. The registry lives on the main thread; files are written on the I/O executor in call order.
 */
public final class KitService {

    private final Path folder;
    private final KitStore store;
    private final Executor io;
    private final PaperScheduler scheduler;
    private final KumiteLogger log;
    private final Map<String, LoadedKit> kits = new TreeMap<>();
    private final Map<String, List<ItemStack>> rooms = new TreeMap<>();
    private Map<String, KnockbackProfile> knockback = Map.of("default", KnockbackProfile.VANILLA);

    public KitService(Path dataFolder, Executor io, PaperScheduler scheduler, KumiteLogger log) {
        this.folder = dataFolder.resolve("kits");
        this.store = new KitStore(folder);
        this.io = io;
        this.scheduler = scheduler;
        this.log = log;
    }

    /**
     * Reads all kit files. Files are read off the main thread; the registry is replaced on the main thread.
     *
     * @return warnings about invalid kit files
     */
    public CompletableFuture<List<String>> load() {
        return CompletableFuture.supplyAsync(this::read, io).thenApplyAsync(this::apply, scheduler.syncExecutor());
    }

    /**
     * Reads all kit files on the calling thread. On the very first start (no kits folder yet) the premade kits are
     * installed, so a new server is playable right away. Only for startup, before the server ticks.
     */
    public List<String> loadBlocking() {
        boolean firstStart = Files.notExists(folder);
        List<String> warnings = apply(read());
        if (firstStart) {
            List<String> installed = new ArrayList<>();
            for (LoadedKit kit : DefaultKits.all()) {
                try {
                    store.save(kit);
                    kits.put(kit.id(), kit);
                    installed.add(kit.id());
                } catch (IOException e) {
                    warnings.add("Could not install premade kit " + kit.id() + ": " + e.getMessage());
                }
            }
            log.info("First start: installed " + installed.size() + " premade kit(s): " + String.join(", ", installed));
        }
        return warnings;
    }

    /**
     * Installs every premade kit whose id is not taken. Existing kits are never touched.
     *
     * @return the ids of the installed kits, completed on the main thread once the files are written
     */
    public CompletableFuture<List<String>> installDefaults() {
        List<String> installed = new ArrayList<>();
        List<CompletableFuture<Void>> writes = new ArrayList<>();
        for (LoadedKit kit : DefaultKits.all()) {
            if (!kits.containsKey(kit.id())) {
                kits.put(kit.id(), kit);
                installed.add(kit.id());
                writes.add(write(() -> store.save(kit), "install kit " + kit.id()));
            }
        }
        return CompletableFuture.allOf(writes.toArray(CompletableFuture[]::new))
                .thenApplyAsync(ignored -> installed, scheduler.syncExecutor());
    }

    private LoadResult read() {
        List<String> warnings = new ArrayList<>();
        try {
            return new LoadResult(store.loadAll(warnings), warnings);
        } catch (IOException e) {
            throw new CompletionException(e);
        }
    }

    private List<String> apply(LoadResult result) {
        Map<String, LoadedKit> loaded = new TreeMap<>();
        Map<String, List<ItemStack>> loadedRooms = new TreeMap<>();
        List<String> warnings = new ArrayList<>(result.warnings());
        for (KitStore.RawKit raw : result.kits()) {
            if (raw.room() != null) {
                try {
                    loadedRooms.put(raw.kit().id(), Arrays.stream(ItemStack.deserializeItemsFromBytes(raw.room()))
                            .filter(item -> item != null && !item.isEmpty()).toList());
                } catch (RuntimeException e) {
                    warnings.add("kits/" + raw.kit().id() + ".room could not be read (" + e.getMessage() + "), skipped");
                }
            }
            try {
                loaded.put(raw.kit().id(), raw.items() == null
                        ? LoadedKit.of(raw.kit(), new ItemStack[LoadedKit.SIZE])
                        : LoadedKit.fromBytes(raw.kit(), raw.items()));
            } catch (RuntimeException e) {
                warnings.add("kits/" + raw.kit().id() + ".items could not be read (" + e.getMessage() + "), skipped");
            }
        }
        kits.clear();
        kits.putAll(loaded);
        rooms.clear();
        rooms.putAll(loadedRooms);
        warnings.addAll(checkKnockbackReferences());
        log.debug(DebugCategory.KITS, () -> "Loaded " + kits.size() + " kit(s): " + String.join(", ", kits.keySet()));
        return warnings;
    }

    private record LoadResult(List<KitStore.RawKit> kits, List<String> warnings) {
    }

    /** Replaces the knockback profiles (after a config reload). */
    public void setKnockbackProfiles(Map<String, KnockbackProfile> profiles) {
        this.knockback = Map.copyOf(profiles);
    }

    public Set<String> knockbackProfiles() {
        return knockback.keySet();
    }

    /** A knockback profile by id; unknown ids get the default profile. */
    public KnockbackProfile knockback(String id) {
        KnockbackProfile profile = knockback.get(id);
        return profile != null ? profile : knockback.getOrDefault("default", KnockbackProfile.VANILLA);
    }

    public Optional<LoadedKit> kit(String id) {
        return Optional.ofNullable(kits.get(id));
    }

    /** All kits, sorted by id. */
    public Collection<LoadedKit> kits() {
        return List.copyOf(kits.values());
    }

    public Set<String> ids() {
        return Set.copyOf(kits.keySet());
    }

    /**
     * Creates a kit from an inventory.
     *
     * @throws IllegalArgumentException if the id is taken or invalid
     */
    public CompletableFuture<LoadedKit> create(String id, ItemStack[] contents, String icon) {
        if (kits.containsKey(id)) {
            throw new IllegalArgumentException("Kit " + id + " exists");
        }
        LoadedKit kit = LoadedKit.of(Kit.create(id, icon), contents);
        kits.put(id, kit);
        return write(() -> store.save(kit), "create kit " + id).thenApply(ignored -> kit);
    }

    /** Replaces a kit's items. Existing player layouts become invalid through the new revision. */
    public CompletableFuture<LoadedKit> updateContents(String id, ItemStack[] contents) {
        LoadedKit current = require(id);
        LoadedKit updated = LoadedKit.of(current.kit(), contents);
        kits.put(id, updated);
        return write(() -> store.save(updated), "save kit " + id).thenApply(ignored -> updated);
    }

    /** Replaces a kit's settings (rules, icon, name). */
    public CompletableFuture<LoadedKit> updateSettings(Kit kit) {
        LoadedKit updated = require(kit.id()).withKit(kit);
        kits.put(kit.id(), updated);
        return write(() -> store.saveSettings(kit), "save kit " + kit.id()).thenApply(ignored -> updated);
    }

    /** The kit room's item pool (copies); empty if the kit has none. */
    public List<ItemStack> room(String id) {
        return rooms.getOrDefault(id, List.of()).stream().map(ItemStack::clone).toList();
    }

    /** Replaces the kit room's item pool; an empty list removes it. */
    public CompletableFuture<Void> setRoom(String id, List<ItemStack> items) {
        require(id);
        List<ItemStack> pool = items.stream().filter(item -> item != null && !item.isEmpty()).map(ItemStack::clone).toList();
        byte[] bytes = pool.isEmpty() ? null : ItemStack.serializeItemsAsBytes(pool.toArray(ItemStack[]::new));
        if (pool.isEmpty()) {
            rooms.remove(id);
        } else {
            rooms.put(id, pool);
        }
        return write(() -> store.saveRoom(id, bytes), "save the kit room of " + id);
    }

    public CompletableFuture<Void> delete(String id) {
        require(id);
        kits.remove(id);
        rooms.remove(id);
        return write(() -> store.delete(id), "delete kit " + id);
    }

    private LoadedKit require(String id) {
        LoadedKit kit = kits.get(id);
        if (kit == null) {
            throw new IllegalArgumentException("Unknown kit " + id);
        }
        return kit;
    }

    private List<String> checkKnockbackReferences() {
        List<String> warnings = new ArrayList<>();
        for (LoadedKit kit : kits.values()) {
            if (!knockback.containsKey(kit.kit().rules().knockback())) {
                warnings.add("kits/" + kit.id() + ".yml: knockback profile '" + kit.kit().rules().knockback()
                        + "' does not exist in knockback.yml, 'default' is used");
            }
        }
        return warnings;
    }

    @FunctionalInterface
    private interface IoAction {
        void run() throws IOException;
    }

    private CompletableFuture<Void> write(IoAction action, String description) {
        return CompletableFuture.runAsync(() -> {
            try {
                action.run();
            } catch (IOException e) {
                log.error("Could not " + description + ": " + e.getMessage());
                throw new CompletionException(e);
            }
        }, io);
    }
}
