package gg.kumite.paper.kit;

import gg.kumite.core.kit.KitLayout;
import gg.kumite.core.log.DebugCategory;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.paper.storage.KitLayoutRepository;
import gg.kumite.paper.storage.KitLayoutRepository.StoredLayout;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Players' kit layouts: loaded when they join, cached while online, written through to the database.
 */
public final class KitLayoutService {

    private final KitLayoutRepository repository;
    private final KumiteLogger log;
    private final Map<UUID, Map<String, StoredLayout>> cache = new ConcurrentHashMap<>();

    public KitLayoutService(KitLayoutRepository repository, KumiteLogger log) {
        this.repository = repository;
        this.log = log;
    }

    /** Loads a joining player's layouts in the background. */
    public void load(UUID player) {
        repository.load(player).whenComplete((layouts, error) -> {
            if (error != null) {
                log.warn("Could not load kit layouts of " + player + ": " + error.getMessage());
                return;
            }
            cache.put(player, new ConcurrentHashMap<>(layouts));
            log.debug(DebugCategory.KITS, () -> "Loaded " + layouts.size() + " kit layout(s) of " + player);
        });
    }

    public void unload(UUID player) {
        cache.remove(player);
    }

    /** The player's layout for a kit, if they saved one for the kit's current items. */
    public Optional<KitLayout> layout(UUID player, LoadedKit kit) {
        StoredLayout stored = stored(player, kit.id());
        if (stored == null || stored.items() != null || !stored.revision().equals(kit.revision())) {
            return Optional.empty();
        }
        try {
            KitLayout layout = KitLayout.decode(stored.layout());
            return layout.isValidFor(kit.storage()) ? Optional.of(layout) : Optional.empty();
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /**
     * The player's own arrangement of a kit-room kit (all 41 slots), if they saved one for the kit's current items
     * and it still only holds what the room allows (an admin may have shrunk the pool since).
     */
    public Optional<ItemStack[]> roomItems(UUID player, LoadedKit kit, List<ItemStack> pool) {
        StoredLayout stored = stored(player, kit.id());
        if (stored == null || stored.items() == null || !stored.revision().equals(kit.revision())) {
            return Optional.empty();
        }
        try {
            ItemStack[] storage = ItemStack.deserializeItemsFromBytes(stored.items());
            return KitRooms.allows(kit, pool, storage) ? Optional.of(KitRooms.withStorage(kit, storage)) : Optional.empty();
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    /** What the player gets for a kit: their room arrangement, their layout, or the kit as it is. */
    public ItemStack[] itemsFor(UUID player, LoadedKit kit, List<ItemStack> pool) {
        if (kit.kit().kitRoom()) {
            Optional<ItemStack[]> room = roomItems(player, kit, pool);
            if (room.isPresent()) {
                return room.get();
            }
        }
        return layout(player, kit).map(kit::arranged).orElseGet(kit::contents);
    }

    /** Saves the arrangement of a kit-room kit (36 storage slots, checked by the caller). */
    public CompletableFuture<Void> saveRoom(Player player, LoadedKit kit, ItemStack[] storage) {
        ItemStack[] serializable = new ItemStack[KitLayout.STORAGE_SLOTS];
        for (int slot = 0; slot < serializable.length; slot++) {
            ItemStack item = slot < storage.length ? storage[slot] : null;
            serializable[slot] = item == null || item.isEmpty() ? ItemStack.empty() : item;
        }
        StoredLayout stored = new StoredLayout("room", kit.revision(), ItemStack.serializeItemsAsBytes(serializable));
        cache.computeIfAbsent(player.getUniqueId(), id -> new ConcurrentHashMap<>()).put(kit.id(), stored);
        return repository.save(player.getUniqueId(), player.getName(), kit.id(), stored);
    }

    /** Whether the player saved their own layout or kit-room arrangement for the kit's current items. */
    public boolean hasCustomLayout(UUID player, LoadedKit kit) {
        StoredLayout stored = stored(player, kit.id());
        return stored != null && stored.revision().equals(kit.revision());
    }

    /** Whether the player has a layout that no longer matches the kit (an admin changed its items). */
    public boolean isOutdated(UUID player, LoadedKit kit) {
        StoredLayout stored = stored(player, kit.id());
        return stored != null && !stored.revision().equals(kit.revision());
    }

    /** Saves a layout; a layout equal to the kit's own arrangement is removed instead. */
    public CompletableFuture<Void> save(Player player, LoadedKit kit, KitLayout layout) {
        if (layout.isIdentityFor(kit.storage())) {
            return reset(player, kit);
        }
        StoredLayout stored = new StoredLayout(layout.encode(), kit.revision());
        cache.computeIfAbsent(player.getUniqueId(), id -> new ConcurrentHashMap<>()).put(kit.id(), stored);
        return repository.save(player.getUniqueId(), player.getName(), kit.id(), stored);
    }

    /** Back to the kit's own arrangement. */
    public CompletableFuture<Void> reset(Player player, LoadedKit kit) {
        Map<String, StoredLayout> layouts = cache.get(player.getUniqueId());
        if (layouts != null) {
            layouts.remove(kit.id());
        }
        return repository.delete(player.getUniqueId(), kit.id());
    }

    /** Forgets all layouts of a deleted kit. */
    public CompletableFuture<Void> deleteKit(String kitId) {
        cache.values().forEach(layouts -> layouts.remove(kitId));
        return repository.deleteKit(kitId);
    }

    private StoredLayout stored(UUID player, String kitId) {
        Map<String, StoredLayout> layouts = cache.get(player);
        return layouts == null ? null : layouts.get(kitId);
    }
}
