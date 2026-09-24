package gg.kumite.paper.command;

import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;

/**
 * A top-level command with its description for the command registrar.
 *
 * @param node        the command tree
 * @param description shown in /help
 */
public record CommandRegistration(LiteralCommandNode<CommandSourceStack> node, String description) {
}
