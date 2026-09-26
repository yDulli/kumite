package gg.kumite.paper.match;

import static gg.kumite.paper.message.MessageService.component;
import static gg.kumite.paper.message.MessageService.formatted;
import static gg.kumite.paper.message.MessageService.openUrl;
import static gg.kumite.paper.message.MessageService.placeholder;
import static gg.kumite.paper.message.MessageService.runCommand;

import gg.kumite.core.match.CombatStats;
import gg.kumite.core.match.EndReason;
import gg.kumite.paper.config.MatchSettings;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.ranked.RankedDisplay;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;

/**
 * The match summary: one chat message with the result, every player's statistics, buttons to view their final
 * inventories, the match link and a rematch button.
 */
public final class MatchSummary {

    private final MessageService messages;
    private final Supplier<MatchSettings> settings;
    private final RankedDisplay display;

    MatchSummary(MessageService messages, Supplier<MatchSettings> settings, RankedDisplay display) {
        this.messages = messages;
        this.settings = settings;
        this.display = display;
    }

    /**
     * Renders the summary for one viewer.
     *
     * @param participant whether the viewer fought in the match (gets the rematch button)
     */
    Component render(FinishedMatch match, UUID viewer, boolean participant) {
        List<Component> lines = new ArrayList<>();
        lines.add(messages.render(Message.MATCH_SUMMARY_HEADER,
                formatted("result", result(match, viewer, participant)),
                formatted("kit", match.kitName()),
                formatted("arena", match.arenaName()),
                placeholder("duration", duration(match.durationMillis())),
                placeholder("score", match.score())));
        for (FinishedMatch.PlayerResult player : match.players()) {
            CombatStats.Summary stats = player.stats();
            lines.add(messages.render(Message.MATCH_SUMMARY_PLAYER,
                    placeholder("name", player.name()),
                    placeholder("health", hearts(player.health())),
                    placeholder("hits", stats.hits()),
                    placeholder("combo", stats.longestCombo()),
                    placeholder("crits", stats.criticalHits()),
                    placeholder("dealt", hearts(stats.damageDealt())),
                    placeholder("taken", hearts(stats.damageTaken())),
                    runCommand("inventory", "/matchinv " + match.id() + " " + player.uuid())));
            if (stats.potionsThrown() > 0) {
                lines.add(messages.render(Message.MATCH_SUMMARY_POTIONS,
                        placeholder("thrown", stats.potionsThrown()),
                        placeholder("missed", stats.potionsMissed()),
                        placeholder("accuracy", stats.potionAccuracy())));
            }
            if (stats.pearlsThrown() > 0 || stats.goldenApplesEaten() > 0 || stats.arrowsShot() > 0) {
                lines.add(messages.render(Message.MATCH_SUMMARY_ITEMS,
                        placeholder("pearls", stats.pearlsThrown()),
                        placeholder("gapples", stats.goldenApplesEaten()),
                        placeholder("arrows", stats.arrowsShot()),
                        placeholder("hit", stats.arrowsHit()),
                        placeholder("accuracy", stats.bowAccuracy())));
            }
            if (player.rating() != null) {
                lines.add(rating(player.rating()));
            }
        }
        // Bot fights are never stored: no page to link to.
        String url = match.stored() ? settings.get().linkFor(match.id()) : null;
        if (url != null) {
            lines.add(messages.render(Message.MATCH_SUMMARY_LINK, placeholder("url", url), openUrl("link", url)));
        }
        if (participant && match.players().size() == 2) {
            match.players().stream().filter(player -> !player.uuid().equals(viewer)).findFirst().ifPresent(opponent ->
                    lines.add(messages.render(Message.MATCH_SUMMARY_REMATCH,
                            placeholder("opponent", opponent.name()),
                            runCommand("rematch", match.rematchCommand() != null ? match.rematchCommand()
                                    : "/duel " + opponent.name() + " " + match.kitId()))));
        }
        lines.add(messages.render(Message.MATCH_SUMMARY_FOOTER));
        lines.removeIf(line -> line.equals(Component.empty()));
        return Component.join(JoinConfiguration.newlines(), lines);
    }

    /** The ranked line of a player: placement progress, the placement result or the rating change. */
    private Component rating(FinishedMatch.RatingLine line) {
        if (line.placementsLeft() > 0) {
            int total = display.placements();
            return messages.render(Message.MATCH_SUMMARY_PLACEMENT,
                    placeholder("done", total - line.placementsLeft()), placeholder("total", total));
        }
        if (line.justPlaced()) {
            return messages.render(Message.MATCH_SUMMARY_PLACED, component("belt", display.belt(line.belt())),
                    placeholder("rating", line.after()));
        }
        int change = line.after() - line.before();
        Component note = line.factor() < 1
                ? messages.render(Message.MATCH_SUMMARY_REPEAT_NOTE, placeholder("percent", Math.round(line.factor() * 100)))
                : Component.empty();
        return messages.render(Message.MATCH_SUMMARY_RATING,
                placeholder("before", line.before()),
                placeholder("after", line.after()),
                placeholder("change", (change >= 0 ? "+" : "−") + Math.abs(change)),
                component("belt", display.belt(line.belt())),
                component("note", note));
    }

    private String result(FinishedMatch match, UUID viewer, boolean participant) {
        Message message;
        if (match.reason() == EndReason.ABORTED) {
            message = Message.MATCH_RESULT_ABORTED;
        } else if (match.winner() < 0) {
            message = Message.MATCH_RESULT_DRAW;
        } else if (!participant) {
            return messages.raw(Message.MATCH_RESULT_WINNER).replace("<winner>", escape(match.winnerNames()));
        } else {
            boolean won = match.player(viewer).map(player -> player.team() == match.winner()).orElse(false);
            message = won ? Message.MATCH_RESULT_VICTORY : Message.MATCH_RESULT_DEFEAT;
        }
        String text = messages.raw(message);
        if (match.reason() == EndReason.FORFEIT) {
            text += messages.raw(Message.MATCH_RESULT_FORFEIT);
        } else if (match.reason() == EndReason.TIMEOUT) {
            text += messages.raw(Message.MATCH_RESULT_TIMEOUT);
        }
        return text;
    }

    /** Player names are plain text; this keeps them from being read as tags. */
    private static String escape(String text) {
        return text.replace("<", "\\<");
    }

    /** Health points as hearts with one decimal, e.g. "6.5". Unknown (negative) values show as "-". */
    public static String hearts(double health) {
        if (health < 0) {
            return "-";
        }
        return String.format(Locale.ROOT, "%.1f", health / 2.0);
    }

    public static String duration(long millis) {
        long seconds = millis / 1000;
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }
}
