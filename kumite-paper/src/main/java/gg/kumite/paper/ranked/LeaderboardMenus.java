package gg.kumite.paper.ranked;

import static gg.kumite.paper.message.MessageService.component;
import static gg.kumite.paper.message.MessageService.formatted;
import static gg.kumite.paper.message.MessageService.placeholder;

import gg.kumite.core.rating.PlayerRating;
import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.menu.Items;
import gg.kumite.paper.menu.Menu;
import gg.kumite.paper.menu.MenuLayout;
import gg.kumite.paper.menu.MenuLayouts;
import gg.kumite.paper.menu.MenuSounds.Feedback;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.storage.RatingRepository.LeaderboardEntry;
import gg.kumite.paper.storage.Season;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * {@code /leaderboard [kit]}: choose a ranked kit, then its top 21 of a season with the viewer's own place;
 * earlier seasons can be browsed.
 */
final class LeaderboardMenus {

    private LeaderboardMenus() {
    }

    /** Shared services of the leaderboard menus. */
    record Context(List<LoadedKit> kits, SeasonService seasons, LeaderboardService leaderboards,
                   RatingService ratings, RankedDisplay display, MessageService messages, MenuLayouts menus) {
    }

    /** Every ranked kit with its current leader. */
    static final class Kits extends Menu {

        private final Context context;
        private final MenuLayout layout;
        private final Season season;
        private final Player viewer;

        Kits(Context context, Season season, Player viewer) {
            super(context.menus().get("leaderboard-kits").rows(context.kits().size(), "kits"),
                    context.messages().render(Message.LEADERBOARD_KITS_TITLE, placeholder("season", season.name())));
            this.context = context;
            this.layout = context.menus().get("leaderboard-kits");
            this.season = season;
            this.viewer = viewer;
        }

        @Override
        protected void render() {
            clear();
            List<LoadedKit> kits = context.kits();
            item(layout, "info", -1, Items.of(Material.GOLD_INGOT).text(context.messages().lines(Message.LEADERBOARD_KITS_INFO,
                    placeholder("season", season.name()))).build());
            List<Integer> slots = layout.content("kits", kits.size(), size());
            for (int i = 0; i < slots.size(); i++) {
                LoadedKit kit = kits.get(i);
                Optional<LeaderboardService.Board> board = context.leaderboards().board(season.id(), kit.id());
                if (board.isEmpty()) {
                    context.leaderboards().load(season.id(), kit.id()).thenRun(this::refresh);
                }
                LeaderboardEntry leader = board.flatMap(loaded -> loaded.entries().stream().findFirst()).orElse(null);
                button(slots.get(i), Items.from(kit.icon()).text(context.messages().lines(Message.LEADERBOARD_KIT_ICON,
                        formatted("kit", kit.kit().displayName()),
                        placeholder("leader", leader == null ? "-" : leader.name()),
                        placeholder("rating", leader == null ? "-" : String.valueOf(leader.rating().displayRating())),
                        placeholder("placed", board.map(LeaderboardService.Board::placed).orElse(0)))).build(),
                        click -> {
                            click.feedback(Feedback.NAVIGATE);
                            new Board(context, kit, season, viewer).open(click.player());
                        });
            }
            button(layout, "back", -1, Items.of(Material.ARROW)
                    .text(context.messages().lines(Message.KIT_PREVIEW_BACK_ICON)).build(), click -> {
                        click.feedback(Feedback.NAVIGATE);
                        click.player().performCommand("stats");
                    });
            fill(layout);
        }

        private void refresh() {
            if (viewer.isOnline() && viewer.getOpenInventory().getTopInventory().getHolder(false) == this) {
                render();
            }
        }
    }

    /** The top 21 of a kit in a season. */
    static final class Board extends Menu {

        private final Context context;
        private final MenuLayout layout;
        private final LoadedKit kit;
        private final Season season;
        private final Player viewer;

