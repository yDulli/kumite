package gg.kumite.paper.web;

import gg.kumite.paper.message.Message;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

/**
 * The texts of the pages and previews ({@code web.*} in the message files) as plain text.
 */
@FunctionalInterface
public interface WebTexts {

    String get(Message message, TagResolver... placeholders);
}
