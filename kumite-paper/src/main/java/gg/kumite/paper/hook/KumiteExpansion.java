package gg.kumite.paper.hook;

import gg.kumite.core.clan.Clan;
import gg.kumite.core.rating.Belt;
import gg.kumite.core.rating.PlayerRating;
import gg.kumite.core.stats.KitStats;
import gg.kumite.paper.clan.ClanService;
import gg.kumite.paper.queue.QueueService;
import gg.kumite.paper.ranked.LeaderboardService;
import gg.kumite.paper.ranked.RatingService;
import gg.kumite.paper.ranked.SeasonService;
import gg.kumite.paper.storage.RatingRepository.LeaderboardEntry;
import gg.kumite.paper.storage.Season;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;

/**
 * PlaceholderAPI placeholders {@code %kumite_…%}. Values come from Kumite's in-memory caches only (never the
 * database), so they are cheap and safe to request from any thread. Player values need the player to be online.
 *
 * <p>Per kit: {@code rating_<kit>}, {@code belt_<kit>}, {@code belt_color_<kit>}, {@code dan_<kit>},
 * {@code rank_<kit>}, {@code placements_<kit>}, {@code wins_<kit>}, {@code losses_<kit>}, {@code draws_<kit>},
 * {@code winrate_<kit>}, {@code kills_<kit>}, {@code deaths_<kit>}, {@code streak_<kit>}, {@code best_streak_<kit>},
 * {@code queued_<kit>}, {@code fighting_<kit>}, {@code ranked_queued_<kit>}, {@code ranked_fighting_<kit>},
 * {@code top_<kit>_<n>_name}, {@code top_<kit>_<n>_rating}. Totals: {@code wins}, {@code losses}, {@code draws},
 * {@code kills}, {@code deaths}, {@code winrate}, {@code best_streak}. Clans: {@code clan_tag}, {@code clan_name},
 * {@code clan_role}, {@code clan_rating}, {@code clan_rank} (empty without a clan). Other: {@code season}.
 */
public final class KumiteExpansion extends PlaceholderExpansion {

    /** Prefixes of per-kit placeholders; longer prefixes first so "best_streak_" wins over "streak_". */
    private static final List<String> KIT_PREFIXES = List.of("ranked_queued_", "ranked_fighting_", "best_streak_",
            "belt_color_", "placements_", "fighting_", "winrate_", "queued_", "streak_", "rating_", "losses_",
            "deaths_", "draws_", "kills_", "wins_", "belt_", "rank_", "dan_");

    private final String version;
    private final RatingService ratings;
    private final SeasonService seasons;
    private final LeaderboardService leaderboards;
    private final QueueService queues;
    private final ClanService clans;

    public KumiteExpansion(String version, RatingService ratings, SeasonService seasons,
                           LeaderboardService leaderboards, QueueService queues, ClanService clans) {
        this.version = version;
        this.ratings = ratings;
        this.seasons = seasons;
        this.leaderboards = leaderboards;
        this.queues = queues;
        this.clans = clans;
    }

    /**
     * Registers the placeholders. Only call when PlaceholderAPI is enabled – this class can't even be loaded
     * without it.
     *
     * @return unregisters the placeholders again
     */
    public static Runnable install(String version, RatingService ratings, SeasonService seasons,
                                   LeaderboardService leaderboards, QueueService queues, ClanService clans) {
        KumiteExpansion expansion = new KumiteExpansion(version, ratings, seasons, leaderboards, queues, clans);
        expansion.register();
        return expansion::unregister;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "kumite";
    }

    @Override
    public @NotNull String getAuthor() {
        return "Kumite";
    }

    @Override
    public @NotNull String getVersion() {
        return version;
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, @NotNull String params) {
        String request = params.toLowerCase(Locale.ROOT);
        if (request.equals("season")) {
            return seasons.active().map(Season::name).orElse("");
        }
        if (request.startsWith("top_")) {
            return top(request.substring(4));
        }
        for (String prefix : KIT_PREFIXES) {
            if (request.startsWith(prefix) && request.length() > prefix.length()) {
                return perKit(player, prefix.substring(0, prefix.length() - 1), request.substring(prefix.length()));
            }
        }
        if (player == null) {
            return "";
        }
        if (request.startsWith("clan_")) {
            return clan(player, request.substring(5));
        }
        KitStats total = ratings.stats(player.getUniqueId()).values().stream().reduce(KitStats.EMPTY, KitStats::plus);
        return switch (request) {
            case "wins" -> String.valueOf(total.wins());
            case "losses" -> String.valueOf(total.losses());
            case "draws" -> String.valueOf(total.draws());
            case "kills" -> String.valueOf(total.kills());
            case "deaths" -> String.valueOf(total.deaths());
            case "winrate" -> String.valueOf(total.winRate());
            case "best_streak" -> String.valueOf(total.bestStreak());
            default -> null;
        };
    }

