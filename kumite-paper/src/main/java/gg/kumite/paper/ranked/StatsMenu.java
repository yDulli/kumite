package gg.kumite.paper.ranked;

import static gg.kumite.paper.message.MessageService.component;
import static gg.kumite.paper.message.MessageService.formatted;
import static gg.kumite.paper.message.MessageService.placeholder;

import gg.kumite.core.match.MatchMode;
import gg.kumite.core.rating.PlayerRating;
import gg.kumite.core.stats.KitStats;
import gg.kumite.core.util.Durations;
import gg.kumite.paper.kit.KitService;
import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.match.MatchService;
import gg.kumite.paper.match.MatchSummary;
import gg.kumite.paper.menu.Items;
import gg.kumite.paper.menu.Menu;
import gg.kumite.paper.menu.MenuLayout;
import gg.kumite.paper.menu.MenuSounds.Feedback;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.storage.MatchRepository.HistoryEntry;
import java.time.Duration;
import java.util.List;
import java.util.OptionalInt;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * {@code /stats [player]}: all-time totals, every kit with its stats and ranked standing, and the latest matches
 * (click one to see the player's inventory at its end).
 */
final class StatsMenu extends Menu {

    private final PlayerProfile profile;
    private final KitService kits;
    private final MessageService messages;
    private final MenuLayout layout;
    private final RankedDisplay display;
    private final LeaderboardService leaderboards;
    private final boolean own;

    /**
     * @param own the viewer looks at their own stats: the menu is their profile with leaderboards and settings
     */
    StatsMenu(PlayerProfile profile, KitService kits, MessageService messages, MenuLayout layout, RankedDisplay display,
              LeaderboardService leaderboards, boolean own) {
        super(layout.rows(kits.kits().size(), "kits"), messages.render(Message.STATS_TITLE,
                placeholder("player", profile.name())));
        this.profile = profile;
        this.kits = kits;
        this.messages = messages;
        this.layout = layout;
        this.display = display;
        this.leaderboards = leaderboards;
        this.own = own;
    }

    @Override
    protected void render() {
        clear();
        KitStats total = profile.total();
        item(layout, "overview", 4, Items.head(profile.uuid(), profile.name()).text(messages.lines(Message.STATS_OVERVIEW,
                placeholder("player", profile.name()), placeholder("matches", total.matches()),
                placeholder("wins", total.wins()), placeholder("losses", total.losses()),
                placeholder("draws", total.draws()), placeholder("winrate", total.winRate()),
                placeholder("kills", total.kills()), placeholder("deaths", total.deaths()),
                placeholder("best", total.bestStreak()))).build());

        List<LoadedKit> all = List.copyOf(kits.kits());
        List<Integer> kitSlots = layout.content("kits", all.size(), size());
        for (int i = 0; i < kitSlots.size(); i++) {
            LoadedKit kit = all.get(i);
            KitStats stats = profile.stats().getOrDefault(kit.id(), KitStats.EMPTY);
            item(kitSlots.get(i), Items.from(kit.icon()).text(messages.lines(Message.STATS_KIT,
                    formatted("kit", kit.kit().displayName()),
                    placeholder("wins", stats.wins()), placeholder("losses", stats.losses()),
                    placeholder("draws", stats.draws()), placeholder("winrate", stats.winRate()),
                    placeholder("kills", stats.kills()), placeholder("deaths", stats.deaths()),
                    placeholder("streak", stats.currentStreak()), placeholder("best", stats.bestStreak()),
                    component("standing", standing(kit)))).build());
        }

        if (profile.history().isEmpty()) {
            item(layout, "history-empty", 40, Items.of(Material.PAPER).text(messages.lines(Message.STATS_HISTORY_EMPTY))
                    .build());
        }
        long now = System.currentTimeMillis();
        List<Integer> historySlots = layout.content("history", profile.history().size(), size());
        for (int i = 0; i < historySlots.size(); i++) {
            HistoryEntry entry = profile.history().get(i);
            Material icon = switch (entry.result()) {
                case "win" -> Material.LIME_DYE;
                case "loss" -> Material.RED_DYE;
                default -> Material.GRAY_DYE;
            };
            String kitName = kits.kit(entry.kit()).map(kit -> kit.kit().displayName()).orElse(entry.kit());
            Component rating = entry.ratingBefore() == null || entry.ratingAfter() == null ? Component.empty()
                    : messages.render(Message.STATS_HISTORY_RATING, placeholder("before", entry.ratingBefore()),
                    placeholder("after", entry.ratingAfter()), placeholder("change", signed(entry.ratingAfter() - entry.ratingBefore())));
            button(historySlots.get(i), Items.of(icon).text(messages.lines(Message.STATS_HISTORY,
                    component("result", messages.render(result(entry.result()))),
                    placeholder("opponent", String.join(", ", entry.opponents())),
                    formatted("kit", kitName),
                    component("mode", messages.render(entry.ranked() ? Message.STATS_MODE_RANKED
                            : entry.mode() == MatchMode.SOLO ? Message.STATS_MODE_UNRANKED
                            : MatchService.modeLabel(entry.mode()))),
                    component("rating", rating),
                    placeholder("ago", ago(now - entry.endedAt())),
                    placeholder("duration", MatchSummary.duration(entry.durationMillis())))).build(),
                    click -> {
                        click.feedback(Feedback.NAVIGATE);
                        click.player().performCommand("matchinv " + entry.matchId() + " " + profile.uuid());
                    });
        }
        if (own) {
            button(layout, "leaderboards", 48, Items.of(Material.GOLD_INGOT)
                    .text(messages.lines(Message.STATS_LEADERBOARDS_ICON)).build(), click -> {
                        click.feedback(Feedback.NAVIGATE);
                        click.player().performCommand("leaderboard");
                    });
            button(layout, "settings", 50, Items.of(Material.COMPARATOR)
                    .text(messages.lines(Message.STATS_SETTINGS_ICON)).build(), click -> {
                        click.feedback(Feedback.NAVIGATE);
                        click.player().performCommand("settings");
                    });
        }
        fill(layout);
    }

    private Component standing(LoadedKit kit) {
        if (!kit.kit().ranked() || profile.season() == null) {
            return messages.render(Message.STATS_UNRANKED_KIT);
        }
        PlayerRating rating = profile.ratings().get(kit.id());
        if (rating == null) {
            return display.standing(display.newPlayer(), OptionalInt.empty());
        }
        OptionalInt position = rating.isPlaced()
                ? leaderboards.position(profile.uuid(), profile.season().id(), kit.id(), rating.rating())
                : OptionalInt.empty();
        return display.standing(rating, position);
    }

    private static Message result(String result) {
        return switch (result) {
            case "win" -> Message.MATCH_RESULT_VICTORY;
            case "loss" -> Message.MATCH_RESULT_DEFEAT;
            case "draw" -> Message.MATCH_RESULT_DRAW;
            default -> Message.MATCH_RESULT_ABORTED;
        };
    }

    private static String signed(int change) {
        return (change >= 0 ? "+" : "−") + Math.abs(change);
    }

    /** "45s", "12m", "3h", "5d" – the largest unit only. */
    static String ago(long millis) {
        Duration duration = Duration.ofMillis(Math.max(0, millis));
        if (duration.toDays() > 0) {
            return duration.toDays() + "d";
        }
        if (duration.toHours() > 0) {
            return duration.toHours() + "h";
        }
        if (duration.toMinutes() > 0) {
            return duration.toMinutes() + "m";
        }
        return Durations.format(Duration.ofSeconds(duration.toSeconds()));
    }

    /** Refreshes the menu if the viewer still looks at it (e.g. after a leaderboard position arrived). */
    void refresh(Player viewer) {
        if (viewer.isOnline() && viewer.getOpenInventory().getTopInventory().getHolder(false) == this) {
            render();
        }
    }
}
