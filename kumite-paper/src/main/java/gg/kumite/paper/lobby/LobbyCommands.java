package gg.kumite.paper.lobby;

import static gg.kumite.paper.message.MessageService.placeholder;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.paper.command.CommandSupport;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.Locale;
import org.bukkit.Location;

/**
 * {@code /kumite setlobby}: the lobby is where the admin stands, looking where they look.
 */
public final class LobbyCommands {

    private final LobbyService lobby;
    private final MessageService messages;
    private final KumiteLogger log;
    private final CommandSupport support;

    public LobbyCommands(LobbyService lobby, MessageService messages, KumiteLogger log) {
        this.lobby = lobby;
        this.messages = messages;
        this.log = log;
        this.support = new CommandSupport(messages);
    }

    public LiteralArgumentBuilder<CommandSourceStack> admin() {
        return Commands.literal("setlobby").executes(context -> support.withPlayer(context, player -> {
            Location location = player.getLocation();
            lobby.set(location);
            log.info(player.getName() + " set the lobby to " + location.getWorld().getName() + " "
                    + String.format(Locale.ROOT, "%.1f %.1f %.1f", location.getX(), location.getY(), location.getZ()));
            messages.send(player, Message.ADMIN_LOBBY_SET, placeholder("world", location.getWorld().getName()),
                    placeholder("x", location.getBlockX()), placeholder("y", location.getBlockY()),
                    placeholder("z", location.getBlockZ()));
        }));
    }
}
