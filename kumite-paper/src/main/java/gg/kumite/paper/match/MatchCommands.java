package gg.kumite.paper.match;

import static gg.kumite.paper.message.MessageService.placeholder;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.core.util.Ulid;
import gg.kumite.paper.Permissions;
import gg.kumite.paper.command.CommandRegistration;
import gg.kumite.paper.command.CommandSupport;
import gg.kumite.paper.duel.DuelService;
import gg.kumite.paper.kit.KitService;
import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.menu.MenuLayouts;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.queue.QueueService;
import gg.kumite.paper.scheduler.PaperScheduler;
import gg.kumite.paper.storage.MatchRepository;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Player commands for playing: {@code /queue}, {@code /leave}, {@code /duel}, {@code /spectate} and
 * {@code /matchinv} (the inventory button of the match summary).
 */
public final class MatchCommands {

    private final MatchService matches;
    private final QueueService queues;
    /** Asked first by /leave (e.g. leaving an event); {@code true} = handled. */
    private final List<java.util.function.Predicate<Player>> leaveHandlers = new java.util.ArrayList<>();
    private final DuelService duels;
    private final KitService kits;
    private final MatchRepository repository;
    private final MessageService messages;
    private final PaperScheduler scheduler;
    private final MenuLayouts menus;
    private final KumiteLogger log;
    private final CommandSupport support;

    public MatchCommands(MatchService matches, QueueService queues, DuelService duels, KitService kits,
                         MatchRepository repository, MessageService messages, PaperScheduler scheduler,
                         MenuLayouts menus, KumiteLogger log) {
        this.menus = menus;
        this.matches = matches;
        this.queues = queues;
        this.duels = duels;
        this.kits = kits;
        this.repository = repository;
        this.messages = messages;
        this.scheduler = scheduler;
        this.log = log;
        this.support = new CommandSupport(messages);
    }

    /** Lets another part answer /leave first (e.g. the events). */
    public void addLeaveHandler(java.util.function.Predicate<Player> handler) {
        leaveHandlers.add(handler);
    }

    /** The commands with their descriptions for the command registrar. */
    public List<CommandRegistration> commands() {
        return List.of(
                new CommandRegistration(queue(QueueService.Type.UNRANKED), "Join an unranked queue"),
                new CommandRegistration(queue(QueueService.Type.RANKED), "Join a ranked queue"),
                new CommandRegistration(queue(QueueService.Type.DUO), "Join the 2v2 queue, alone or with your party of two"),
                new CommandRegistration(leave(), "Leave the queue, your match or spectating"),
                new CommandRegistration(duel(), "Challenge a player"),
                new CommandRegistration(spectate(), "Watch a player's match"),
                new CommandRegistration(matchInventory(), "Show a player's inventory at the end of a match"));
    }

    private LiteralCommandNode<CommandSourceStack> queue(QueueService.Type type) {
        boolean ranked = type == QueueService.Type.RANKED;
        return Commands.literal(switch (type) {
                    case UNRANKED -> "queue";
                    case RANKED -> "ranked";
                    case DUO -> "2v2";
                })
                .requires(source -> source.getSender().hasPermission(Permissions.USE))
                .executes(context -> support.withPlayer(context, player -> queues.openMenu(player, type)))
                .then(Commands.argument("kit", StringArgumentType.word())
                        .suggests(ranked ? this::suggestRankedKits : this::suggestKits)
                        .executes(context -> support.withPlayer(context, player ->
                                withKit(context, player, kit -> queues.join(player, kit, type)))))
                .build();
    }

    private LiteralCommandNode<CommandSourceStack> leave() {
        return Commands.literal("leave")
                .requires(source -> source.getSender().hasPermission(Permissions.USE))
                .executes(context -> support.withPlayer(context, player -> {
                    if (leaveHandlers.stream().noneMatch(handler -> handler.test(player)) && !queues.leave(player)
                            && !matches.leave(player, false) && !matches.stopSpectating(player, false)) {
                        messages.send(player, Message.LEAVE_NOTHING);
                    }
                }))
                .build();
    }

