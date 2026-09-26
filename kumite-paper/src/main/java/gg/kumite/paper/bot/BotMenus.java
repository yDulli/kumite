package gg.kumite.paper.bot;

import static gg.kumite.paper.message.MessageService.component;
import static gg.kumite.paper.message.MessageService.formatted;
import static gg.kumite.paper.message.MessageService.placeholder;

import gg.kumite.core.bot.BotDifficulty;
import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.menu.Items;
import gg.kumite.paper.menu.Menu;
import gg.kumite.paper.menu.MenuLayout;
import gg.kumite.paper.menu.MenuLayouts;
import gg.kumite.paper.menu.MenuSounds.Feedback;
import gg.kumite.paper.menu.PlayTabs;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import java.util.List;
import java.util.Locale;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * {@code /bot}: choose how hard the bot fights, then the kit.
 */
public final class BotMenus {

    private final BotService bots;
    private final MessageService messages;
    private final MenuLayouts menus;

    public BotMenus(BotService bots, MessageService messages, MenuLayouts menus) {
        this.bots = bots;
        this.messages = messages;
        this.menus = menus;
    }

    public void open(Player player) {
        if (!bots.settings().enabled()) {
            messages.send(player, Message.BOT_DISABLED);
            return;
        }
        new DifficultyMenu().open(player);
    }

    public void openKits(Player player, BotDifficulty difficulty) {
        new KitMenu(difficulty).open(player);
    }

    private static Material icon(BotDifficulty difficulty) {
        return switch (difficulty.id()) {
            case "easy" -> Material.WOODEN_SWORD;
            case "medium" -> Material.IRON_SWORD;
            case "hard" -> Material.DIAMOND_SWORD;
            case "expert" -> Material.NETHERITE_SWORD;
            default -> Material.STONE_SWORD;
        };
    }

    private final class DifficultyMenu extends Menu {

        private final MenuLayout layout;

        DifficultyMenu() {
            super(menus.get("bot").rows(bots.settings().difficulties().size(), "difficulties"),
                    messages.render(Message.BOT_MENU_TITLE));
            this.layout = menus.get("bot");
        }

        @Override
        protected void render() {
            clear();
            item(layout, "info", 4, Items.of(Material.ZOMBIE_HEAD).text(messages.lines(Message.BOT_MENU_INFO)).build());
            List<BotDifficulty> difficulties = List.copyOf(bots.settings().difficulties().values());
            List<Integer> slots = layout.content("difficulties", difficulties.size(), size());
            for (int i = 0; i < slots.size(); i++) {
                BotDifficulty difficulty = difficulties.get(i);
                button(slots.get(i), Items.of(icon(difficulty)).text(messages.lines(Message.BOT_MENU_DIFFICULTY,
                        component("difficulty", bots.difficultyName(difficulty)),
                        placeholder("reach", String.format(Locale.ROOT, "%.1f", difficulty.reach())),
                        placeholder("cps", String.format(Locale.ROOT, "%.0f", difficulty.hitsPerSecond())),
                        placeholder("accuracy", Math.round(difficulty.accuracy() * 100)),
                        component("heals", messages.render(difficulty.healAt() > 0 ? Message.SETTINGS_STATE_ON
                                : Message.SETTINGS_STATE_OFF)))).build(), click -> {
                            click.feedback(Feedback.NAVIGATE);
                            new KitMenu(difficulty).open(click.player());
                        });
            }
            PlayTabs.render(layout, messages, PlayTabs.Tab.BOT, size(), this::button);
            fill(layout);
        }
    }

    private final class KitMenu extends Menu {

        private final BotDifficulty difficulty;
        private final MenuLayout layout;
        private final List<LoadedKit> kits;

        KitMenu(BotDifficulty difficulty) {
            super(menus.get("bot-kits").rows(bots.kits().size(), "kits"), messages.render(Message.BOT_KITS_TITLE,
                    component("difficulty", bots.difficultyName(difficulty))));
            this.difficulty = difficulty;
            this.layout = menus.get("bot-kits");
            this.kits = bots.kits();
        }

        @Override
        protected void render() {
            clear();
            item(layout, "info", 4, Items.of(icon(difficulty)).text(messages.lines(Message.BOT_KITS_INFO,
                    component("difficulty", bots.difficultyName(difficulty)))).build());
            List<Integer> slots = layout.content("kits", kits.size(), size());
            for (int i = 0; i < slots.size(); i++) {
                LoadedKit kit = kits.get(i);
                button(slots.get(i), Items.from(kit.icon()).text(messages.lines(Message.BOT_KITS_KIT,
                        formatted("kit", kit.kit().displayName()),
                        component("difficulty", bots.difficultyName(difficulty)))).build(), click -> {
                            click.feedback(Feedback.SUCCESS);
                            click.player().closeInventory();
                            bots.fight(click.player(), kit, difficulty);
                        });
            }
            button(layout, "back", 49, Items.of(Material.ARROW).text(messages.lines(Message.KIT_PREVIEW_BACK_ICON)).build(),
                    click -> {
                        click.feedback(Feedback.NAVIGATE);
                        new DifficultyMenu().open(click.player());
                    });
            fill(layout);
        }
    }
}
