package gg.kumite.paper.arena;

import static gg.kumite.paper.message.MessageService.formatted;
import static gg.kumite.paper.message.MessageService.placeholder;
import static gg.kumite.paper.message.MessageService.runCommand;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import gg.kumite.core.arena.ArenaPool;
import gg.kumite.core.kit.KitRule;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.paper.command.CommandSupport;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * {@code /kumite arena …}.
 */
public final class ArenaCommands {

    private final ArenaService arenas;
    private final ArenaDraftService drafts;
    private final ArenaTestService tests;
    private final MessageService messages;
    private final KumiteLogger log;
    private final CommandSupport support;

    public ArenaCommands(ArenaService arenas, ArenaDraftService drafts, ArenaTestService tests, MessageService messages,
                         KumiteLogger log) {
        this.arenas = arenas;
        this.drafts = drafts;
        this.tests = tests;
        this.messages = messages;
        this.log = log;
        this.support = new CommandSupport(messages);
    }

    public LiteralArgumentBuilder<CommandSourceStack> admin() {
        return Commands.literal("arena")
                .then(Commands.literal("create").then(Commands.argument("id", StringArgumentType.word())
                        .suggests((context, builder) -> CommandSupport.suggest(builder,
                                arenas.arenas().stream().map(LoadedArena::id).toList()))
                        .executes(this::create)))
                .then(Commands.literal("wand").executes(context -> support.withPlayer(context, drafts::giveWand)))
                .then(Commands.literal("cancel").executes(context -> support.withPlayer(context, drafts::cancel)))
                .then(Commands.literal("pos1").executes(context -> support.withPlayer(context,
                        player -> drafts.setCorner(player, 1, targetBlock(player)))))
                .then(Commands.literal("pos2").executes(context -> support.withPlayer(context,
                        player -> drafts.setCorner(player, 2, targetBlock(player)))))
                .then(Commands.literal("spawn")
                        .executes(context -> support.withPlayer(context, player -> drafts.setSpawn(player, null)))
                        .then(Commands.argument("number", IntegerArgumentType.integer(1, 32))
                                .executes(context -> support.withPlayer(context, player -> drafts.setSpawn(player,
                                        IntegerArgumentType.getInteger(context, "number"))))))
                .then(Commands.literal("bounds")
                        .then(Commands.literal("1").executes(context -> support.withPlayer(context, player -> drafts.setBounds(player, 1))))
                        .then(Commands.literal("2").executes(context -> support.withPlayer(context, player -> drafts.setBounds(player, 2))))
                        .then(Commands.literal("reset").executes(context -> support.withPlayer(context, player -> drafts.setBounds(player, 0)))))
                .then(Commands.literal("buildlimit")
                        .executes(context -> support.withPlayer(context, player -> drafts.setBuildLimit(player, null)))
                        .then(Commands.argument("y", IntegerArgumentType.integer(-2048, 2047))
                                .executes(context -> support.withPlayer(context, player -> drafts.setBuildLimit(player,
                                        IntegerArgumentType.getInteger(context, "y"))))))
                .then(Commands.literal("tag")
                        .then(Commands.literal("add").then(tagArgument(true)))
                        .then(Commands.literal("remove").then(tagArgument(false))))
                .then(Commands.literal("save").executes(context -> support.withPlayer(context, drafts::save)))
                .then(Commands.literal("list").executes(this::list))
                .then(Commands.literal("defaults").executes(this::installDefaults))
                .then(Commands.literal("info").then(arenaArgument().executes(context -> withArena(context,
                        arena -> info(context.getSource().getSender(), arena)))))
                .then(Commands.literal("delete").then(arenaArgument()
                        .executes(context -> delete(context, false))
                        .then(Commands.literal("confirm").executes(context -> delete(context, true)))))
                .then(Commands.literal("pool")
                        .executes(this::pool)
                        .then(Commands.literal("build").then(arenaArgument()
                                .then(Commands.argument("count", IntegerArgumentType.integer(1, 4096))
                                        .executes(this::build)))))
                .then(Commands.literal("try")
                        .executes(context -> support.withPlayer(context, tests::end))
                        .then(arenaArgument().executes(context -> support.withPlayer(context,
                                player -> withArena(context, arena -> tests.start(player, arena))))))
                .then(Commands.literal("verify").then(Commands.argument("slot", IntegerArgumentType.integer(0))
                        .executes(this::verify)));
    }

    private RequiredArgumentBuilder<CommandSourceStack, String> arenaArgument() {
        return Commands.argument("arena", StringArgumentType.word()).suggests((context, builder) ->
                CommandSupport.suggest(builder, arenas.arenas().stream().map(LoadedArena::id).toList()));
    }

