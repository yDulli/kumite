package gg.kumite.paper.kit;

import static gg.kumite.paper.message.MessageService.formatted;
import static gg.kumite.paper.message.MessageService.placeholder;
import static gg.kumite.paper.message.MessageService.runCommand;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import gg.kumite.core.kit.Kit;
import gg.kumite.core.kit.KitRule;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.paper.Permissions;
import gg.kumite.paper.command.CommandSupport;
import gg.kumite.paper.lobby.HotbarService;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * {@code /kumite kit …} for admins and {@code /kiteditor} for players.
 */
public final class KitCommands {

    private final KitService kits;
    private final KitLayoutService layouts;
    private final KitEditor editor;
    private final MessageService messages;
    private final KumiteLogger log;
    private final CommandSupport support;

    public KitCommands(KitService kits, KitLayoutService layouts, KitEditor editor, MessageService messages,
                       KumiteLogger log) {
        this.kits = kits;
        this.layouts = layouts;
        this.editor = editor;
        this.messages = messages;
        this.log = log;
        this.support = new CommandSupport(messages);
    }

    /** {@code /kiteditor [kit]}. */
    public LiteralCommandNode<CommandSourceStack> kitEditor() {
        return Commands.literal("kiteditor")
                .requires(source -> source.getSender().hasPermission(Permissions.USE))
                .executes(context -> support.withPlayer(context, player -> editor.openSelection(player)))
                .then(Commands.argument("kit", StringArgumentType.word())
                        .suggests(this::suggestKits)
                        .executes(context -> support.withPlayer(context, player -> withKit(context, kit -> editor.open(player, kit)))))
                .build();
    }

    /** {@code /kumite kit …}. */
    public LiteralArgumentBuilder<CommandSourceStack> admin() {
        return Commands.literal("kit")
                .then(Commands.literal("create").then(Commands.argument("id", StringArgumentType.word())
                        .executes(this::create)))
                .then(Commands.literal("edit").then(kitArgument().executes(this::edit)))
                .then(Commands.literal("save").then(kitArgument().executes(this::save)))
                .then(Commands.literal("delete").then(kitArgument()
                        .executes(context -> delete(context, false))
                        .then(Commands.literal("confirm").executes(context -> delete(context, true)))))
                .then(Commands.literal("list").executes(this::list))
                .then(Commands.literal("defaults").executes(this::installDefaults))
                .then(Commands.literal("rule").then(kitArgument()
                        .executes(context -> support.withPlayer(context, player -> withKit(context,
                                kit -> new KitRulesMenu(kits, messages, kit).open(player))))
                        .then(Commands.argument("rule", StringArgumentType.word())
                                .suggests(this::suggestRules)
                                .then(Commands.argument("value", StringArgumentType.greedyString())
                                        .suggests(this::suggestValues)
                                        .executes(this::setRule)))))
                .then(Commands.literal("icon").then(kitArgument().executes(this::icon)))
                .then(Commands.literal("preview").then(kitArgument().executes(context -> support.withPlayer(context,
                        player -> withKit(context, kit -> editor.preview(player, kit, null))))))
                .then(Commands.literal("room").then(kitArgument()
                        .then(Commands.literal("edit").executes(this::editRoom))
                        .then(Commands.literal("save").executes(this::saveRoom))
                        .then(Commands.literal("clear").executes(this::clearRoom))));
    }

    /** Puts the kit room's pool into the admin's inventory to change it. */
    private int editRoom(CommandContext<CommandSourceStack> context) {
        return support.withPlayer(context, player -> withKit(context, kit -> {
            List<ItemStack> pool = kits.room(kit.id());
            if (pool.isEmpty()) {
                messages.send(player, Message.KIT_ROOM_EMPTY, placeholder("kit", kit.id()));
                return;
            }
            player.getInventory().clear();
            pool.stream().limit(36).forEach(item -> player.getInventory().addItem(item));
            messages.send(player, Message.KIT_ROOM_LOADED, placeholder("kit", kit.id()), placeholder("count", pool.size()));
        }));
    }

    /** Every item in the admin's inventory becomes part of the kit room's pool. */
    private int saveRoom(CommandContext<CommandSourceStack> context) {
        return support.withPlayer(context, player -> withKit(context, kit -> {
            List<ItemStack> pool = Arrays.stream(inventory(player))
                    .filter(item -> item != null && !item.isEmpty()).toList();
            if (pool.isEmpty()) {
                messages.send(player, Message.KIT_EMPTY_INVENTORY);
                return;
            }
            kits.setRoom(kit.id(), pool);
            log.info(player.getName() + " saved the kit room of " + kit.id() + " (" + pool.size() + " items)");
            messages.send(player, Message.KIT_ROOM_SAVED, placeholder("kit", kit.id()), placeholder("count", pool.size()));
            if (!kit.kit().kitRoom()) {
                messages.send(player, Message.KIT_ROOM_RULE_OFF, placeholder("kit", kit.id()));
            }
        }));
    }

