package gg.kumite.paper.arena;

import gg.kumite.core.arena.ArenaTemplate;
import gg.kumite.core.arena.Box;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;

/**
 * An arena ready to be copied: its settings, its template and the template's palette resolved to block data.
 * Immutable.
 */
public final class LoadedArena {

    private static final BlockData AIR = Material.AIR.createBlockData();

    private final ArenaDefinition definition;
    private final ArenaTemplate template;
    private final BlockData[] palette;
    private final Map<Integer, ArenaTemplate.BlockEntity> blockEntities = new HashMap<>();
    private final Box managedBox;
    private final int unknownStates;

    private LoadedArena(ArenaDefinition definition, ArenaTemplate template, BlockData[] palette, int unknownStates) {
        this.definition = definition;
        this.template = template;
        this.palette = palette;
        this.unknownStates = unknownStates;
        for (ArenaTemplate.BlockEntity entity : template.blockEntities()) {
            blockEntities.put(template.index(entity.x(), entity.y(), entity.z()), entity);
        }
        Box templateBox = new Box(0, 0, 0, template.sizeX() - 1, template.sizeY() - 1, template.sizeZ() - 1);
        this.managedBox = templateBox.union(definition.bounds());
    }

    /**
     * Resolves the template's palette. Block states this server does not know (e.g. from a newer Minecraft
     * version) become air and are counted in {@link #unknownStates()}. Main thread.
     */
    public static LoadedArena resolve(ArenaDefinition definition, ArenaTemplate template) {
        List<String> states = template.palette();
        BlockData[] palette = new BlockData[states.size()];
        int unknown = 0;
        for (int i = 0; i < states.size(); i++) {
            try {
                palette[i] = Bukkit.createBlockData(states.get(i));
            } catch (IllegalArgumentException e) {
                palette[i] = AIR;
                unknown++;
            }
        }
        return new LoadedArena(definition, template, palette, unknown);
    }

    public LoadedArena withDefinition(ArenaDefinition definition) {
        return new LoadedArena(definition, template, palette, unknownStates);
    }

    public String id() {
        return definition.id();
    }

    public ArenaDefinition definition() {
        return definition;
    }

    public ArenaTemplate template() {
        return template;
    }

    /** Block data at a template-relative position, or air outside the template. */
    public BlockData blockAt(int x, int y, int z) {
        return template.contains(x, y, z) ? palette[template.paletteIndex(x, y, z)] : AIR;
    }

    /** Block data at a linear template index. */
    public BlockData blockAt(int index) {
        return palette[template.paletteIndexAt(index)];
    }

    /** Block entity data at a template-relative position, or {@code null}. */
    public ArenaTemplate.BlockEntity blockEntityAt(int x, int y, int z) {
        return template.contains(x, y, z) ? blockEntities.get(template.index(x, y, z)) : null;
    }

    /**
     * Everything that belongs to an instance relative to its lowest corner: the template plus the bounds. Blocks can
     * only change inside this box; reset and verification cover exactly this box.
     */
    public Box managedBox() {
        return managedBox;
    }

    /** Palette entries this server could not parse (replaced by air). */
    public int unknownStates() {
        return unknownStates;
    }

    static BlockData air() {
        return AIR;
    }
}
