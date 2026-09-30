package gg.kumite.paper.event;

import static gg.kumite.paper.message.MessageService.formatted;
import static gg.kumite.paper.message.MessageService.placeholder;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import gg.kumite.paper.Permissions;
import gg.kumite.paper.command.CommandRegistration;
import gg.kumite.paper.command.CommandSupport;
import gg.kumite.paper.kit.KitService;
import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.match.MatchService;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.Arrays;
import java.util.Locale;
import org.bukkit.entity.Player;

/**
 * {@code /event}: what is going on, {@code join}, {@code leave}; for hosts ({@link Permissions#EVENT_HOST})
 * {@code host <tournament|sumo|koth> <kit> [points]}, {@code start} and {@code cancel}.
 */
public final class EventCommands {

    private final EventService events;
    private final KitService kits;
    private final MatchService matches;
    private final MessageService messages;
    private final CommandSupport support;

    public EventCommands(EventService events, KitService kits, MatchService matches, MessageService messages) {
        this.events = events;
        this.kits = kits;
        this.matches = matches;
        this.messages = messages;
        this.support = new CommandSupport(messages);
    }

    public CommandRegistration command() {
        return new CommandRegistration(Commands.literal("event")
                .requires(source -> source.getSender().hasPermission(Permissions.USE))
                .executes(context -> {
                    events.status(context.getSource().getSender());
                    return 1;
                })
                .then(Commands.literal("join").executes(context -> support.withPlayer(context, events::join)))
                .then(Commands.literal("leave").executes(context -> support.withPlayer(context, player -> {
                    if (!events.isIn(player.getUniqueId())) {
                        messages.send(player, Message.EVENT_NOT_JOINED);
                    } else if (!events.leave(player, false)) {
                        // Still fighting or watching: that ends too.
                        matches.leave(player, false);
                        matches.stopSpectating(player, false);
                    }
                })))
                .then(Commands.literal("host")
                        .requires(source -> source.getSender().hasPermission(Permissions.EVENT_HOST))
                        .then(Commands.argument("type", StringArgumentType.word())
                                .suggests((context, builder) -> CommandSupport.suggest(builder,
                                        Arrays.stream(EventService.Type.values()).map(EventService.Type::id).toList()))
                                .then(Commands.argument("kit", StringArgumentType.word())
                                        .suggests((context, builder) -> CommandSupport.suggest(builder, kits.ids()))
                                        .executes(context -> host(context, null))
                                        .then(Commands.argument("points", IntegerArgumentType.integer(5, 600))
                                                .executes(context -> host(context,
                                                        IntegerArgumentType.getInteger(context, "points")))))))
                .then(Commands.literal("start")
                        .requires(source -> source.getSender().hasPermission(Permissions.EVENT_HOST))
                        .executes(context -> support.withPlayer(context, events::startNow)))
                .then(Commands.literal("cancel")
                        .requires(source -> source.getSender().hasPermission(Permissions.EVENT_HOST))
                        .executes(context -> {
                            events.cancel(context.getSource().getSender());
                            return 1;
                        }))
                .build(), "Tournaments, Sumo events and king of the hill");
    }

    private int host(CommandContext<CommandSourceStack> context, Integer points) {
        return support.withPlayer(context, player -> {
            String typeId = StringArgumentType.getString(context, "type");
            EventService.Type type = EventService.Type.byId(typeId).orElse(null);
            if (type == null) {
                messages.send(player, Message.EVENT_UNKNOWN_TYPE, placeholder("type", typeId),
                        placeholder("types", String.join(", ",
                                Arrays.stream(EventService.Type.values()).map(EventService.Type::id).toList())));
                return;
            }
            LoadedKit kit = kit(context, player);
            if (kit == null) {
                return;
            }
            if (!matches.hasArenaFor(kit)) {
                messages.send(player, Message.MATCH_NO_ARENA, formatted("kit", kit.kit().displayName()));
                return;
            }
            events.host(player, type, kit, type == EventService.Type.KOTH ? points : null);
        });
    }

    private LoadedKit kit(CommandContext<CommandSourceStack> context, Player player) {
        String id = StringArgumentType.getString(context, "kit").toLowerCase(Locale.ROOT);
        LoadedKit kit = kits.kit(id).orElse(null);
        if (kit == null) {
            messages.send(player, Message.KIT_UNKNOWN, placeholder("kit", id),
                    placeholder("kits", String.join(", ", kits.ids().stream().sorted().toList())));
        }
        return kit;
    }
}
