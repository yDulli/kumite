package gg.kumite.paper.command;

import static gg.kumite.paper.message.MessageService.placeholder;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import gg.kumite.core.log.DebugCategory;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.paper.BuildInfo;
import gg.kumite.paper.KumiteRuntime;
import gg.kumite.paper.Permissions;
import gg.kumite.paper.ReloadResult;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import io.papermc.paper.ServerBuildInfo;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import org.bukkit.command.CommandSender;

/**
 * {@code /kumite} – admin command. Sub-commands of later milestones (kit, arena, season) hang off this tree.
 */
public final class KumiteCommand {

    private static final String ALL = "all";
    private static final String OFF = "off";

    private final KumiteRuntime runtime;
    private final List<LiteralArgumentBuilder<CommandSourceStack>> subcommands;

    /**
     * @param subcommands further sub-commands (kit, arena, …) added below {@code /kumite}
     */
    public KumiteCommand(KumiteRuntime runtime, List<LiteralArgumentBuilder<CommandSourceStack>> subcommands) {
        this.runtime = runtime;
        this.subcommands = List.copyOf(subcommands);
    }

    public LiteralCommandNode<CommandSourceStack> build() {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("kumite")
                .requires(source -> source.getSender().hasPermission(Permissions.ADMIN))
                .executes(context -> reply(context, Message.ADMIN_HELP))
                .then(Commands.literal("version").executes(this::version))
                .then(Commands.literal("reload").executes(this::reload))
                .then(Commands.literal("debug")
                        .executes(this::toggleDebug)
                        .then(Commands.argument("category", StringArgumentType.word())
                                .suggests(this::suggestDebugCategories)
                                .executes(this::toggleDebugCategory)));
        subcommands.forEach(root::then);
        return root.build();
    }

    private int version(CommandContext<CommandSourceStack> context) {
        BuildInfo build = runtime.buildInfo();
        ServerBuildInfo server = ServerBuildInfo.buildInfo();
        messages().send(sender(context), Message.ADMIN_VERSION,
                placeholder("version", build.version()),
                placeholder("commit", build.commit()),
                placeholder("server", server.brandName() + " "
                        + server.asString(ServerBuildInfo.StringRepresentation.VERSION_SIMPLE)),
                placeholder("java", Runtime.version().feature() + " (" + System.getProperty("java.vendor") + ")"),
                placeholder("storage", runtime.database().settings().describe()),
                placeholder("language", messages().language()));
        return Command.SINGLE_SUCCESS;
    }

    private int reload(CommandContext<CommandSourceStack> context) {
        CommandSender sender = sender(context);
        runtime.reload().thenAccept(result -> {
            switch (result) {
                case ReloadResult.Success success -> {
                    messages().send(sender, Message.ADMIN_RELOAD_SUCCESS, placeholder("time", success.millis()));
                    if (success.warnings() > 0) {
                        messages().send(sender, Message.ADMIN_RELOAD_WARNINGS, placeholder("count", success.warnings()));
                    }
                    for (String setting : success.restartRequired()) {
                        messages().send(sender, Message.ADMIN_RELOAD_RESTART_REQUIRED, placeholder("setting", setting));
                    }
                }
                case ReloadResult.Failure failure ->
                        messages().send(sender, Message.ADMIN_RELOAD_FAILED, placeholder("reason", failure.reason()));
                case ReloadResult.Busy busy -> messages().send(sender, Message.ADMIN_RELOAD_IN_PROGRESS);
            }
        });
        return Command.SINGLE_SUCCESS;
    }

    /** {@code /kumite debug}: everything off if anything is on, otherwise everything on. */
    private int toggleDebug(CommandContext<CommandSourceStack> context) {
        KumiteLogger log = runtime.log();
        setDebug(context, log.debugCategories().isEmpty() ? EnumSet.allOf(DebugCategory.class) : Set.of());
        return Command.SINGLE_SUCCESS;
    }

    private int toggleDebugCategory(CommandContext<CommandSourceStack> context) {
        String input = StringArgumentType.getString(context, "category").toLowerCase(Locale.ROOT);
        if (input.equals(ALL)) {
            setDebug(context, EnumSet.allOf(DebugCategory.class));
            return Command.SINGLE_SUCCESS;
        }
        if (input.equals(OFF)) {
            setDebug(context, Set.of());
            return Command.SINGLE_SUCCESS;
        }
        DebugCategory category = DebugCategory.byId(input).orElse(null);
        if (category == null) {
            messages().send(sender(context), Message.ADMIN_DEBUG_UNKNOWN_CATEGORY,
                    placeholder("category", input), placeholder("categories", categoryList()));
            return 0;
        }
        KumiteLogger log = runtime.log();
        Set<DebugCategory> categories = EnumSet.noneOf(DebugCategory.class);
        categories.addAll(log.debugCategories());
        boolean enable = categories.add(category);
        if (!enable) {
            categories.remove(category);
        }
        log.setDebugCategories(categories);
        log.info(sender(context).getName() + " turned debug " + category.id() + (enable ? " on" : " off"));
        messages().send(sender(context),
                enable ? Message.ADMIN_DEBUG_CATEGORY_ENABLED : Message.ADMIN_DEBUG_CATEGORY_DISABLED,
                placeholder("category", category.id()));
        return Command.SINGLE_SUCCESS;
    }

    private void setDebug(CommandContext<CommandSourceStack> context, Set<DebugCategory> categories) {
        runtime.log().setDebugCategories(categories);
        runtime.log().info(sender(context).getName() + " turned debug " + (categories.isEmpty() ? "off" : "on"));
        if (categories.isEmpty()) {
            messages().send(sender(context), Message.ADMIN_DEBUG_DISABLED);
        } else {
            messages().send(sender(context), Message.ADMIN_DEBUG_ENABLED,
                    placeholder("categories", categories.size() == DebugCategory.values().length ? ALL : categoryList(categories)));
        }
    }

    private CompletableFuture<Suggestions> suggestDebugCategories(CommandContext<CommandSourceStack> context,
                                                                  SuggestionsBuilder builder) {
        String remaining = builder.getRemainingLowerCase();
        for (DebugCategory category : DebugCategory.values()) {
            if (category.id().startsWith(remaining)) {
                builder.suggest(category.id());
            }
        }
        for (String special : new String[] {ALL, OFF}) {
            if (special.startsWith(remaining)) {
                builder.suggest(special);
            }
        }
        return builder.buildFuture();
    }

    private static String categoryList() {
        return categoryList(Arrays.asList(DebugCategory.values()));
    }

    private static String categoryList(Collection<DebugCategory> categories) {
        return categories.stream().map(DebugCategory::id).sorted().collect(Collectors.joining(", "));
    }

    private int reply(CommandContext<CommandSourceStack> context, Message message) {
        messages().send(sender(context), message);
        return Command.SINGLE_SUCCESS;
    }

    private MessageService messages() {
        return runtime.messages();
    }

    private static CommandSender sender(CommandContext<CommandSourceStack> context) {
        return context.getSource().getSender();
    }
}