    private RequiredArgumentBuilder<CommandSourceStack, String> tagArgument(boolean add) {
        return Commands.argument("tag", StringArgumentType.word())
                .suggests((context, builder) -> CommandSupport.suggest(builder, List.of("classic", "sumo", "build")))
                .executes(context -> support.withPlayer(context, player -> {
                    String tag = StringArgumentType.getString(context, "tag").toLowerCase(Locale.ROOT);
                    try {
                        KitRule.tags(tag);
                    } catch (IllegalArgumentException e) {
                        messages.send(player, Message.ARENA_INVALID_ID, placeholder("id", tag));
                        return;
                    }
                    drafts.tag(player, tag, add);
                }));
    }

    private int create(CommandContext<CommandSourceStack> context) {
        return support.withPlayer(context, player -> {
            String id = StringArgumentType.getString(context, "id").toLowerCase(Locale.ROOT);
            if (!ArenaDefinition.isValidId(id)) {
                messages.send(player, Message.ARENA_INVALID_ID, placeholder("id", id));
                return;
            }
            drafts.begin(player, id);
        });
    }

    /** Installs the premade arenas that are missing (existing arenas are never replaced). */
    private int installDefaults(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        arenas.installDefaults().whenComplete((installed, error) -> {
            if (error != null) {
                log.error("Installing the premade arenas failed", error);
                messages.send(sender, Message.ARENA_SAVE_FAILED, placeholder("reason", String.valueOf(error.getMessage())));
            } else if (installed.isEmpty()) {
                messages.send(sender, Message.ARENA_DEFAULTS_NONE);
            } else {
                log.info(sender.getName() + " installed the premade arenas " + String.join(", ", installed));
                messages.send(sender, Message.ARENA_DEFAULTS_INSTALLED, placeholder("count", installed.size()),
                        placeholder("arenas", String.join(", ", installed)));
            }
        });
        return Command.SINGLE_SUCCESS;
    }

    private int list(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        Collection<LoadedArena> all = arenas.arenas();
        if (all.isEmpty()) {
            messages.send(sender, Message.ARENA_LIST_EMPTY);
            return Command.SINGLE_SUCCESS;
        }
        messages.send(sender, Message.ARENA_LIST_HEADER, placeholder("count", all.size()));
        for (LoadedArena arena : all) {
            messages.send(sender, Message.ARENA_LIST_ENTRY,
                    placeholder("arena", arena.id()),
                    formatted("name", arena.definition().displayName()),
                    placeholder("size", size(arena)),
                    placeholder("tags", String.join(", ", arena.definition().tags())),
                    placeholder("ready", arenas.count(arena.id(), ArenaPool.State.READY)),
                    placeholder("used", arenas.count(arena.id(), ArenaPool.State.IN_USE)));
        }
        return Command.SINGLE_SUCCESS;
    }

    private void info(CommandSender sender, LoadedArena arena) {
        ArenaDefinition definition = arena.definition();
        ArenaDefinition.Source source = definition.source();
        messages.send(sender, Message.ARENA_INFO,
                placeholder("arena", arena.id()),
                formatted("name", definition.displayName()),
                placeholder("size", size(arena)),
                placeholder("blocks", arena.template().solidBlocks()),
                placeholder("tags", String.join(", ", definition.tags())),
                placeholder("spawns", definition.spawns().size()),
                placeholder("buildlimit", definition.buildLimit()),
                placeholder("source", source == null ? "-" : source.world() + " " + source.region()),
                placeholder("hash", arena.template().hash()),
                placeholder("ready", arenas.count(arena.id(), ArenaPool.State.READY)),
                placeholder("used", arenas.count(arena.id(), ArenaPool.State.IN_USE)));
    }

    private int delete(CommandContext<CommandSourceStack> context, boolean confirmed) {
        CommandSender sender = context.getSource().getSender();
        return withArena(context, arena -> {
            if (!confirmed) {
                messages.send(sender, Message.ARENA_DELETE_CONFIRM, placeholder("arena", arena.id()),
                        runCommand("confirm", "/kumite arena delete " + arena.id() + " confirm"));
                return;
            }
            arenas.delete(arena.id());
            log.info(sender.getName() + " deleted arena " + arena.id());
            messages.send(sender, Message.ARENA_DELETED, placeholder("arena", arena.id()));
        });
    }

