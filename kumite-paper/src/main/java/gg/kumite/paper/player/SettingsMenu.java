package gg.kumite.paper.player;

import static gg.kumite.paper.message.MessageService.component;

import gg.kumite.core.player.PlayerSettings;
import gg.kumite.core.player.PlayerSettings.Toggle;
import gg.kumite.paper.menu.Items;
import gg.kumite.paper.menu.Menu;
import gg.kumite.paper.menu.MenuLayout;
import gg.kumite.paper.menu.MenuSounds.Feedback;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * {@code /settings}: switch personal settings on and off.
 */
final class SettingsMenu extends Menu {

    private static final int[] DEFAULT_SLOTS = {10, 12, 14, 16};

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
        Toggle[] toggles = Toggle.values();
        for (int i = 0; i < toggles.length; i++) {
            Toggle toggle = toggles[i];
            boolean on = current.get(toggle);
            List<Component> text = messages.lines(message(toggle));
            List<Component> state = messages.lines(on ? Message.SETTINGS_ON : Message.SETTINGS_OFF);
            button(layout, toggle.id(), DEFAULT_SLOTS[i], Items.of(icon(toggle, on)).text(text).loreLines(state)
                    .glow(on).build(), click -> {
                        settings.set(click.player(), settings.get(click.player().getUniqueId()).with(toggle, !on));
                        click.feedback(on ? Feedback.TOGGLE_OFF : Feedback.TOGGLE_ON);
                        messages.send(click.player(), Message.SETTINGS_CHANGED, component("setting", text.getFirst()),
                                component("state", messages.render(on ? Message.SETTINGS_STATE_OFF : Message.SETTINGS_STATE_ON)));
                        render();
                    });
        }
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
