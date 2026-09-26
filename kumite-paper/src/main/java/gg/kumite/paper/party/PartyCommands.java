package gg.kumite.paper.party;

import static gg.kumite.paper.message.MessageService.placeholder;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import gg.kumite.core.party.Party;
import gg.kumite.paper.Permissions;
import gg.kumite.paper.command.CommandRegistration;
import gg.kumite.paper.command.CommandSupport;
import gg.kumite.paper.kit.KitService;
import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * {@code /party}: the menu, and {@code create|invite|accept|deny|leave|kick|promote|disband|info|chat|fight|split|ffa}.
 */
public final class PartyCommands {

    private final PartyService parties;
    private final PartyFights fights;
    private final PartyMenus menus;
    private final KitService kits;
    private final MessageService messages;
    private final CommandSupport support;

    public PartyCommands(PartyService parties, PartyFights fights, PartyMenus menus, KitService kits,
                         MessageService messages) {
        this.parties = parties;
        this.fights = fights;
        this.menus = menus;
        this.kits = kits;
        this.messages = messages;
        this.support = new CommandSupport(messages);
    }

    public CommandRegistration command() {
        return new CommandRegistration(Commands.literal("party")
                .requires(source -> source.getSender().hasPermission(Permissions.USE))
                .executes(context -> support.withPlayer(context, menus::open))
                .then(Commands.literal("create").executes(context -> support.withPlayer(context, parties::create)))
                .then(Commands.literal("invite").then(playerArgument(this::suggestInvitable)
                        .executes(context -> withOnline(context, parties::invite))))
                .then(Commands.literal("accept")
                        .executes(context -> support.withPlayer(context, player -> parties.accept(player, null)))
                        .then(playerArgument(this::suggestInviters).executes(context -> support.withPlayer(context,
                                player -> parties.accept(player, name(context))))))
                .then(Commands.literal("deny")
                        .executes(context -> support.withPlayer(context, player -> parties.deny(player, null)))
                        .then(playerArgument(this::suggestInviters).executes(context -> support.withPlayer(context,
                                player -> parties.deny(player, name(context))))))
                .then(Commands.literal("leave").executes(context -> support.withPlayer(context,
                        player -> parties.leave(player, false))))
                .then(Commands.literal("kick").then(playerArgument(this::suggestMembers)
                        .executes(context -> support.withPlayer(context, player -> parties.kick(player, name(context))))))
                .then(Commands.literal("promote").then(playerArgument(this::suggestMembers)
                        .executes(context -> support.withPlayer(context, player -> parties.promote(player, name(context))))))
                .then(Commands.literal("disband").executes(context -> support.withPlayer(context, parties::disband)))
                .then(Commands.literal("info").executes(context -> support.withPlayer(context, menus::open)))
                .then(Commands.literal("fight").executes(context -> support.withPlayer(context, menus::openFight)))
                .then(Commands.literal("chat").then(Commands.argument("message", StringArgumentType.greedyString())
                        .executes(context -> support.withPlayer(context, player ->
                                parties.chat(player, StringArgumentType.getString(context, "message"))))))
                .then(Commands.literal("split").then(kitArgument()
                        .executes(context -> withKit(context, fights::split))))
                .then(Commands.literal("ffa").then(kitArgument()
                        .executes(context -> withKit(context, fights::freeForAll))))
                .build(), "Play with friends: party menu, invites, party chat and party fights");
    }

    private RequiredArgumentBuilder<CommandSourceStack, String> playerArgument(
            SuggestionProvider<CommandSourceStack> suggestions) {
        return Commands.argument("player", StringArgumentType.word()).suggests(suggestions);
    }

    private RequiredArgumentBuilder<CommandSourceStack, String> kitArgument() {
        return Commands.argument("kit", StringArgumentType.word())
                .suggests((context, builder) -> CommandSupport.suggest(builder, kits.ids()));
    }

    private static String name(CommandContext<CommandSourceStack> context) {
        return StringArgumentType.getString(context, "player");
    }

    private int withOnline(CommandContext<CommandSourceStack> context, BiConsumer<Player, Player> action) {
        return support.withPlayer(context, player -> {
            Player target = Bukkit.getPlayerExact(name(context));
            if (target == null) {
                messages.send(player, Message.GENERAL_PLAYER_NOT_FOUND, placeholder("player", name(context)));
                return;
            }
            action.accept(player, target);
        });
    }

    private int withKit(CommandContext<CommandSourceStack> context, BiConsumer<Player, LoadedKit> action) {
        return support.withPlayer(context, player -> {
            String id = StringArgumentType.getString(context, "kit").toLowerCase(Locale.ROOT);
            LoadedKit kit = kits.kit(id).orElse(null);
            if (kit == null) {
                messages.send(player, Message.KIT_UNKNOWN, placeholder("kit", id),
                        placeholder("kits", String.join(", ", kits.ids().stream().sorted().toList())));
                return;
            }
            action.accept(player, kit);
        });
    }

    private CompletableFuture<Suggestions> suggestInvitable(CommandContext<CommandSourceStack> context,
                                                            SuggestionsBuilder builder) {
        return CommandSupport.suggest(builder, Bukkit.getOnlinePlayers().stream()
                .filter(player -> !parties.isInParty(player.getUniqueId()))
                .map(Player::getName).toList());
    }

    private CompletableFuture<Suggestions> suggestInviters(CommandContext<CommandSourceStack> context,
                                                           SuggestionsBuilder builder) {
        if (!(context.getSource().getSender() instanceof Player player)) {
            return builder.buildFuture();
        }
        return CommandSupport.suggest(builder, parties.invitesFor(player).stream()
                .map(party -> PartyService.name(party.leader())).toList());
    }

    private CompletableFuture<Suggestions> suggestMembers(CommandContext<CommandSourceStack> context,
                                                          SuggestionsBuilder builder) {
        if (!(context.getSource().getSender() instanceof Player player)) {
            return builder.buildFuture();
        }
        List<String> names = parties.party(player).map(Party::members).orElse(List.of()).stream()
                .filter(member -> !member.equals(player.getUniqueId()))
                .map(PartyService::name).toList();
        return CommandSupport.suggest(builder, names);
    }
}
