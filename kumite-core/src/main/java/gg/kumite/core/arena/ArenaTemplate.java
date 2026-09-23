package gg.kumite.core.arena;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * The blocks of an arena: a palette of block states (as block-data strings such as
 * {@code minecraft:oak_stairs[facing=east,half=bottom]}) plus one palette index per block. Immutable.
 *
 * <p>Blocks are stored in {@code y → z → x} order. Palette index 0 is always air.
 */
public final class ArenaTemplate {

    public static final String AIR = "minecraft:air";
    /** Largest supported template edge along x/z and y. */
    public static final int MAX_HORIZONTAL = 1024;
    public static final int MAX_VERTICAL = 4064;
    /** Largest supported number of blocks (2^25, e.g. 256 × 512 × 256), keeps memory per template bounded. */
    public static final long MAX_VOLUME = 1L << 25;

    private final int sizeX;
    private final int sizeY;
    private final int sizeZ;
    private final List<String> palette;
    private final char[] blocks;
    private final List<BlockEntity> blockEntities;
    private final String hash;

    /**
     * Extra data of a block that is more than its state (sign text, banner patterns, player heads).
     *
     * @param x    template-relative x
     * @param y    template-relative y
     * @param z    template-relative z
     * @param type handler id, e.g. {@code sign}
     * @param data handler-specific payload
     */
    public record BlockEntity(int x, int y, int z, String type, byte[] data) {

        public BlockEntity {
            data = data.clone();
        }

        @Override
        public byte[] data() {
            return data.clone();
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof BlockEntity entity && x == entity.x && y == entity.y && z == entity.z
                    && type.equals(entity.type) && Arrays.equals(data, entity.data);
        }

        @Override
        public int hashCode() {
            return 31 * (31 * (31 * (31 * x + y) + z) + type.hashCode()) + Arrays.hashCode(data);
        }

        @Override
        public String toString() {
            return "BlockEntity[" + x + "," + y + "," + z + " " + type + " " + data.length + " bytes]";
        }
    }

    ArenaTemplate(int sizeX, int sizeY, int sizeZ, List<String> palette, char[] blocks, List<BlockEntity> blockEntities) {
        checkSize(sizeX, sizeY, sizeZ);
        if (palette.isEmpty() || !palette.getFirst().equals(AIR)) {
            throw new IllegalArgumentException("Palette index 0 must be air");
        }
        if (blocks.length != sizeX * sizeY * sizeZ) {
            throw new IllegalArgumentException("Expected " + (sizeX * sizeY * sizeZ) + " blocks, got " + blocks.length);
        }
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.palette = List.copyOf(palette);
        this.blocks = blocks;
        this.blockEntities = List.copyOf(blockEntities);
        this.hash = computeHash();
    }

    public static Builder builder(int sizeX, int sizeY, int sizeZ) {
        return new Builder(sizeX, sizeY, sizeZ);
    }

    public int sizeX() {
        return sizeX;
    }

    public int sizeY() {
        return sizeY;
    }

    public int sizeZ() {
        return sizeZ;
    }

    public int volume() {
        return blocks.length;
    }

    public List<String> palette() {
        return palette;
    }

    public List<BlockEntity> blockEntities() {
        return blockEntities;
    }

    /** Content hash (hex, 16 chars). Two templates with the same hash have identical blocks. */
    public String hash() {
        return hash;
    }

    /** Palette index at a template-relative position. */
    public int paletteIndex(int x, int y, int z) {
        return blocks[index(x, y, z)];
    }

    /** Palette index at a linear index (see {@link #index(int, int, int)}). */
    public int paletteIndexAt(int index) {
        return blocks[index];
    }

    /** Block-data string at a template-relative position. */
    public String blockAt(int x, int y, int z) {
        return palette.get(paletteIndex(x, y, z));
    }

    public boolean contains(int x, int y, int z) {
        return x >= 0 && y >= 0 && z >= 0 && x < sizeX && y < sizeY && z < sizeZ;
    }

    /** Linear index in {@code y → z → x} order. */
    public int index(int x, int y, int z) {
        return (y * sizeZ + z) * sizeX + x;
    }

