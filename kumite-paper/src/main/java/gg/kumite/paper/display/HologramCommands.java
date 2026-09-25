package gg.kumite.paper.display;

import static gg.kumite.paper.message.MessageService.placeholder;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.paper.command.CommandSupport;
import gg.kumite.paper.kit.KitService;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.Locale;
import java.util.function.Consumer;
import org.bukkit.command.CommandSender;

/**
 * {@code /kumite hologram create|move|delete|list}: leaderboard holograms at the admin's position.
 */
public final class HologramCommands {

    private final HologramService holograms;
    private final KitService kits;
    private final MessageService messages;
    private final KumiteLogger log;
    private final CommandSupport support;

    public HologramCommands(HologramService holograms, KitService kits, MessageService messages, KumiteLogger log) {
        this.holograms = holograms;
        this.kits = kits;
        this.messages = messages;
        this.log = log;
        this.support = new CommandSupport(messages);
    }

    public LiteralArgumentBuilder<CommandSourceStack> admin() {
        return Commands.literal("hologram")
                .then(Commands.literal("create").then(Commands.argument("id", StringArgumentType.word())
                        .then(Commands.argument("kit", StringArgumentType.word())
                                .suggests((context, builder) -> CommandSupport.suggest(builder, kits.ids()))
                                .executes(context -> create(context, 10))
                                .then(Commands.argument("size", IntegerArgumentType.integer(1, HologramService.MAX_SIZE))
                                        .executes(context -> create(context,
                                                IntegerArgumentType.getInteger(context, "size")))))))
                .then(Commands.literal("move").then(hologramArgument().executes(this::move)))
                .then(Commands.literal("delete").then(hologramArgument().executes(this::delete)))
                .then(Commands.literal("list").executes(this::list));
    }

    private RequiredArgumentBuilder<CommandSourceStack, String> hologramArgument() {
        return Commands.argument("id", StringArgumentType.word()).suggests((context, builder) ->
                CommandSupport.suggest(builder, holograms.holograms().stream().map(HologramService.Hologram::id).toList()));
    }

    private int create(CommandContext<CommandSourceStack> context, int size) {
        return support.withPlayer(context, player -> {
            String id = StringArgumentType.getString(context, "id").toLowerCase(Locale.ROOT);
            String kit = StringArgumentType.getString(context, "kit").toLowerCase(Locale.ROOT);
            if (!HologramService.isValidId(id)) {
                messages.send(player, Message.HOLOGRAM_INVALID_ID, placeholder("id", id));
                return;
            }
            if (holograms.exists(id)) {
                messages.send(player, Message.HOLOGRAM_EXISTS, placeholder("id", id));
                return;
            }
            if (kits.kit(kit).isEmpty()) {
                messages.send(player, Message.KIT_UNKNOWN, placeholder("kit", kit),
                        placeholder("kits", kits.ids().isEmpty() ? "-" : String.join(", ", kits.ids().stream().sorted().toList())));
                return;
            }
            holograms.create(id, kit, size, player.getLocation());
            log.info(player.getName() + " created the leaderboard hologram " + id + " (" + kit + ", top " + size + ")");
            messages.send(player, Message.HOLOGRAM_CREATED, placeholder("id", id), placeholder("kit", kit),
                    placeholder("size", size));
        });
    }

    private int move(CommandContext<CommandSourceStack> context) {
        return support.withPlayer(context, player -> withHologram(context, id -> {
            holograms.move(id, player.getLocation());
            messages.send(player, Message.HOLOGRAM_MOVED, placeholder("id", id));
        }));
    }

    private int delete(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        return withHologram(context, id -> {
            holograms.delete(id);
            log.info(sender.getName() + " deleted the leaderboard hologram " + id);
            messages.send(sender, Message.HOLOGRAM_DELETED, placeholder("id", id));
        });
    }

    private int list(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (holograms.holograms().isEmpty()) {
            messages.send(sender, Message.HOLOGRAM_LIST_EMPTY);
            return Command.SINGLE_SUCCESS;
        }
        messages.send(sender, Message.HOLOGRAM_LIST_HEADER, placeholder("count", holograms.holograms().size()));
        for (HologramService.Hologram hologram : holograms.holograms()) {
            messages.send(sender, Message.HOLOGRAM_LIST_ENTRY, placeholder("id", hologram.id()),
                    placeholder("kit", hologram.kit()), placeholder("size", hologram.size()),
                    placeholder("world", hologram.world()), placeholder("x", (int) Math.floor(hologram.x())),
                    placeholder("y", (int) Math.floor(hologram.y())), placeholder("z", (int) Math.floor(hologram.z())));
        }
        return Command.SINGLE_SUCCESS;
    }

    private int withHologram(CommandContext<CommandSourceStack> context, Consumer<String> action) {
        String id = StringArgumentType.getString(context, "id").toLowerCase(Locale.ROOT);
        if (!holograms.exists(id)) {
            messages.send(context.getSource().getSender(), Message.HOLOGRAM_UNKNOWN, placeholder("id", id),
                    placeholder("holograms", holograms.holograms().isEmpty() ? "-" : String.join(", ",
                            holograms.holograms().stream().map(HologramService.Hologram::id).toList())));
            return 0;
        }
        action.accept(id);
        return Command.SINGLE_SUCCESS;
    }
}
