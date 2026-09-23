package gg.kumite.paper.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.Collection;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import org.bukkit.entity.Player;

/**
 * Helpers shared by Kumite's commands.
 */
public final class CommandSupport {

    private final MessageService messages;

    public CommandSupport(MessageService messages) {
        this.messages = messages;
    }

    /** Runs the action for a player sender, or tells other senders that only players can do this. */
    public int withPlayer(CommandContext<CommandSourceStack> context, Consumer<Player> action) {
        if (context.getSource().getSender() instanceof Player player) {
            action.accept(player);
            return Command.SINGLE_SUCCESS;
        }
        messages.send(context.getSource().getSender(), Message.GENERAL_PLAYER_ONLY);
        return 0;
    }

    /** Suggests the options that start with what was typed. */
    public static CompletableFuture<Suggestions> suggest(SuggestionsBuilder builder, Collection<String> options) {
        String typed = builder.getRemainingLowerCase();
        options.stream().sorted().filter(option -> option.startsWith(typed)).forEach(builder::suggest);
        return builder.buildFuture();
    }
}
