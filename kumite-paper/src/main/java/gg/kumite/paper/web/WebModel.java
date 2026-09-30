package gg.kumite.paper.web;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * What the web API returns, as plain records (sent as JSON). Only public game data: names, UUIDs, stats and
 * ratings – never addresses, settings or anything from the config besides the server name.
 */
public final class WebModel {

    private WebModel() {
    }

    /**
     * {@code /api/server}: what every page needs.
     *
     * @param language language of the server's texts (config.yml → language), for the pages
     */
    public record ServerInfo(String name, String language, List<KitInfo> kits, List<SeasonInfo> seasons,
                             Integer currentSeason, List<BeltInfo> belts, int placements) {

        /** A kit by id, if the server has it. */
        public Optional<KitInfo> kit(String id) {
            return kits.stream().filter(kit -> kit.id().equals(id)).findFirst();
        }
    }

    /**
     * @param color  the kit's color from its display name ({@code #RRGGBB}), or {@code null}
     * @param placed placed players in the current season (ranked kits, as far as known), else 0
     */
    public record KitInfo(String id, String name, String color, boolean ranked, int placed) {

        public KitInfo(String id, String name, String color, boolean ranked) {
            this(id, name, color, ranked, 0);
        }
    }

    public record SeasonInfo(int id, String name, boolean active, long startsAt, Long endsAt) {
    }

    public record BeltInfo(String name, String color, int minRating) {
    }

    /** Wins, losses and the rest of a player's record (one kit or all together). */
    public record Record(int matches, int wins, int losses, int draws, int kills, int deaths, int winRate,
                         int currentStreak, int bestStreak) {
    }

    /**
     * A ranked standing in the current season.
     *
     * @param placementsLeft placement games still to play (the rating shows once this is 0)
     * @param position       leaderboard position, if known
     * @param dan            Dan grade of the top players, if any
     */
    public record Rating(int rating, boolean placed, int placementsLeft, int games, int wins, int losses, int peak,
                         BeltInfo belt, Integer position, Integer dan) {
    }

    public record KitStanding(String kit, Record record, Rating rating) {
    }

    /**
     * @param result win, loss, draw or aborted
     */
    public record HistoryItem(String matchId, String kit, String mode, boolean ranked, long endedAt, long durationMs,
                              String result, List<String> opponents, Integer ratingBefore, Integer ratingAfter) {
    }

    /** A rating at a point in time (epoch millis). */
    public record RatingPoint(long at, int rating) {
    }

    /**
     * {@code /api/players/<name>}.
     *
     * @param ratingHistory per ranked kit of the season: the rating over time, oldest first
     */
    public record PlayerProfile(String uuid, String name, SeasonInfo season, Record total, List<KitStanding> kits,
                                List<HistoryItem> history, Map<String, List<RatingPoint>> ratingHistory, ClanRef clan) {
    }

    /**
     * A clan by tag and name (e.g. the clan of a player, {@code null} without one).
     *
     * @param color the tag's color as {@code #RRGGBB}, {@code null} for the default
     */
    public record ClanRef(String tag, String name, String color) {
    }

    /**
     * A clan in the ranking.
     *
     * @param strength the average best rating of its strongest members, {@code null} if none is placed
     * @param color    the tag's color as {@code #RRGGBB}, {@code null} for the default
     */
    public record ClanSummary(String tag, String name, String color, int rating, int rank, int wars, int wins, int losses,
                              int draws, int members, Integer strength, PlayerRef leader, long createdAt) {
    }

    /** {@code /api/clans}: every clan, best first. */
    public record Clans(List<ClanSummary> clans) {
    }

    /** A member of a clan; role = leader, officer or member. */
    public record ClanMember(String uuid, String name, String role, long joinedAt) {
    }

    /** One duel of a clan war from the clan's view; result = win, loss or draw. */
    public record ClanDuel(String matchId, PlayerRef player, PlayerRef opponent, String result) {
    }

    /** A clan war from the clan's view; result = win, loss or draw. */
    public record ClanWar(String id, ClanRef opponent, String result, int points, int opponentPoints, String kit,
                          long endedAt, int ratingChange, List<ClanDuel> duels) {
    }

