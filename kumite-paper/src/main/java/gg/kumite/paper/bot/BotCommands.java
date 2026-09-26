package gg.kumite.paper.bot;

import static gg.kumite.paper.message.MessageService.placeholder;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import gg.kumite.core.bot.BotDifficulty;
import gg.kumite.paper.Permissions;
import gg.kumite.paper.command.CommandRegistration;
import gg.kumite.paper.command.CommandSupport;
import gg.kumite.paper.kit.KitService;
import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.Locale;
import org.bukkit.entity.Player;

/**
 * {@code /bot [kit] [difficulty]}: fight a practice bot. Without arguments the menu opens.
 */
public final class BotCommands {

    private final BotService bots;
    private final BotMenus menus;
    private final KitService kits;
    private final MessageService messages;
    private final CommandSupport support;

    public BotCommands(BotService bots, BotMenus menus, KitService kits, MessageService messages) {
        this.bots = bots;
        this.menus = menus;
        this.kits = kits;
        this.messages = messages;
        this.support = new CommandSupport(messages);
    }

    public CommandRegistration command() {
        return new CommandRegistration(Commands.literal("bot")
                .requires(source -> source.getSender().hasPermission(Permissions.USE))
                .executes(context -> support.withPlayer(context, menus::open))
                .then(Commands.argument("kit", StringArgumentType.word())
                        .suggests((context, builder) -> CommandSupport.suggest(builder,
                                bots.kits().stream().map(LoadedKit::id).toList()))
                        .executes(context -> support.withPlayer(context, player -> withKit(context, player,
                                kit -> menus.open(player))))
                        .then(Commands.argument("difficulty", StringArgumentType.word())
                                .suggests((context, builder) -> CommandSupport.suggest(builder,
                                        bots.settings().difficulties().keySet()))
                                .executes(this::fight)))
                .build(), "Fight a practice bot");
    }

    private int fight(CommandContext<CommandSourceStack> context) {
        return support.withPlayer(context, player -> withKit(context, player, kit -> {
            String id = StringArgumentType.getString(context, "difficulty").toLowerCase(Locale.ROOT);
            BotDifficulty difficulty = bots.settings().difficulty(id);
            if (difficulty == null) {
                messages.send(player, Message.BOT_UNKNOWN_DIFFICULTY, placeholder("difficulty", id),
                        placeholder("difficulties", String.join(", ", bots.settings().difficulties().keySet())));
                return;
            }
            bots.fight(player, kit, difficulty);
        }));
    }

    private void withKit(CommandContext<CommandSourceStack> context, Player player,
                         java.util.function.Consumer<LoadedKit> action) {
        String id = StringArgumentType.getString(context, "kit").toLowerCase(Locale.ROOT);
        LoadedKit kit = kits.kit(id).orElse(null);
        if (kit == null) {
            messages.send(player, Message.KIT_UNKNOWN, placeholder("kit", id),
                    placeholder("kits", String.join(", ", kits.ids().stream().sorted().toList())));
            return;
        }
        action.accept(kit);
    }
}