    private int clearRoom(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        return withKit(context, kit -> {
            kits.setRoom(kit.id(), List.of());
            log.info(sender.getName() + " cleared the kit room of " + kit.id());
            messages.send(sender, Message.KIT_ROOM_CLEARED, placeholder("kit", kit.id()));
        });
    }

    private RequiredArgumentBuilder<CommandSourceStack, String> kitArgument() {
        return Commands.argument("kit", StringArgumentType.word()).suggests(this::suggestKits);
    }

    private int create(CommandContext<CommandSourceStack> context) {
        return support.withPlayer(context, player -> {
            String id = StringArgumentType.getString(context, "id").toLowerCase(Locale.ROOT);
            if (!Kit.isValidId(id)) {
                messages.send(player, Message.KIT_INVALID_ID, placeholder("id", id));
                return;
            }
            if (kits.kit(id).isPresent()) {
                messages.send(player, Message.KIT_EXISTS, placeholder("kit", id));
                return;
            }
            ItemStack[] contents = inventory(player);
            if (Arrays.stream(contents).allMatch(item -> item == null || item.isEmpty())) {
                messages.send(player, Message.KIT_EMPTY_INVENTORY);
                return;
            }
            kits.create(id, contents, iconOf(player, contents));
            log.info(player.getName() + " created kit " + id);
            messages.send(player, Message.KIT_CREATED, placeholder("kit", id));
        });
    }

    private int edit(CommandContext<CommandSourceStack> context) {
        return support.withPlayer(context, player -> withKit(context, kit -> {
            player.getInventory().setContents(kit.contents());
            messages.send(player, Message.KIT_EDIT_LOADED, placeholder("kit", kit.id()));
        }));
    }

    private int save(CommandContext<CommandSourceStack> context) {
        return support.withPlayer(context, player -> withKit(context, kit -> {
            ItemStack[] contents = inventory(player);
            if (Arrays.stream(contents).allMatch(item -> item == null || item.isEmpty())) {
                messages.send(player, Message.KIT_EMPTY_INVENTORY);
                return;
            }
            kits.updateContents(kit.id(), contents);
            log.info(player.getName() + " saved the items of kit " + kit.id());
            messages.send(player, Message.KIT_SAVED, placeholder("kit", kit.id()));
        }));
    }

    private int delete(CommandContext<CommandSourceStack> context, boolean confirmed) {
        CommandSender sender = context.getSource().getSender();
        return withKit(context, kit -> {
            if (!confirmed) {
                messages.send(sender, Message.KIT_DELETE_CONFIRM, placeholder("kit", kit.id()),
                        runCommand("confirm", "/kumite kit delete " + kit.id() + " confirm"));
                return;
            }
            kits.delete(kit.id());
            layouts.deleteKit(kit.id());
            log.info(sender.getName() + " deleted kit " + kit.id());
            messages.send(sender, Message.KIT_DELETED, placeholder("kit", kit.id()));
        });
    }

    /** Installs the premade kits that are missing (existing kits are never replaced). */
    private int installDefaults(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        kits.installDefaults().whenComplete((installed, error) -> {
            if (error != null) {
                log.error("Installing the premade kits failed", error);
            } else if (installed.isEmpty()) {
                messages.send(sender, Message.KIT_DEFAULTS_NONE);
            } else {
                log.info(sender.getName() + " installed the premade kits " + String.join(", ", installed));
                messages.send(sender, Message.KIT_DEFAULTS_INSTALLED, placeholder("count", installed.size()),
                        placeholder("kits", String.join(", ", installed)));
            }
        });
        return Command.SINGLE_SUCCESS;
    }

    private int list(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        Collection<LoadedKit> all = kits.kits();
        if (all.isEmpty()) {
            messages.send(sender, Message.KIT_LIST_EMPTY);
            return Command.SINGLE_SUCCESS;
        }
        messages.send(sender, Message.KIT_LIST_HEADER, placeholder("count", all.size()));
        for (LoadedKit kit : all) {
            long items = Arrays.stream(kit.contents()).filter(item -> item != null).count();
            messages.send(sender, Message.KIT_LIST_ENTRY,
                    placeholder("kit", kit.id()),
                    formatted("name", kit.kit().displayName()),
                    placeholder("ranked", kit.kit().ranked() ? "ranked" : "unranked"),
                    placeholder("tags", String.join(", ", kit.kit().arenaTags())),
                    placeholder("items", items));
        }
        return Command.SINGLE_SUCCESS;
    }