        Board(Context context, LoadedKit kit, Season season, Player viewer) {
            super(context.menus().get("leaderboard").rows(21, "entries"), context.messages().render(Message.LEADERBOARD_TITLE, formatted("kit", kit.kit().displayName()),
                    placeholder("season", season.name())));
            this.context = context;
            this.layout = context.menus().get("leaderboard");
            this.kit = kit;
            this.season = season;
            this.viewer = viewer;
        }

        @Override
        protected void render() {
            clear();
            MessageService messages = context.messages();
            Optional<LeaderboardService.Board> board = context.leaderboards().board(season.id(), kit.id());
            if (board.isEmpty()) {
                item(layout, "status", 22, Items.of(Material.CLOCK).text(messages.lines(Message.LEADERBOARD_LOADING)).build());
                context.leaderboards().load(season.id(), kit.id()).thenRun(this::refresh);
            } else if (board.get().entries().isEmpty()) {
                item(layout, "status", 22, Items.of(Material.PAPER).text(messages.lines(Message.LEADERBOARD_EMPTY)).build());
            } else {
                List<LeaderboardEntry> entries = board.get().entries();
                List<Integer> slots = layout.content("entries", entries.size(), size());
                for (int i = 0; i < slots.size(); i++) {
                    LeaderboardEntry entry = entries.get(i);
                    PlayerRating rating = entry.rating();
                    item(slots.get(i), Items.head(entry.player(), entry.name()).text(messages.lines(Message.LEADERBOARD_ENTRY,
                            placeholder("position", entry.position()),
                            placeholder("player", entry.name()),
                            component("standing", context.display().standing(rating, OptionalInt.of(entry.position()))),
                            placeholder("wins", rating.wins()),
                            placeholder("losses", rating.losses()),
                            placeholder("games", rating.games()),
                            placeholder("peak", (int) Math.round(rating.peak())))).build());
                }
            }
            if (season.active()) {
                PlayerRating own = context.ratings().rating(viewer.getUniqueId(), kit.id());
                OptionalInt position = own.isPlaced()
                        ? context.leaderboards().position(viewer.getUniqueId(), season.id(), kit.id(), own.rating())
                        : OptionalInt.empty();
                item(layout, "self", 49, Items.head(viewer.getUniqueId(), viewer.getName()).text(messages.lines(Message.LEADERBOARD_SELF,
                        placeholder("position", position.isPresent() ? String.valueOf(position.getAsInt()) : "-"),
                        component("standing", context.display().standing(own, position)))).build());
            }
            button(layout, "back", 45, Items.of(Material.OAK_DOOR).text(messages.lines(Message.LEADERBOARD_BACK)).build(),
                    click -> {
                        click.feedback(Feedback.NAVIGATE);
                        new Kits(context, season, viewer).open(click.player());
                    });
            context.seasons().neighbour(season.id(), -1).ifPresent(previous -> button(layout, "previous-season", 48,
                    Items.of(Material.ARROW).text(messages.lines(Message.LEADERBOARD_PREVIOUS_SEASON,
                            placeholder("season", previous.name()))).build(),
                    click -> {
                        click.feedback(Feedback.NAVIGATE);
                        new Board(context, kit, previous, viewer).open(click.player());
                    }));
            context.seasons().neighbour(season.id(), 1).ifPresent(next -> button(layout, "next-season", 50,
                    Items.of(Material.ARROW).text(messages.lines(Message.LEADERBOARD_NEXT_SEASON,
                            placeholder("season", next.name()))).build(),
                    click -> {
                        click.feedback(Feedback.NAVIGATE);
                        new Board(context, kit, next, viewer).open(click.player());
                    }));
            fill(layout);
        }

        private void refresh() {
            if (viewer.isOnline() && viewer.getOpenInventory().getTopInventory().getHolder(false) == this) {
                render();
            }
        }
    }
}