    /** {@code /api/clans/<tag>}: a clan with its members and latest wars. */
    public record ClanDetail(ClanSummary clan, List<ClanMember> members, List<ClanWar> wars) {
    }

    public record PlayerRef(String uuid, String name) {
    }

    /**
     * A match of a head to head.
     *
     * @param result win, loss, draw or aborted – from the first player's view
     */
    public record VersusMatch(String matchId, String kit, String mode, boolean ranked, long endedAt, long durationMs,
                              String result) {
    }

    /** {@code /api/versus/<a>/<b>}: two players' record against each other and their latest duels. */
    public record Versus(PlayerRef first, PlayerRef second, int firstWins, int secondWins, int draws,
                         List<VersusMatch> matches) {
    }

    /**
     * What a player did in a match.
     *
     * @param health health at the end in hearts, or {@code null} if not stored
     */
    public record Combat(int hits, int longestCombo, double damageDealt, double damageTaken, int criticalHits,
                         int potionsThrown, int potionsMissed, int potionAccuracy, int pearlsThrown,
                         int goldenApplesEaten, int arrowsShot, int arrowsHit, int bowAccuracy, Double health) {
    }

    public record MatchPlayer(String uuid, String name, int team, boolean winner, Integer ratingBefore,
                              Integer ratingAfter, Combat combat) {
    }

    /**
     * {@code /api/matches/<id>}.
     *
     * @param winnerTeam the winning team, or {@code null} for a draw or a cancelled match
     * @param teams      the players by team, in team order
     */
    public record Match(String id, String kit, String arena, String mode, boolean ranked, SeasonInfo season,
                        long startedAt, long endedAt, long durationMs, String endReason, Integer winnerTeam,
                        List<List<MatchPlayer>> teams) {
    }

    public record LeaderboardRow(int position, String uuid, String name, int rating, BeltInfo belt, Integer dan,
                                 int wins, int losses) {
    }

    /** A player of a running match; {@code bot} for practice bots (no profile). */
    public record LivePlayer(String uuid, String name, boolean bot) {
    }

    /**
     * A running match.
     *
     * @param startedAt epoch millis of the first fight (or of the start while counting down)
     */
    public record LiveMatch(String kit, String mode, boolean ranked, long startedAt, String score, int spectators,
                            List<List<LivePlayer>> teams) {
    }

    /** Players waiting in the queues of a kit. */
    public record LiveQueue(String kit, int unranked, int ranked, int duo) {
    }

    /** {@code /api/live}: what is happening right now. */
    public record Live(int online, int maxPlayers, List<LiveMatch> matches, List<LiveQueue> queues, long updatedAt) {
    }

    /**
     * One pairing of a tournament or one fight of a Sumo event.
     *
     * @param first   {@code null} while the earlier round is still open
     * @param winner  {@code null} while undecided
     * @param matchId the match (for its page), {@code null} for byes and walkovers
     * @param bye     a first-round free pass
     * @param running the fight is going on right now
     */
    public record EventMatch(PlayerRef first, PlayerRef second, PlayerRef winner, String matchId, boolean bye,
                             boolean running) {
    }

    /** King of the hill: seconds a player held the hill alone. */
    public record EventScore(PlayerRef player, int points) {
    }

    /**
     * An event in a list.
     *
     * @param type   tournament, sumo or koth
     * @param status signup, running or finished
     * @param left   players still in
     */
    public record EventSummary(String id, String type, String kit, String host, String status, int players, int left,
                               PlayerRef winner, Long startedAt, Long endedAt) {
    }

    /** {@code /api/events}: the running event (or {@code null}) and the latest finished ones. */
    public record Events(EventSummary current, List<EventSummary> recent) {
    }

    /**
     * {@code /api/events/<id>}: everything about one event.
     *
     * @param rounds tournament bracket, first round first
     * @param fights Sumo fights in order
     * @param points king of the hill, most points first
     * @param target king of the hill: points that win
     */
    public record EventDetail(EventSummary event, List<PlayerRef> players, List<List<EventMatch>> rounds,
                              List<EventMatch> fights, List<EventScore> points, Integer target) {
    }

    /** {@code /api/leaderboards/<kit>?season=<id>}. */
    public record Leaderboard(String kit, SeasonInfo season, int placed, List<LeaderboardRow> entries) {
    }
}