    private int setRule(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        return withKit(context, kit -> {
            String ruleId = StringArgumentType.getString(context, "rule");
            String value = StringArgumentType.getString(context, "value").strip();
            KitRule rule = KitRule.byId(ruleId).orElse(null);
            if (rule == null) {
                messages.send(sender, Message.KIT_UNKNOWN_RULE, placeholder("rule", ruleId), placeholder("rules",
                        Arrays.stream(KitRule.values()).map(KitRule::id).collect(Collectors.joining(", "))));
                return;
            }
            if (rule == KitRule.KNOCKBACK && !kits.knockbackProfiles().contains(value.toLowerCase(Locale.ROOT))) {
                messages.send(sender, Message.KIT_UNKNOWN_KNOCKBACK, placeholder("profile", value),
                        placeholder("profiles", String.join(", ", kits.knockbackProfiles().stream().sorted().toList())));
                return;
            }
            Kit changed;
            try {
                changed = rule.apply(kit.kit(), value);
            } catch (IllegalArgumentException e) {
                messages.send(sender, Message.KIT_RULE_INVALID, placeholder("rule", rule.id()),
                        placeholder("reason", e.getMessage()));
                return;
            }
            kits.updateSettings(changed);
            messages.send(sender, Message.KIT_RULE_SET, placeholder("kit", kit.id()), placeholder("rule", rule.id()),
                    placeholder("value", rule.format(changed)));
        });
    }

    private int icon(CommandContext<CommandSourceStack> context) {
        return support.withPlayer(context, player -> withKit(context, kit -> {
            ItemStack hand = player.getInventory().getItemInMainHand();
            if (hand.isEmpty()) {
                messages.send(player, Message.KIT_ICON_NO_ITEM);
                return;
            }
            String icon = hand.getType().getKey().getKey();
            kits.updateSettings(kit.kit().withIcon(icon));
            messages.send(player, Message.KIT_ICON_SET, placeholder("kit", kit.id()), placeholder("icon", icon));
        }));
    }

    /** The admin's inventory without Kumite's hotbar items (an admin in the lobby still holds them). */
    private static ItemStack[] inventory(Player player) {
        ItemStack[] contents = player.getInventory().getContents();
        for (int slot = 0; slot < contents.length; slot++) {
            if (HotbarService.isHotbarItem(contents[slot])) {
                contents[slot] = null;
            }
        }
        return contents;
    }

    private static String iconOf(Player player, ItemStack[] contents) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (!hand.isEmpty()) {
            return hand.getType().getKey().getKey();
        }
        return Arrays.stream(contents).filter(item -> item != null && !item.isEmpty()).findFirst()
                .map(item -> item.getType().getKey().getKey())
                .orElse(Material.IRON_SWORD.getKey().getKey());
    }

    private CompletableFuture<Suggestions> suggestKits(CommandContext<CommandSourceStack> context,
                                                      SuggestionsBuilder builder) {
        return CommandSupport.suggest(builder, kits.ids());
    }

    private CompletableFuture<Suggestions> suggestRules(CommandContext<CommandSourceStack> context,
                                                       SuggestionsBuilder builder) {
        return CommandSupport.suggest(builder, Arrays.stream(KitRule.values()).map(KitRule::id).toList());
    }

    private CompletableFuture<Suggestions> suggestValues(CommandContext<CommandSourceStack> context,
                                                        SuggestionsBuilder builder) {
        KitRule.byId(StringArgumentType.getString(context, "rule")).ifPresent(rule ->
                rule.suggestions(kits.knockbackProfiles()).stream()
                        .filter(value -> value.startsWith(builder.getRemainingLowerCase()))
                        .forEach(builder::suggest));
        return builder.buildFuture();
    }

    /** Runs the action with the kit named by the {@code kit} argument, or reports that it does not exist. */
    private int withKit(CommandContext<CommandSourceStack> context, Consumer<LoadedKit> action) {
        String id = StringArgumentType.getString(context, "kit").toLowerCase(Locale.ROOT);
        LoadedKit kit = kits.kit(id).orElse(null);
        if (kit == null) {
            messages.send(context.getSource().getSender(), Message.KIT_UNKNOWN, placeholder("kit", id),
                    placeholder("kits", kits.ids().isEmpty() ? "-" : String.join(", ", kits.ids().stream().sorted().toList())));
            return 0;
        }
        action.accept(kit);
        return Command.SINGLE_SUCCESS;
    }
}