    private LiteralCommandNode<CommandSourceStack> duel() {
        return Commands.literal("duel")
                .requires(source -> source.getSender().hasPermission(Permissions.USE))
                .then(Commands.literal("accept").then(Commands.argument("player", StringArgumentType.word())
                        .suggests(this::suggestChallengers)
                        .executes(context -> withTarget(context, duels::accept))))
                .then(Commands.literal("deny").then(Commands.argument("player", StringArgumentType.word())
                        .suggests(this::suggestChallengers)
                        .executes(context -> withTarget(context, duels::deny))))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests(this::suggestPlayers)
                        .executes(context -> withTarget(context, duels::openKitMenu))
                        .then(Commands.argument("kit", StringArgumentType.word())
                                .suggests(this::suggestKits)
                                .executes(context -> withTarget(context, (player, target) ->
                                        withKit(context, player, kit -> duels.challenge(player, target, kit))))))
                .build();
    }

    private LiteralCommandNode<CommandSourceStack> spectate() {
        return Commands.literal("spectate")
                .requires(source -> source.getSender().hasPermission(Permissions.USE))
                // Without a name: every running match to pick from.
                .executes(context -> support.withPlayer(context, player ->
                        LiveMenu.open(matches, messages, menus.get("live"), scheduler, player)))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests(this::suggestFighters)
                        .executes(context -> withTarget(context, (player, target) -> {
                            switch (matches.spectate(player, target)) {
                                case STARTED -> {
                                }
                                case NOT_IN_MATCH -> messages.send(player, Message.SPECTATE_NOT_IN_MATCH,
                                        placeholder("player", target.getName()));
                                case NOT_ALLOWED -> messages.send(player, Message.SPECTATE_NOT_ALLOWED,
                                        placeholder("player", target.getName()));
                                case BUSY -> messages.send(player, Message.GENERAL_BUSY);
                            }
                        })))
                .build();
    }

    private LiteralCommandNode<CommandSourceStack> matchInventory() {
        return Commands.literal("matchinv")
                .requires(source -> source.getSender().hasPermission(Permissions.USE))
                .then(Commands.argument("match", StringArgumentType.word())
                        .then(Commands.argument("player", StringArgumentType.word())
                                .executes(context -> support.withPlayer(context, viewer -> showInventory(viewer,
                                        StringArgumentType.getString(context, "match").toUpperCase(Locale.ROOT),
                                        StringArgumentType.getString(context, "player"))))))
                .build();
    }

    private void showInventory(Player viewer, String matchId, String who) {
        Optional<FinishedMatch> finished = matches.recent(matchId);
        if (finished.isPresent()) {
            finished.get().players().stream()
                    .filter(player -> player.uuid().toString().equalsIgnoreCase(who) || player.name().equalsIgnoreCase(who))
                    .findFirst()
                    .ifPresentOrElse(player -> new MatchInventoryMenu(player, messages).open(viewer),
                            () -> messages.send(viewer, Message.MATCH_INVENTORY_UNKNOWN));
            return;
        }
        UUID uuid = parseUuid(who);
        if (!Ulid.isValid(matchId) || uuid == null) {
            messages.send(viewer, Message.MATCH_INVENTORY_UNKNOWN);
            return;
        }
        // Older match: load it from the database.
        repository.participant(matchId, uuid).whenCompleteAsync((stored, error) -> {
            if (!viewer.isOnline()) {
                return;
            }
            if (error != null || stored.isEmpty()) {
                if (error != null) {
                    log.warn("Could not load match " + matchId + ": " + error.getMessage());
                }
                messages.send(viewer, Message.MATCH_INVENTORY_UNKNOWN);
                return;
            }
            MatchRepository.StoredParticipant participant = stored.get();
            ItemStack[] items = null;
            if (participant.finalInventory() != null) {
                items = ItemStack.deserializeItemsFromBytes(participant.finalInventory());
                for (int i = 0; i < items.length; i++) {
                    if (items[i] != null && items[i].isEmpty()) {
                        items[i] = null;
                    }
                }
            }
            new MatchInventoryMenu(new FinishedMatch.PlayerResult(uuid, participant.name(), 0, participant.health(),
                    -1, participant.stats(), items, null), messages).open(viewer);
        }, scheduler.syncExecutor());
    }

    private static UUID parseUuid(String text) {
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────

    /** Runs the action with the sender and the online player named by the {@code player} argument. */
    private int withTarget(CommandContext<CommandSourceStack> context, BiConsumer<Player, Player> action) {
        return support.withPlayer(context, player -> {
            String name = StringArgumentType.getString(context, "player");
            Player target = Bukkit.getPlayerExact(name);
            if (target == null) {
                messages.send(player, Message.GENERAL_PLAYER_NOT_FOUND, placeholder("player", name));
                return;
            }
            action.accept(player, target);
        });
    }

    private void withKit(CommandContext<CommandSourceStack> context, Player player, Consumer<LoadedKit> action) {
        String id = StringArgumentType.getString(context, "kit").toLowerCase(Locale.ROOT);
        LoadedKit kit = kits.kit(id).orElse(null);
        if (kit == null) {
            messages.send(player, Message.KIT_UNKNOWN, placeholder("kit", id),
                    placeholder("kits", kits.ids().isEmpty() ? "-" : String.join(", ", kits.ids().stream().sorted().toList())));
            return;
        }
        action.accept(kit);
    }

    private CompletableFuture<Suggestions> suggestKits(CommandContext<CommandSourceStack> context,
                                                      SuggestionsBuilder builder) {
        return CommandSupport.suggest(builder, kits.ids());
    }

    private CompletableFuture<Suggestions> suggestRankedKits(CommandContext<CommandSourceStack> context,
                                                            SuggestionsBuilder builder) {
        return CommandSupport.suggest(builder, kits.kits().stream().filter(kit -> kit.kit().ranked())
                .map(LoadedKit::id).toList());
    }

    private CompletableFuture<Suggestions> suggestPlayers(CommandContext<CommandSourceStack> context,
                                                        SuggestionsBuilder builder) {
        String self = context.getSource().getSender().getName();
        String typed = builder.getRemainingLowerCase();
        Bukkit.getOnlinePlayers().stream().map(Player::getName)
                .filter(name -> !name.equals(self) && name.toLowerCase(Locale.ROOT).startsWith(typed))
                .sorted().forEach(builder::suggest);
        return builder.buildFuture();
    }

    private CompletableFuture<Suggestions> suggestFighters(CommandContext<CommandSourceStack> context,
                                                         SuggestionsBuilder builder) {
        String typed = builder.getRemainingLowerCase();
        Bukkit.getOnlinePlayers().stream()
                .filter(player -> matches.match(player.getUniqueId()) != null)
                .map(Player::getName)
                .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(typed))
                .sorted().forEach(builder::suggest);
        return builder.buildFuture();
    }

    private CompletableFuture<Suggestions> suggestChallengers(CommandContext<CommandSourceStack> context,
                                                            SuggestionsBuilder builder) {
        if (context.getSource().getSender() instanceof Player player) {
            String typed = builder.getRemainingLowerCase();
            duels.senderNames(player.getUniqueId()).stream()
                    .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(typed))
                    .forEach(builder::suggest);
        }
        return builder.buildFuture();
    }
}