    private int pool(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        Collection<ArenaPool.Slot> slots = arenas.slots();
        long ready = slots.stream().filter(slot -> slot.state() == ArenaPool.State.READY).count();
        long busy = slots.stream().filter(slot -> slot.state() == ArenaPool.State.IN_USE
                || slot.state() == ArenaPool.State.RESETTING).count();
        long building = slots.stream().filter(slot -> slot.state() == ArenaPool.State.BUILDING).count();
        messages.send(sender, Message.ARENA_POOL_HEADER,
                placeholder("used", slots.size()),
                placeholder("max", arenas.settings().maxInstances()),
                placeholder("ready", ready),
                placeholder("busy", busy),
                placeholder("building", building),
                placeholder("budget", millis(arenas.settings().tickBudget().toNanos())),
                placeholder("maxtick", millis(arenas.maxTickNanos())));
        if (slots.isEmpty()) {
            messages.send(sender, Message.ARENA_POOL_EMPTY);
        }
        for (ArenaPool.Slot slot : slots) {
            messages.send(sender, Message.ARENA_POOL_ENTRY,
                    placeholder("slot", slot.index()),
                    placeholder("state", slot.state().name().toLowerCase(Locale.ROOT).replace('_', ' ')),
                    placeholder("arena", slot.templateId() == null ? "-" : slot.templateId()),
                    placeholder("uses", slot.uses()));
        }
        return Command.SINGLE_SUCCESS;
    }

    private int build(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        int count = IntegerArgumentType.getInteger(context, "count");
        return withArena(context, arena -> {
            messages.send(sender, Message.ARENA_POOL_BUILDING, placeholder("arena", arena.id()), placeholder("count", count));
            arenas.warm(arena.id(), count).thenAccept(report -> {
                if (report.built() == 0) {
                    messages.send(sender, Message.ARENA_POOL_FULL);
                    return;
                }
                log.info(String.format(Locale.ROOT, "Built %d instance(s) of %s in %d ms, max %.2f ms of arena work per tick (budget %.2f ms)",
                        report.built(), arena.id(), report.elapsedMillis(), report.maxTickNanos() / 1e6, report.budgetNanos() / 1e6));
                messages.send(sender, Message.ARENA_POOL_BUILT,
                        placeholder("arena", arena.id()),
                        placeholder("count", report.built()),
                        placeholder("time", report.elapsedMillis()),
                        placeholder("maxtick", millis(report.maxTickNanos())),
                        placeholder("budget", millis(report.budgetNanos())));
            });
        });
    }

    private int verify(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        int slot = IntegerArgumentType.getInteger(context, "slot");
        if (arenas.instance(slot).isEmpty()) {
            messages.send(sender, Message.ARENA_UNKNOWN_SLOT, placeholder("slot", slot));
            return 0;
        }
        messages.send(sender, Message.ARENA_VERIFY_RUNNING, placeholder("slot", slot));
        arenas.verify(slot).whenComplete((report, error) -> {
            if (error != null) {
                messages.send(sender, Message.ARENA_UNKNOWN_SLOT, placeholder("slot", slot));
                return;
            }
            log.info("Verified arena slot #" + slot + ": " + report.checked() + " blocks, " + report.differences()
                    + " difference(s), " + report.elapsedMillis() + " ms");
            messages.send(sender, Message.ARENA_VERIFY_RESULT, placeholder("slot", slot),
                    placeholder("blocks", report.checked()), placeholder("differences", report.differences()),
                    placeholder("time", report.elapsedMillis()));
        });
        return Command.SINGLE_SUCCESS;
    }

    private int withArena(CommandContext<CommandSourceStack> context, Consumer<LoadedArena> action) {
        String id = StringArgumentType.getString(context, "arena").toLowerCase(Locale.ROOT);
        LoadedArena arena = arenas.arena(id).orElse(null);
        if (arena == null) {
            messages.send(context.getSource().getSender(), Message.ARENA_UNKNOWN, placeholder("arena", id),
                    placeholder("arenas", arenas.arenas().isEmpty() ? "-"
                            : String.join(", ", arenas.arenas().stream().map(LoadedArena::id).toList())));
            return 0;
        }
        action.accept(arena);
        return Command.SINGLE_SUCCESS;
    }

    /** The block the player looks at (up to 6 blocks away), otherwise the block at their feet. */
    private static Block targetBlock(Player player) {
        Block target = player.getTargetBlockExact(6);
        return target != null ? target : player.getLocation().getBlock();
    }

    private static String size(LoadedArena arena) {
        return arena.template().sizeX() + "×" + arena.template().sizeY() + "×" + arena.template().sizeZ();
    }

    private static String millis(long nanos) {
        return String.format(Locale.ROOT, "%.2f", nanos / 1e6);
    }
}
