package gg.kumite.paper.ranked;

import static gg.kumite.paper.message.MessageService.component;
import static gg.kumite.paper.message.MessageService.formatted;
import static gg.kumite.paper.message.MessageService.placeholder;

import gg.kumite.core.rating.PlayerRating;
import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.menu.Items;
import gg.kumite.paper.menu.Menu;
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
                   RatingService ratings, RankedDisplay display, MessageService messages) {
    }

    /** Every ranked kit with its current leader. */
    static final class Kits extends Menu {

        private final Context context;
        private final Season season;
        private final Player viewer;

        Kits(Context context, Season season, Player viewer) {
            super(Math.clamp((context.kits().size() + 8) / 9, 1, 6),
                    context.messages().render(Message.LEADERBOARD_KITS_TITLE, placeholder("season", season.name())));
            this.context = context;
            this.season = season;
            this.viewer = viewer;
        }

        @Override
        protected void render() {
            clear();
            List<LoadedKit> kits = context.kits();
            for (int slot = 0; slot < kits.size() && slot < 54; slot++) {
                LoadedKit kit = kits.get(slot);
                Optional<LeaderboardService.Board> board = context.leaderboards().board(season.id(), kit.id());
                if (board.isEmpty()) {
                    context.leaderboards().load(season.id(), kit.id()).thenRun(this::refresh);
                }
                LeaderboardEntry leader = board.flatMap(loaded -> loaded.entries().stream().findFirst()).orElse(null);
                button(slot, Items.from(kit.icon()).text(context.messages().lines(Message.LEADERBOARD_KIT_ICON,
                        formatted("kit", kit.kit().displayName()),
                        placeholder("leader", leader == null ? "-" : leader.name()),
                        placeholder("rating", leader == null ? "-" : String.valueOf(leader.rating().displayRating())),
                        placeholder("placed", board.map(LeaderboardService.Board::placed).orElse(0)))).build(),
                        click -> new Board(context, kit, season, viewer).open(click.player()));
            }
        }

        private void refresh() {
            if (viewer.isOnline() && viewer.getOpenInventory().getTopInventory().getHolder(false) == this) {
                render();
            }
        }
    }

    /** The top 21 of a kit in a season. */
    static final class Board extends Menu {

        private static final int[] SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32,
            33, 34};

        private final Context context;
        private final LoadedKit kit;
        private final Season season;
        private final Player viewer;

        Board(Context context, LoadedKit kit, Season season, Player viewer) {
            super(6, context.messages().render(Message.LEADERBOARD_TITLE, formatted("kit", kit.kit().displayName()),
                    placeholder("season", season.name())));
            this.context = context;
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
                item(22, Items.of(Material.CLOCK).text(messages.lines(Message.LEADERBOARD_LOADING)).build());
                context.leaderboards().load(season.id(), kit.id()).thenRun(this::refresh);
            } else if (board.get().entries().isEmpty()) {
                item(22, Items.of(Material.PAPER).text(messages.lines(Message.LEADERBOARD_EMPTY)).build());
            } else {
                List<LeaderboardEntry> entries = board.get().entries();
                for (int i = 0; i < entries.size() && i < SLOTS.length; i++) {
                    LeaderboardEntry entry = entries.get(i);
                    PlayerRating rating = entry.rating();
                    item(SLOTS[i], Items.head(entry.player(), entry.name()).text(messages.lines(Message.LEADERBOARD_ENTRY,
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
                item(49, Items.head(viewer.getUniqueId(), viewer.getName()).text(messages.lines(Message.LEADERBOARD_SELF,
                        placeholder("position", position.isPresent() ? String.valueOf(position.getAsInt()) : "-"),
                        component("standing", context.display().standing(own, position)))).build());
            }
            button(45, Items.of(Material.OAK_DOOR).text(messages.lines(Message.LEADERBOARD_BACK)).build(),
                    click -> new Kits(context, season, viewer).open(click.player()));
            context.seasons().neighbour(season.id(), -1).ifPresent(previous -> button(48,
                    Items.of(Material.ARROW).text(messages.lines(Message.LEADERBOARD_PREVIOUS_SEASON,
                            placeholder("season", previous.name()))).build(),
                    click -> new Board(context, kit, previous, viewer).open(click.player())));
            context.seasons().neighbour(season.id(), 1).ifPresent(next -> button(50,
                    Items.of(Material.ARROW).text(messages.lines(Message.LEADERBOARD_NEXT_SEASON,
                            placeholder("season", next.name()))).build(),
                    click -> new Board(context, kit, next, viewer).open(click.player())));
        }

        private void refresh() {
            if (viewer.isOnline() && viewer.getOpenInventory().getTopInventory().getHolder(false) == this) {
                render();
            }
        }
    }
}
