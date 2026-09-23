package gg.kumite.paper.arena;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.block.Banner;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Sign;
import org.bukkit.block.Skull;
import org.bukkit.block.banner.Pattern;
import org.bukkit.block.banner.PatternType;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;

/**
 * Captures and restores the parts of decorative blocks that are not in their block state: sign text, banner
 * patterns and player head skins. Uses only the Paper API; other block entities (chests, …) keep their block state
 * but not their contents.
 */
final class BlockEntityCodecs {

    static final String SIGN = "sign";
    static final String BANNER = "banner";
    static final String SKULL = "skull";

    private static final GsonComponentSerializer JSON = GsonComponentSerializer.gson();

    private BlockEntityCodecs() {
    }

    /**
     * Runs capture and apply once on a scratch block. The first use of these code paths (text conversion, block
     * entity classes) costs about 50 ms, which would otherwise land in a single tick of the first arena copy.
     */
    static void warmUp(Block scratch) {
        scratch.setBlockData(Material.OAK_SIGN.createBlockData(), false);
        if (scratch.getState(false) instanceof Sign sign) {
            sign.getSide(Side.FRONT).line(0, Component.text("Hajime!"));
            sign.update(true, false);
        }
        capture(scratch.getState(false)).ifPresent(captured -> apply(scratch, captured.type(), captured.data()));
        scratch.setBlockData(Material.WHITE_BANNER.createBlockData(), false);
        if (scratch.getState(false) instanceof Banner banner) {
            banner.setPatterns(List.of(new Pattern(DyeColor.RED, patterns().getOrThrow(NamespacedKey.minecraft("stripe_top")))));
            banner.update(true, false);
        }
        capture(scratch.getState(false)).ifPresent(captured -> apply(scratch, captured.type(), captured.data()));
        scratch.setBlockData(Material.AIR.createBlockData(), false);
    }

    /** Captured data of a block entity: its type id and payload. */
    record Captured(String type, byte[] data) {
    }

    /** Captures a block state, or returns empty if it has nothing worth keeping. Main thread. */
    static Optional<Captured> capture(BlockState state) {
        try {
            if (state instanceof Sign sign) {
                return Optional.of(new Captured(SIGN, write(out -> {
                    out.writeBoolean(sign.isWaxed());
                    for (Side side : new Side[] {Side.FRONT, Side.BACK}) {
                        SignSide signSide = sign.getSide(side);
                        List<Component> lines = signSide.lines();
                        out.writeByte(lines.size());
                        for (Component line : lines) {
                            out.writeUTF(JSON.serialize(line));
                        }
                        out.writeBoolean(signSide.isGlowingText());
                        DyeColor color = signSide.getColor();
                        out.writeUTF(color == null ? "" : color.name());
                    }
                })));
            }
            if (state instanceof Banner banner && !banner.getPatterns().isEmpty()) {
                return Optional.of(new Captured(BANNER, write(out -> {
                    out.writeByte(banner.getPatterns().size());
                    for (Pattern pattern : banner.getPatterns()) {
                        out.writeUTF(pattern.getColor().name());
                        out.writeUTF(patterns().getKeyOrThrow(pattern.getPattern()).toString());
                    }
                })));
            }
            if (state instanceof Skull skull && skull.getPlayerProfile() != null) {
                PlayerProfile profile = skull.getPlayerProfile();
                return Optional.of(new Captured(SKULL, write(out -> {
                    out.writeUTF(profile.getId() == null ? "" : profile.getId().toString());
                    out.writeUTF(profile.getName() == null ? "" : profile.getName());
                    out.writeByte(profile.getProperties().size());
                    for (ProfileProperty property : profile.getProperties()) {
                        out.writeUTF(property.getName());
                        out.writeUTF(property.getValue());
                        out.writeUTF(property.getSignature() == null ? "" : property.getSignature());
                    }
                })));
            }
        } catch (UncheckedIOException e) {
            return Optional.empty();
        }
        return Optional.empty();
    }

    /**
     * Applies captured data to a block that already has the right block state. Main thread.
     *
     * @return whether the data could be applied
     */
    static boolean apply(Block block, String type, byte[] data) {
        BlockState state = block.getState(false);
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data))) {
            switch (type) {
                case SIGN -> {
                    if (!(state instanceof Sign sign)) {
                        return false;
                    }
                    sign.setWaxed(in.readBoolean());
                    for (Side side : new Side[] {Side.FRONT, Side.BACK}) {
                        SignSide signSide = sign.getSide(side);
                        int lines = in.readByte();
                        for (int line = 0; line < lines; line++) {
                            Component text = JSON.deserialize(in.readUTF());
                            if (line < 4) {
                                signSide.line(line, text);
                            }
                        }
                        signSide.setGlowingText(in.readBoolean());
                        String color = in.readUTF();
                        if (!color.isEmpty()) {
                            signSide.setColor(DyeColor.valueOf(color));
                        }
                    }
                }
                case BANNER -> {
                    if (!(state instanceof Banner banner)) {
                        return false;
                    }
                    int count = in.readByte();
                    List<Pattern> patterns = new ArrayList<>(count);
                    for (int i = 0; i < count; i++) {
                        DyeColor color = DyeColor.valueOf(in.readUTF());
                        NamespacedKey key = NamespacedKey.fromString(in.readUTF());
                        PatternType patternType = key == null ? null : patterns().get(key);
                        if (patternType != null) {
                            patterns.add(new Pattern(color, patternType));
                        }
                    }
                    banner.setPatterns(patterns);
                }
                case SKULL -> {
                    if (!(state instanceof Skull skull)) {
                        return false;
                    }
                    String id = in.readUTF();
                    String name = in.readUTF();
                    PlayerProfile profile = Bukkit.createProfile(id.isEmpty() ? null : UUID.fromString(id),
                            name.isEmpty() ? null : name);
                    int count = in.readByte();
                    Set<ProfileProperty> properties = new HashSet<>();
                    for (int i = 0; i < count; i++) {
                        String propertyName = in.readUTF();
                        String value = in.readUTF();
                        String signature = in.readUTF();
                        properties.add(new ProfileProperty(propertyName, value, signature.isEmpty() ? null : signature));
                    }
                    profile.setProperties(properties);
                    skull.setPlayerProfile(profile);
                }
                default -> {
                    return false;
                }
            }
        } catch (IOException | IllegalArgumentException e) {
            return false;
        }
        return state.update(true, false);
    }

    private static Registry<PatternType> patterns() {
        return RegistryAccess.registryAccess().getRegistry(RegistryKey.BANNER_PATTERN);
    }

    @FunctionalInterface
    private interface Writer {
        void write(DataOutputStream out) throws IOException;
    }

    private static byte[] write(Writer writer) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            writer.write(out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }
}
