package gg.kumite.core.arena;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Kumite's compact, versioned arena template format ({@code .blocks} files).
 *
 * <pre>
 * "KMTA"            magic (4 bytes, uncompressed)
 * u8                format version (currently 1)
 * gzip {
 *   varint ×3       size x, y, z
 *   varint          palette size, then per entry: string (varint length + UTF-8)
 *   (varint, varint)* runs of (palette index, run length) covering every block in y → z → x order
 *   varint          block entity count, then per entry: varint x, y, z, string type, varint length, bytes
 *   string          content hash, verified on read
 * }
 * </pre>
 * Arenas are mostly air and large uniform areas, so run-length encoding before compression keeps files small
 * and loading fast.
 */
public final class ArenaTemplateCodec {

    public static final int FORMAT_VERSION = 1;
    private static final byte[] MAGIC = {'K', 'M', 'T', 'A'};
    private static final int MAX_STRING_BYTES = 32 * 1024;
    private static final int MAX_BLOCK_ENTITY_BYTES = 1024 * 1024;

    private ArenaTemplateCodec() {
    }

    public static void write(ArenaTemplate template, OutputStream target) throws IOException {
        target.write(MAGIC);
        target.write(FORMAT_VERSION);
        GZIPOutputStream gzip = new GZIPOutputStream(target, 64 * 1024);
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(gzip, 64 * 1024));
        writeVarInt(out, template.sizeX());
        writeVarInt(out, template.sizeY());
        writeVarInt(out, template.sizeZ());
        writeVarInt(out, template.palette().size());
        for (String state : template.palette()) {
            writeString(out, state);
        }
        char[] blocks = template.rawBlocks();
        int index = 0;
        while (index < blocks.length) {
            char value = blocks[index];
            int run = 1;
            while (index + run < blocks.length && blocks[index + run] == value) {
                run++;
            }
            writeVarInt(out, value);
            writeVarInt(out, run);
            index += run;
        }
        writeVarInt(out, template.blockEntities().size());
        for (ArenaTemplate.BlockEntity entity : template.blockEntities()) {
            writeVarInt(out, entity.x());
            writeVarInt(out, entity.y());
            writeVarInt(out, entity.z());
            writeString(out, entity.type());
            byte[] data = entity.data();
            writeVarInt(out, data.length);
            out.write(data);
        }
        writeString(out, template.hash());
        out.flush();
        gzip.finish();
    }

    /**
     * Reads a template.
     *
     * @throws IOException if the data is not a Kumite template, uses an unknown format version, is truncated or
     *                     fails the integrity check
     */
    public static ArenaTemplate read(InputStream source) throws IOException {
        byte[] magic = source.readNBytes(MAGIC.length);
        for (int i = 0; i < MAGIC.length; i++) {
            if (magic.length != MAGIC.length || magic[i] != MAGIC[i]) {
                throw new IOException("Not a Kumite arena template");
            }
        }
        int version = source.read();
        if (version != FORMAT_VERSION) {
            throw new IOException("Unsupported template format version " + version + " (this build reads "
                    + FORMAT_VERSION + ")");
        }
        DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(source, 64 * 1024), 64 * 1024));
        try {
            int sizeX = readVarInt(in);
            int sizeY = readVarInt(in);
            int sizeZ = readVarInt(in);
            try {
                ArenaTemplate.checkSize(sizeX, sizeY, sizeZ);
            } catch (IllegalArgumentException e) {
                throw new IOException(e.getMessage(), e);
            }
            int paletteSize = readVarInt(in);
            if (paletteSize < 1 || paletteSize > Character.MAX_VALUE) {
                throw new IOException("Invalid palette size " + paletteSize);
            }
            List<String> palette = new ArrayList<>(paletteSize);
            for (int i = 0; i < paletteSize; i++) {
                palette.add(readString(in));
            }
            char[] blocks = new char[sizeX * sizeY * sizeZ];
            int filled = 0;
            while (filled < blocks.length) {
                int value = readVarInt(in);
                int run = readVarInt(in);
                if (value >= paletteSize || run < 1 || run > blocks.length - filled) {
                    throw new IOException("Corrupt block data at block " + filled);
                }
                Arrays.fill(blocks, filled, filled + run, (char) value);
                filled += run;
            }
            int entityCount = readVarInt(in);
            if (entityCount < 0 || entityCount > blocks.length) {
                throw new IOException("Invalid block entity count " + entityCount);
            }
            List<ArenaTemplate.BlockEntity> entities = new ArrayList<>(entityCount);
            for (int i = 0; i < entityCount; i++) {
                int x = readVarInt(in);
                int y = readVarInt(in);
                int z = readVarInt(in);
                String type = readString(in);
                int length = readVarInt(in);
                if (length < 0 || length > MAX_BLOCK_ENTITY_BYTES) {
                    throw new IOException("Invalid block entity size " + length);
                }
                entities.add(new ArenaTemplate.BlockEntity(x, y, z, type, readExactly(in, length)));
            }
            String expectedHash = readString(in);
            ArenaTemplate template;
            try {
                template = new ArenaTemplate(sizeX, sizeY, sizeZ, palette, blocks, entities);
            } catch (IllegalArgumentException e) {
                throw new IOException("Corrupt template: " + e.getMessage(), e);
            }
            if (!template.hash().equals(expectedHash)) {
                throw new IOException("Template is damaged (checksum mismatch)");
            }
            return template;
        } catch (EOFException e) {
            throw new IOException("Template file is truncated", e);
        }
    }

    private static void writeVarInt(DataOutputStream out, int value) throws IOException {
        while ((value & ~0x7F) != 0) {
            out.writeByte((value & 0x7F) | 0x80);
            value >>>= 7;
        }
        out.writeByte(value);
    }

    private static int readVarInt(DataInputStream in) throws IOException {
        int value = 0;
        for (int shift = 0; shift < 35; shift += 7) {
            byte b = in.readByte();
            value |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) {
                return value;
            }
        }
        throw new IOException("VarInt too long");
    }

    private static byte[] readExactly(DataInputStream in, int length) throws IOException {
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        return bytes;
    }

    private static void writeString(DataOutputStream out, String value) throws IOException {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        writeVarInt(out, bytes.length);
        out.write(bytes);
    }

    private static String readString(DataInputStream in) throws IOException {
        int length = readVarInt(in);
        if (length < 0 || length > MAX_STRING_BYTES) {
            throw new IOException("Invalid string length " + length);
        }
        return new String(readExactly(in, length), StandardCharsets.UTF_8);
    }
}
