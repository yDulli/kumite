package gg.kumite.paper.player;

import gg.kumite.paper.Permissions;
import gg.kumite.paper.command.CommandRegistration;
import gg.kumite.paper.command.CommandSupport;
import gg.kumite.paper.menu.MenuLayouts;
import gg.kumite.paper.message.MessageService;
import io.papermc.paper.command.brigadier.Commands;

/**
 * {@code /settings}: opens the personal settings.
 */
public final class SettingsCommand {

    private final SettingsService settings;
    private final MessageService messages;
    private final MenuLayouts menus;
    private final CommandSupport support;

    public SettingsCommand(SettingsService settings, MessageService messages, MenuLayouts menus) {
        this.settings = settings;
        this.messages = messages;
        this.menus = menus;
        this.support = new CommandSupport(messages);
    }

    public CommandRegistration command() {
        return new CommandRegistration(Commands.literal("settings")
                .requires(source -> source.getSender().hasPermission(Permissions.USE))
                .executes(context -> support.withPlayer(context, player ->
                        new SettingsMenu(settings, messages, menus.get("settings"), player).open(player)))
                .build(), "Change your personal settings");
    }
}
