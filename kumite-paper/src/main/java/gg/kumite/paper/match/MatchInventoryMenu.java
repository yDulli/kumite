package gg.kumite.paper.match;

import static gg.kumite.paper.message.MessageService.placeholder;

import gg.kumite.core.match.CombatStats;
import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.menu.Items;
import gg.kumite.paper.menu.Menu;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

/**
 * A player's inventory at the end of a match (read-only), with their health, food and statistics.
 */
final class MatchInventoryMenu extends Menu {

    private final FinishedMatch.PlayerResult player;
    private final MessageService messages;

    MatchInventoryMenu(FinishedMatch.PlayerResult player, MessageService messages) {
        super(6, messages.render(Message.MATCH_INVENTORY_TITLE, placeholder("name", player.name())));
        this.player = player;
        this.messages = messages;
    }

    @Override
    protected void render() {
        clear();
        ItemStack[] items = player.items() == null ? new ItemStack[LoadedKit.SIZE] : player.items();
        // Rows 0-2: main inventory (slots 9-35), row 3: hotbar (slots 0-8), like the real inventory.
        for (int slot = 9; slot < 36 && slot < items.length; slot++) {
            show(slot - 9, items[slot]);
        }
        for (int slot = 0; slot < 9 && slot < items.length; slot++) {
            show(27 + slot, items[slot]);
        }
        // Row 5: helmet, chestplate, leggings, boots, off-hand, then health and statistics.
        if (items.length > LoadedKit.OFF_HAND) {
            show(45, items[39]);
            show(46, items[38]);
            show(47, items[37]);
            show(48, items[36]);
            show(50, items[LoadedKit.OFF_HAND]);
        }
        item(52, Items.of(Material.GLISTERING_MELON_SLICE).text(messages.lines(Message.MATCH_INVENTORY_STATE,
                placeholder("health", MatchSummary.hearts(player.health())),
                placeholder("food", player.food() < 0 ? "-" : String.valueOf(player.food())),
                placeholder("potionsleft", countSplashPotions(items)))).build());
        CombatStats.Summary stats = player.stats();
        item(53, Items.of(Material.BOOK).text(messages.lines(Message.MATCH_INVENTORY_STATS,
                placeholder("hits", stats.hits()),
                placeholder("combo", stats.longestCombo()),
                placeholder("crits", stats.criticalHits()),
                placeholder("dealt", MatchSummary.hearts(stats.damageDealt())),
                placeholder("taken", MatchSummary.hearts(stats.damageTaken())),
                placeholder("potions", stats.potionsThrown()),
                placeholder("missed", stats.potionsMissed()),
                placeholder("pearls", stats.pearlsThrown()),
                placeholder("gapples", stats.goldenApplesEaten()),
                placeholder("arrows", stats.arrowsShot()),
                placeholder("hit", stats.arrowsHit()))).build());
    }

    private void show(int slot, ItemStack item) {
        if (item != null && !item.isEmpty()) {
            item(slot, item.clone());
        }
    }

    private static int countSplashPotions(ItemStack[] items) {
        int count = 0;
        for (ItemStack item : items) {
            if (item != null && item.getType() == Material.SPLASH_POTION) {
                count += item.getAmount();
            }
        }
        return count;
    }
}