    public int xOf(int index) {
        return index % sizeX;
    }

    public int zOf(int index) {
        return (index / sizeX) % sizeZ;
    }

    public int yOf(int index) {
        return index / (sizeX * sizeZ);
    }

    /** Number of non-air blocks. */
    public int solidBlocks() {
        int count = 0;
        for (char block : blocks) {
            if (block != 0) {
                count++;
            }
        }
        return count;
    }

    char[] rawBlocks() {
        return blocks;
    }

    private String computeHash() {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update((sizeX + "x" + sizeY + "x" + sizeZ).getBytes(StandardCharsets.UTF_8));
            for (String state : palette) {
                digest.update(state.getBytes(StandardCharsets.UTF_8));
                digest.update((byte) 0);
            }
            byte[] raw = new byte[blocks.length * 2];
            for (int i = 0; i < blocks.length; i++) {
                raw[i * 2] = (byte) (blocks[i] >> 8);
                raw[i * 2 + 1] = (byte) blocks[i];
            }
            digest.update(raw);
            for (BlockEntity entity : blockEntities) {
                digest.update((entity.x + "," + entity.y + "," + entity.z + "," + entity.type).getBytes(StandardCharsets.UTF_8));
                digest.update(entity.data);
            }
            return HexFormat.of().formatHex(digest.digest(), 0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }

    static void checkSize(int sizeX, int sizeY, int sizeZ) {
        if (sizeX < 1 || sizeZ < 1 || sizeY < 1 || sizeX > MAX_HORIZONTAL || sizeZ > MAX_HORIZONTAL
                || sizeY > MAX_VERTICAL) {
            throw new IllegalArgumentException("Template size " + sizeX + "x" + sizeY + "x" + sizeZ
                    + " is out of range (max " + MAX_HORIZONTAL + "x" + MAX_VERTICAL + "x" + MAX_HORIZONTAL + ")");
        }
        if ((long) sizeX * sizeY * sizeZ > MAX_VOLUME) {
            throw new IllegalArgumentException("Template " + sizeX + "x" + sizeY + "x" + sizeZ + " has more than "
                    + MAX_VOLUME + " blocks");
        }
    }

    /** Collects blocks and builds the palette. Positions not set stay air. */
    public static final class Builder {

        private final int sizeX;
        private final int sizeY;
        private final int sizeZ;
        private final char[] blocks;
        private final List<String> palette = new ArrayList<>(List.of(AIR));
        private final Map<String, Character> indices = new HashMap<>(Map.of(AIR, (char) 0));
        private final List<BlockEntity> blockEntities = new ArrayList<>();

        private Builder(int sizeX, int sizeY, int sizeZ) {
            checkSize(sizeX, sizeY, sizeZ);
            this.sizeX = sizeX;
            this.sizeY = sizeY;
            this.sizeZ = sizeZ;
            this.blocks = new char[sizeX * sizeY * sizeZ];
        }

        /** Sets a block by its block-data string. */
        public Builder set(int x, int y, int z, String blockData) {
            if (x < 0 || y < 0 || z < 0 || x >= sizeX || y >= sizeY || z >= sizeZ) {
                throw new IndexOutOfBoundsException("Outside template: " + x + "," + y + "," + z);
            }
            blocks[(y * sizeZ + z) * sizeX + x] = paletteIndex(blockData);
            return this;
        }

        public Builder blockEntity(BlockEntity entity) {
            blockEntities.add(entity);
            return this;
        }

        public ArenaTemplate build() {
            return new ArenaTemplate(sizeX, sizeY, sizeZ, palette, blocks.clone(), blockEntities);
        }

        private char paletteIndex(String blockData) {
            Character index = indices.get(blockData);
            if (index != null) {
                return index;
            }
            if (palette.size() >= Character.MAX_VALUE) {
                throw new IllegalStateException("Too many different block states (max " + (int) Character.MAX_VALUE + ")");
            }
            char next = (char) palette.size();
            palette.add(blockData);
            indices.put(blockData, next);
            return next;
        }
    }
}
