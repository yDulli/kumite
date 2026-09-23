package gg.kumite.core.arena;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;

class ArenaTemplateCodecTest {

    private static final String[] STATES = {
            "minecraft:stone", "minecraft:grass_block[snowy=false]", "minecraft:oak_stairs[facing=east,half=bottom,shape=straight,waterlogged=false]",
            "minecraft:glass", "minecraft:red_wool", "minecraft:water[level=0]", "minecraft:oak_sign[rotation=4,waterlogged=false]"};

    /** A realistic arena: floor, walls, random decoration, a sign and a banner. */
    private static ArenaTemplate sample(long seed) {
        Random random = new Random(seed);
        ArenaTemplate.Builder builder = ArenaTemplate.builder(41, 17, 33);
        for (int x = 0; x < 41; x++) {
            for (int z = 0; z < 33; z++) {
                builder.set(x, 0, z, "minecraft:stone");
                builder.set(x, 1, z, "minecraft:grass_block[snowy=false]");
                if (x == 0 || z == 0 || x == 40 || z == 32) {
                    for (int y = 2; y < 6; y++) {
                        builder.set(x, y, z, "minecraft:glass");
                    }
                }
            }
        }
        for (int i = 0; i < 300; i++) {
            builder.set(random.nextInt(41), 2 + random.nextInt(15), random.nextInt(33), STATES[random.nextInt(STATES.length)]);
        }
        builder.blockEntity(new ArenaTemplate.BlockEntity(5, 2, 5, "sign", "Hajime!".getBytes(StandardCharsets.UTF_8)));
        builder.blockEntity(new ArenaTemplate.BlockEntity(6, 2, 5, "banner", new byte[] {1, 2, 3, 4}));
        return builder.build();
    }

    @Test
    void roundTripKeepsEveryBlockAndBlockEntity() throws IOException {
        ArenaTemplate original = sample(1);

        ArenaTemplate copy = roundTrip(original);

        assertThat(copy.sizeX()).isEqualTo(41);
        assertThat(copy.sizeY()).isEqualTo(17);
        assertThat(copy.sizeZ()).isEqualTo(33);
        assertThat(copy.palette()).isEqualTo(original.palette());
        assertThat(copy.hash()).isEqualTo(original.hash());
        assertThat(copy.blockEntities()).isEqualTo(original.blockEntities());
        for (int y = 0; y < 17; y++) {
            for (int z = 0; z < 33; z++) {
                for (int x = 0; x < 41; x++) {
                    assertThat(copy.blockAt(x, y, z)).isEqualTo(original.blockAt(x, y, z));
                }
            }
        }
    }

    @Test
    void randomTemplatesRoundTrip() throws IOException {
        Random random = new Random(7);
        for (int run = 0; run < 25; run++) {
            int sx = 1 + random.nextInt(40);
            int sy = 1 + random.nextInt(20);
            int sz = 1 + random.nextInt(40);
            ArenaTemplate.Builder builder = ArenaTemplate.builder(sx, sy, sz);
            int blocks = random.nextInt(sx * sy * sz + 1);
            for (int i = 0; i < blocks; i++) {
                builder.set(random.nextInt(sx), random.nextInt(sy), random.nextInt(sz), "minecraft:block_" + random.nextInt(500));
            }
            ArenaTemplate template = builder.build();

            ArenaTemplate copy = roundTrip(template);

            assertThat(copy.hash()).isEqualTo(template.hash());
            for (int i = 0; i < template.volume(); i++) {
                assertThat(copy.paletteIndexAt(i)).isEqualTo(template.paletteIndexAt(i));
            }
        }
    }

    @Test
    void isCompactForTypicalArenas() throws IOException {
        ArenaTemplate template = sample(3);

        byte[] encoded = encode(template);

        // 22,000+ blocks in well under 2 KB.
        assertThat(template.volume()).isGreaterThan(20_000);
        assertThat(encoded.length).isLessThan(2_048);
    }

    @Test
    void hashChangesWhenASingleBlockChanges() {
        ArenaTemplate a = ArenaTemplate.builder(4, 4, 4).set(1, 1, 1, "minecraft:stone").build();
        ArenaTemplate b = ArenaTemplate.builder(4, 4, 4).set(1, 1, 2, "minecraft:stone").build();
        ArenaTemplate c = ArenaTemplate.builder(4, 4, 4).set(1, 1, 1, "minecraft:stone").build();

        assertThat(a.hash()).isNotEqualTo(b.hash()).isEqualTo(c.hash());
    }

    @Test
    void rejectsForeignDataUnknownVersionsTruncationAndCorruption() throws IOException {
        byte[] valid = encode(sample(5));

        assertThatThrownBy(() -> decode("PK\u0003\u0004 not ours".getBytes(StandardCharsets.ISO_8859_1)))
                .hasMessage("Not a Kumite arena template");

        byte[] future = valid.clone();
        future[4] = 9;
        assertThatThrownBy(() -> decode(future)).hasMessageContaining("Unsupported template format version 9");

        byte[] truncated = Arrays.copyOf(valid, valid.length / 2);
        assertThatThrownBy(() -> decode(truncated)).isInstanceOf(IOException.class);

        byte[] corrupted = valid.clone();
        corrupted[valid.length / 2] ^= 0x5A;
        assertThatThrownBy(() -> decode(corrupted)).isInstanceOf(IOException.class);
    }

    @Test
    void enforcesSizeLimits() {
        assertThatThrownBy(() -> ArenaTemplate.builder(0, 1, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ArenaTemplate.builder(1024, 4000, 1024)).hasMessageContaining("more than");
        assertThatThrownBy(() -> ArenaTemplate.builder(2, 2, 2).set(2, 0, 0, "minecraft:stone"))
                .isInstanceOf(IndexOutOfBoundsException.class);
    }

    @Test
    void linearIndexMapsBackToCoordinates() {
        ArenaTemplate template = ArenaTemplate.builder(7, 5, 3).build();
        for (int y = 0; y < 5; y++) {
            for (int z = 0; z < 3; z++) {
                for (int x = 0; x < 7; x++) {
                    int index = template.index(x, y, z);
                    assertThat(new int[] {template.xOf(index), template.yOf(index), template.zOf(index)})
                            .containsExactly(x, y, z);
                }
            }
        }
    }

    private static ArenaTemplate roundTrip(ArenaTemplate template) throws IOException {
        return decode(encode(template));
    }

    private static byte[] encode(ArenaTemplate template) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ArenaTemplateCodec.write(template, out);
        return out.toByteArray();
    }

    private static ArenaTemplate decode(byte[] bytes) throws IOException {
        return ArenaTemplateCodec.read(new ByteArrayInputStream(bytes));
    }
}