    /** Clan placeholders; empty without a clan. Clans are immutable snapshots, safe from any thread. */
    private String clan(OfflinePlayer player, String key) {
        Clan clan = clans.enabled() ? clans.clan(player.getUniqueId()).orElse(null) : null;
        if (clan == null) {
            return "";
        }
        return switch (key) {
            case "tag" -> clan.tag();
            case "name" -> clan.name();
            case "role" -> clan.member(player.getUniqueId()).map(member -> clans.roleName(member.role())).orElse("");
            case "rating" -> String.valueOf(clan.record().displayRating());
            case "rank" -> String.valueOf(clans.rank(clan));
            default -> null;
        };
    }

    private String perKit(OfflinePlayer player, String key, String kit) {
        switch (key) {
            case "queued" -> {
                return String.valueOf(queues.counts(kit, false).queued());
            }
            case "fighting" -> {
                return String.valueOf(queues.counts(kit, false).fighting());
            }
            case "ranked_queued" -> {
                return String.valueOf(queues.counts(kit, true).queued());
            }
            case "ranked_fighting" -> {
                return String.valueOf(queues.counts(kit, true).fighting());
            }
            default -> {
            }
        }
        if (player == null) {
            return "";
        }
        UUID id = player.getUniqueId();
        KitStats stats = ratings.stats(id, kit);
        PlayerRating rating = ratings.rating(id, kit);
        Belt belt = ratings.belt(rating);
        return switch (key) {
            case "rating" -> rating.isPlaced() ? String.valueOf(rating.displayRating()) : "-";
            case "belt" -> rating.isPlaced() ? belt.name() : "";
            case "belt_color" -> rating.isPlaced() ? belt.color() : "";
            case "placements" -> String.valueOf(rating.placementsLeft());
            case "rank" -> position(id, kit, rating).map(String::valueOf).orElse("-");
            case "dan" -> position(id, kit, rating).flatMap(place -> {
                OptionalInt dan = ratings.belts().dan(place);
                return dan.isPresent() ? Optional.of(String.valueOf(dan.getAsInt())) : Optional.empty();
            }).orElse("");
            case "wins" -> String.valueOf(stats.wins());
            case "losses" -> String.valueOf(stats.losses());
            case "draws" -> String.valueOf(stats.draws());
            case "winrate" -> String.valueOf(stats.winRate());
            case "kills" -> String.valueOf(stats.kills());
            case "deaths" -> String.valueOf(stats.deaths());
            case "streak" -> String.valueOf(stats.currentStreak());
            case "best_streak" -> String.valueOf(stats.bestStreak());
            default -> null;
        };
    }

    private Optional<Integer> position(UUID player, String kit, PlayerRating rating) {
        Season season = seasons.active().orElse(null);
        if (season == null || !rating.isPlaced()) {
            return Optional.empty();
        }
        OptionalInt position = leaderboards.position(player, season.id(), kit, rating.rating());
        return position.isPresent() ? Optional.of(position.getAsInt()) : Optional.empty();
    }

    /** {@code <kit>_<n>_name} or {@code <kit>_<n>_rating}; kit ids may contain underscores. */
    private String top(String rest) {
        int fieldAt = rest.lastIndexOf('_');
        int numberAt = fieldAt > 0 ? rest.lastIndexOf('_', fieldAt - 1) : -1;
        Season season = seasons.active().orElse(null);
        if (numberAt <= 0 || season == null) {
            return "";
        }
        String kit = rest.substring(0, numberAt);
        String field = rest.substring(fieldAt + 1);
        int place;
        try {
            place = Integer.parseInt(rest.substring(numberAt + 1, fieldAt));
        } catch (NumberFormatException e) {
            return "";
        }
        List<LeaderboardEntry> entries = leaderboards.board(season.id(), kit)
                .map(LeaderboardService.Board::entries).orElse(List.of());
        if (place < 1 || place > entries.size()) {
            return "";
        }
        LeaderboardEntry entry = entries.get(place - 1);
        return switch (field) {
            case "name" -> entry.name();
            case "rating" -> String.valueOf(entry.rating().displayRating());
            case "belt" -> ratings.belt(entry.rating()).name();
            default -> "";
        };
    }
}
