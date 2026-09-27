package gg.kumite.paper.menu;

import com.destroystokyo.paper.profile.PlayerProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

/**
 * Small builder for menu icons. Names and lore are never italic unless the text asks for it.
 */
public final class Items {

    /** Highest stack size the client shows. */
    private static final int MAX_SHOWN_AMOUNT = 99;

    private final ItemStack item;
    private Component name;
    private final List<Component> lore = new ArrayList<>();
    private boolean glow;

    private Items(ItemStack item) {
        this.item = item;
    }

    public static Items of(Material material) {
        return new Items(new ItemStack(material));
    }

    /**
     * A player head. Online players show their skin right away; for others the head is resolved by the client from
     * the name and id (no blocking profile lookup on the server).
     */
    public static Items head(UUID player, String name) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        Player online = Bukkit.getPlayer(player);
        PlayerProfile profile = online != null ? online.getPlayerProfile() : Bukkit.createProfile(player, name);
        // Offline-mode players have no skin: a profile without textures makes Paper ask Mojang for one, which fails
        // (or is rate-limited) for made-up accounts. Their head stays the default head instead.
        if (profile.hasTextures() || Bukkit.getOnlineMode()) {
            head.editMeta(SkullMeta.class, meta -> meta.setPlayerProfile(profile));
        }
        return new Items(head);
    }

    /** Starts from a copy of an existing item (e.g. a kit icon). */
    public static Items from(ItemStack item) {
        return new Items(item.clone());
    }

    public Items name(Component name) {
        this.name = name;
        return this;
    }

    public Items lore(Component line) {
        lore.add(line);
        return this;
    }

    /** Adds every line of a (possibly multi-line) component as a separate lore line. */
    public Items loreLines(List<Component> lines) {
        lore.addAll(lines);
        return this;
    }

    /** First line becomes the name, further lines the lore (see {@code MessageService#lines}). */
    public Items text(List<Component> lines) {
        if (!lines.isEmpty()) {
            name(lines.getFirst());
            loreLines(lines.subList(1, lines.size()));
        }
        return this;
    }

    public Items glow(boolean glow) {
        this.glow = glow;
        return this;
    }

    /** Shows a number on the icon (1–99), also on items that normally don't stack, like swords. */
    public Items amount(int amount) {
        int shown = Math.clamp(amount, 1, MAX_SHOWN_AMOUNT);
        if (shown > item.getMaxStackSize()) {
            item.editMeta(meta -> meta.setMaxStackSize(MAX_SHOWN_AMOUNT));
        }
        item.setAmount(shown);
        return this;
    }

    public ItemStack build() {
        item.editMeta(meta -> {
            if (name != null) {
                meta.displayName(plain(name));
            }
            if (!lore.isEmpty()) {
                meta.lore(lore.stream().map(Items::plain).toList());
            }
            if (glow) {
                meta.setEnchantmentGlintOverride(true);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
        });
        return item;
    }

    private static Component plain(Component component) {
        return component.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }
}
