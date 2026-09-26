package gg.kumite.paper.player;

import static gg.kumite.paper.message.MessageService.component;

import gg.kumite.core.player.PlayerSettings.Toggle;
import gg.kumite.core.player.PlayerSettings;
import gg.kumite.paper.menu.Items;
import gg.kumite.paper.menu.Menu.Click;
import gg.kumite.paper.menu.Menu;
import gg.kumite.paper.menu.MenuLayout;
import gg.kumite.paper.menu.MenuSounds.Feedback;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import java.util.List;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * {@code /settings}: switch personal settings on and off.
 */
final class SettingsMenu extends Menu {

    private static final int[] DEFAULT_SLOTS = {19, 21, 23, 25};

    private final SettingsService settings;
    private final MessageService messages;
    private final MenuLayout layout;
    private final Player viewer;

    SettingsMenu(SettingsService settings, MessageService messages, MenuLayout layout, Player viewer) {
        super(layout.rows(0, "none"), messages.render(Message.SETTINGS_TITLE));
        this.settings = settings;
        this.messages = messages;
        this.layout = layout;
        this.viewer = viewer;
    }

    @Override
    protected void render() {
        clear();
        PlayerSettings current = settings.get(viewer.getUniqueId());
        item(layout, "info", 4, Items.of(Material.COMPARATOR).text(messages.lines(Message.SETTINGS_INFO)).build());
        Toggle[] toggles = Toggle.values();
        for (int i = 0; i < toggles.length; i++) {
            Toggle toggle = toggles[i];
            boolean on = current.get(toggle);
            List<Component> text = messages.lines(message(toggle));
            List<Component> state = messages.lines(on ? Message.SETTINGS_ON : Message.SETTINGS_OFF);
            Consumer<Click> switchIt = click -> {
                settings.set(click.player(), settings.get(click.player().getUniqueId()).with(toggle, !on));
                click.feedback(on ? Feedback.TOGGLE_OFF : Feedback.TOGGLE_ON);
                messages.send(click.player(), Message.SETTINGS_CHANGED, component("setting", text.getFirst()),
                        component("state", messages.render(on ? Message.SETTINGS_STATE_OFF : Message.SETTINGS_STATE_ON)));
                render();
            };
            button(layout, toggle.id(), DEFAULT_SLOTS[i], Items.of(icon(toggle, on)).text(text).loreLines(state)
                    .glow(on).build(), switchIt);
            // The pane below shows the state at a glance and switches too.
            button(layout, toggle.id() + "-state", -1, Items.of(on ? Material.LIME_STAINED_GLASS_PANE
                    : Material.RED_STAINED_GLASS_PANE).text(messages.lines(on ? Message.SETTINGS_PANE_ON
                    : Message.SETTINGS_PANE_OFF)).build(), switchIt);
        }
        button(layout, "back", 49, Items.of(Material.ARROW).text(messages.lines(Message.KIT_PREVIEW_BACK_ICON)).build(),
                click -> {
                    click.feedback(Feedback.NAVIGATE);
                    click.player().performCommand("stats");
                });
        fill(layout);
    }

    private static Message message(Toggle toggle) {
        return switch (toggle) {
            case DUEL_REQUESTS -> Message.SETTINGS_DUEL_REQUESTS;
            case ALLOW_SPECTATORS -> Message.SETTINGS_ALLOW_SPECTATORS;
            case SCOREBOARD -> Message.SETTINGS_SCOREBOARD;
            case SHOW_PLAYERS -> Message.SETTINGS_SHOW_PLAYERS;
        };
    }

    private static Material icon(Toggle toggle, boolean on) {
        if (!on) {
            return Material.GRAY_DYE;
        }
        return switch (toggle) {
            case DUEL_REQUESTS -> Material.IRON_SWORD;
            case ALLOW_SPECTATORS -> Material.ENDER_EYE;
            case SCOREBOARD -> Material.OAK_SIGN;
            case SHOW_PLAYERS -> Material.PLAYER_HEAD;
        };
    }
}
