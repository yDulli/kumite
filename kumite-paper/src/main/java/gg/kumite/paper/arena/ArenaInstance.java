package gg.kumite.paper.arena;

import gg.kumite.core.arena.ArenaPool;
import gg.kumite.core.arena.BlockJournal;
import gg.kumite.core.arena.Box;
import org.bukkit.Location;
import org.bukkit.World;

/**
 * A copy of an arena in one slot of the arena world. While {@linkplain #isRecording() recording}, every block
 * change inside it goes into its journal.
 */
public final class ArenaInstance {

    private final ArenaPool.Slot slot;
    private final LoadedArena arena;
    private final World world;
    private final int originX;
    private final int originY;
    private final int originZ;
    private final Box managed;
    private final Box bounds;
    private final int buildLimit;
    private final BlockJournal journal;
    private boolean recording;

    ArenaInstance(ArenaPool.Slot slot, LoadedArena arena, World world, int[] origin, int journalLimit) {
        this.slot = slot;
        this.arena = arena;
        this.world = world;
        this.originX = origin[0];
        this.originY = origin[1];
        this.originZ = origin[2];
        this.managed = arena.managedBox().offset(originX, originY, originZ);
        this.bounds = arena.definition().bounds().offset(originX, originY, originZ);
        this.buildLimit = originY + arena.definition().buildLimit();
        this.journal = new BlockJournal(journalLimit);
    }

    public int slot() {
        return slot.index();
    }

    ArenaPool.Slot poolSlot() {
        return slot;
    }

    public LoadedArena arena() {
        return arena;
    }

    public World world() {
        return world;
    }

    /** World box the instance may change in (template plus bounds). */
    public Box managedBox() {
        return managed;
    }

    /** World box players may be in. */
    public Box bounds() {
        return bounds;
    }

    /** Spawn point {@code index} (0-based) as a world location. */
    /** Number of spawns of the arena. */
    public int spawnCount() {
        return arena.definition().spawns().size();
    }

    public Location spawn(int index) {
        ArenaDefinition.Spawn spawn = arena.definition().spawns().get(index % arena.definition().spawns().size());
        return new Location(world, originX + spawn.x(), originY + spawn.y(), originZ + spawn.z(), spawn.yaw(),
                spawn.pitch());
    }

    /** Whether players may place a block at the position. */
    public boolean canBuild(int x, int y, int z) {
        return bounds.contains(x, y, z) && y <= buildLimit;
    }

    public boolean isRecording() {
        return recording;
    }

    /** Records a changed block if it is inside the instance. Returns {@code false} for positions outside. */
    public boolean record(int x, int y, int z) {
        if (!managed.contains(x, y, z)) {
            return false;
        }
        journal.record(x, y, z);
        return true;
    }

    /** Like {@link #record} for the block and the ones above and below it. */
    public void recordColumn(int x, int y, int z) {
        if (managed.contains(x, y, z)) {
            record(x, y - 1, z);
            journal.record(x, y, z);
            record(x, y + 1, z);
        }
    }

    BlockJournal journal() {
        return journal;
    }

    int originX() {
        return originX;
    }

    int originY() {
        return originY;
    }

    int originZ() {
        return originZ;
    }

    void startRecording() {
        journal.clear();
        recording = true;
    }

    void stopRecording() {
        recording = false;
        journal.clear();
    }
}
