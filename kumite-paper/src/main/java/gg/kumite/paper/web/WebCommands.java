package gg.kumite.paper.web;

import static gg.kumite.paper.message.MessageService.openUrl;
import static gg.kumite.paper.message.MessageService.placeholder;

import com.mojang.brigadier.arguments.StringArgumentType;
import gg.kumite.core.web.WebInput;
import gg.kumite.paper.Permissions;
import gg.kumite.paper.command.CommandRegistration;
import gg.kumite.paper.command.CommandSupport;
import gg.kumite.paper.config.WebSettings;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import io.papermc.paper.command.brigadier.Commands;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * {@code /profile [player]}: links to the web profile and the player card, if the web pages are public.
 */
public final class WebCommands {

    private final Supplier<WebSettings> settings;
    private final MessageService messages;
    private final CommandSupport support;

    public WebCommands(Supplier<WebSettings> settings, MessageService messages) {
        this.settings = settings;
        this.messages = messages;
        this.support = new CommandSupport(messages);
    }

    public CommandRegistration command() {
        return new CommandRegistration(Commands.literal("profile")
                .requires(source -> source.getSender().hasPermission(Permissions.USE))
                .executes(context -> support.withPlayer(context, player -> links(player, player.getName())))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((context, builder) -> CommandSupport.suggest(builder,
                                Bukkit.getOnlinePlayers().stream().map(Player::getName).toList()))
                        .executes(context -> support.withPlayer(context, player ->
                                links(player, StringArgumentType.getString(context, "player")))))
                .build(), "Links to a web profile and player card");
    }

    private void links(Player player, String name) {
        WebSettings web = settings.get();
        if (!web.enabled() || web.publicUrl().isEmpty()) {
            messages.send(player, Message.PROFILE_UNAVAILABLE);
            return;
        }
        if (!WebInput.isPlayer(name)) {
            messages.send(player, Message.STATS_UNKNOWN_PLAYER, placeholder("player", name));
            return;
        }
        messages.send(player, Message.PROFILE_LINKS, placeholder("player", name),
                openUrl("page", web.publicUrl() + "/player/" + name), openUrl("card", web.publicUrl() + "/card/" + name + ".png"));
    }
}
