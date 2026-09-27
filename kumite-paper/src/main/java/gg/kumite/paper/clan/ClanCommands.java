package gg.kumite.paper.clan;

import static gg.kumite.paper.message.MessageService.placeholder;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import gg.kumite.core.clan.Clan;
import gg.kumite.core.clan.ClanColor;
import gg.kumite.core.clan.ClanMember;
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
 * {@code /clan}: the menu, and {@code create|invite|accept|deny|leave|kick|promote|demote|leader|color|disband|info|top|chat}
 * plus {@code war [tag] [kit] [size]}, {@code war accept|deny [tag]} and {@code war join}.
 */
public final class ClanCommands {

    private final ClanService clans;
    private final ClanWarService wars;
    private final ClanMenus menus;
    private final KitService kits;
    private final MessageService messages;
    private final CommandSupport support;

    public ClanCommands(ClanService clans, ClanWarService wars, ClanMenus menus, KitService kits,
                        MessageService messages) {
        this.clans = clans;
        this.wars = wars;
        this.menus = menus;
        this.kits = kits;
        this.messages = messages;
        this.support = new CommandSupport(messages);
    }

    public CommandRegistration command() {
        return new CommandRegistration(Commands.literal("clan")
                .requires(source -> source.getSender().hasPermission(Permissions.USE))
                .executes(context -> support.withPlayer(context, menus::open))
                .then(Commands.literal("create").then(Commands.argument("tag", StringArgumentType.word())
                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                .executes(context -> support.withPlayer(context, player -> clans.create(player,
                                        StringArgumentType.getString(context, "tag"),
                                        StringArgumentType.getString(context, "name")))))))
                .then(Commands.literal("invite").then(playerArgument(this::suggestInvitable)
                        .executes(context -> withOnline(context, clans::invite))))
                .then(Commands.literal("accept")
                        .executes(context -> support.withPlayer(context, player -> clans.accept(player, null)))
                        .then(tagArgument(this::suggestInvites).executes(context -> support.withPlayer(context,
                                player -> clans.accept(player, tag(context))))))
                .then(Commands.literal("deny")
                        .executes(context -> support.withPlayer(context, player -> clans.deny(player, null)))
                        .then(tagArgument(this::suggestInvites).executes(context -> support.withPlayer(context,
                                player -> clans.deny(player, tag(context))))))
                .then(Commands.literal("leave").executes(context -> support.withPlayer(context, clans::leave)))
                .then(Commands.literal("kick").then(playerArgument(this::suggestMembers)
                        .executes(context -> support.withPlayer(context, player -> clans.kick(player, name(context))))))
                .then(Commands.literal("promote").then(playerArgument(this::suggestMembers)
                        .executes(context -> support.withPlayer(context,
                                player -> clans.setOfficer(player, name(context), true)))))
                .then(Commands.literal("demote").then(playerArgument(this::suggestMembers)
                        .executes(context -> support.withPlayer(context,
                                player -> clans.setOfficer(player, name(context), false)))))
                .then(Commands.literal("leader").then(playerArgument(this::suggestMembers)
                        .executes(context -> support.withPlayer(context, player -> clans.transfer(player, name(context))))))
                .then(Commands.literal("disband")
                        .executes(context -> support.withPlayer(context, clans::disband))
                        .then(Commands.literal("confirm").executes(context -> support.withPlayer(context,
                                clans::confirmDisband))))
                .then(Commands.literal("color").then(Commands.argument("color", StringArgumentType.word())
                        .suggests((context, builder) -> CommandSupport.suggest(builder, colors()))
                        .executes(context -> support.withPlayer(context, player ->
                                clans.setColor(player, StringArgumentType.getString(context, "color"))))))
                .then(Commands.literal("info")
                        .executes(context -> {
                            clans.info(context.getSource().getSender(), null);
                            return 1;
                        })
                        .then(tagArgument(this::suggestClans).executes(context -> {
                            clans.info(context.getSource().getSender(), tag(context));
                            return 1;
                        })))
                .then(Commands.literal("top").executes(context -> support.withPlayer(context, menus::openTop)))
                .then(Commands.literal("chat").then(Commands.argument("message", StringArgumentType.greedyString())
                        .executes(context -> support.withPlayer(context, player ->
                                clans.chat(player, StringArgumentType.getString(context, "message"))))))
                .then(Commands.literal("war")
                        .then(Commands.literal("join").executes(context -> support.withPlayer(context, wars::join)))
                        .then(Commands.literal("accept").then(tagArgument(this::suggestClans)
                                .executes(context -> support.withPlayer(context,
                                        player -> wars.answer(player, tag(context), true)))))
                        .then(Commands.literal("deny").then(tagArgument(this::suggestClans)
                                .executes(context -> support.withPlayer(context,
                                        player -> wars.answer(player, tag(context), false)))))
                        .then(tagArgument(this::suggestOtherClans).then(kitArgument()
                                .executes(context -> withKit(context, (player, kit) ->
                                        wars.challenge(player, tag(context), kit, null)))
                                .then(Commands.argument("size", IntegerArgumentType.integer(1, 10))
                                        .executes(context -> withKit(context, (player, kit) -> wars.challenge(player,
                                                tag(context), kit, IntegerArgumentType.getInteger(context, "size"))))))))
                .build(), "Clans: menu, invites, members, clan chat, ranking and clan wars");
    }

    private RequiredArgumentBuilder<CommandSourceStack, String> playerArgument(
            SuggestionProvider<CommandSourceStack> suggestions) {
        return Commands.argument("player", StringArgumentType.word()).suggests(suggestions);
    }

    private RequiredArgumentBuilder<CommandSourceStack, String> tagArgument(
            SuggestionProvider<CommandSourceStack> suggestions) {
        return Commands.argument("tag", StringArgumentType.word()).suggests(suggestions);
    }

    private RequiredArgumentBuilder<CommandSourceStack, String> kitArgument() {
        return Commands.argument("kit", StringArgumentType.word())
                .suggests((context, builder) -> CommandSupport.suggest(builder, kits.ids()));
    }

    private static List<String> colors() {
        List<String> colors = new java.util.ArrayList<>(java.util.Arrays.stream(ClanColor.values()).map(ClanColor::id).toList());
        colors.add("none");
        return colors;
    }

    private static String name(CommandContext<CommandSourceStack> context) {
        return StringArgumentType.getString(context, "player");
    }

    private static String tag(CommandContext<CommandSourceStack> context) {
        return StringArgumentType.getString(context, "tag");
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
                .filter(player -> clans.clan(player.getUniqueId()).isEmpty())
                .map(Player::getName).toList());
    }

    private CompletableFuture<Suggestions> suggestInvites(CommandContext<CommandSourceStack> context,
                                                          SuggestionsBuilder builder) {
        if (!(context.getSource().getSender() instanceof Player player)) {
            return builder.buildFuture();
        }
        return CommandSupport.suggest(builder, clans.invitesFor(player).stream()
                .map(invite -> clans.clan(invite.clan()).map(Clan::tag).orElse("")).filter(tag -> !tag.isEmpty())
                .toList());
    }

    private CompletableFuture<Suggestions> suggestMembers(CommandContext<CommandSourceStack> context,
                                                          SuggestionsBuilder builder) {
        if (!(context.getSource().getSender() instanceof Player player)) {
            return builder.buildFuture();
        }
        List<String> names = clans.clan(player.getUniqueId()).map(Clan::memberList).orElse(List.of()).stream()
                .filter(member -> !member.player().equals(player.getUniqueId()))
                .map(ClanMember::name).toList();
        return CommandSupport.suggest(builder, names);
    }

    private CompletableFuture<Suggestions> suggestClans(CommandContext<CommandSourceStack> context,
                                                        SuggestionsBuilder builder) {
        return CommandSupport.suggest(builder, clans.ranking().stream().map(Clan::tag).toList());
    }

    private CompletableFuture<Suggestions> suggestOtherClans(CommandContext<CommandSourceStack> context,
                                                             SuggestionsBuilder builder) {
        Long own = context.getSource().getSender() instanceof Player player
                ? clans.clan(player.getUniqueId()).map(Clan::id).orElse(null) : null;
        return CommandSupport.suggest(builder, clans.ranking().stream()
                .filter(clan -> own == null || clan.id() != own).map(Clan::tag).toList());
    }
}
