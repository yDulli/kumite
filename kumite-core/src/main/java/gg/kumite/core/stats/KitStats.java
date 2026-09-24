package gg.kumite.core.stats;

/**
 * All-time statistics of a player in one kit (ranked and unranked).
 *
 * @param wins          matches won
 * @param losses        matches lost
 * @param draws         matches drawn (time limit)
 * @param kills         opponents defeated
 * @param deaths        times defeated
 * @param currentStreak wins in a row right now
 * @param bestStreak    most wins in a row ever
 */
public record KitStats(int wins, int losses, int draws, int kills, int deaths, int currentStreak, int bestStreak) {

    public static final KitStats EMPTY = new KitStats(0, 0, 0, 0, 0, 0, 0);

    /** How a match ended for the player. */
    public enum Result {
        WIN,
        LOSS,
        DRAW
    }

    /** The stats after a match. A draw leaves the streak as it is. */
    public KitStats after(Result result, int newKills, int newDeaths) {
        int streak = switch (result) {
            case WIN -> currentStreak + 1;
            case LOSS -> 0;
            case DRAW -> currentStreak;
        };
        return new KitStats(wins + (result == Result.WIN ? 1 : 0), losses + (result == Result.LOSS ? 1 : 0),
                draws + (result == Result.DRAW ? 1 : 0), kills + newKills, deaths + newDeaths, streak,
                Math.max(bestStreak, streak));
    }

    public int matches() {
        return wins + losses + draws;
    }

    /** Share of won matches, 0–100. */
    public int winRate() {
        return matches() == 0 ? 0 : Math.round(100f * wins / matches());
    }

    /** Merges the stats of several kits (streaks: the best of them). */
    public KitStats plus(KitStats other) {
        return new KitStats(wins + other.wins, losses + other.losses, draws + other.draws, kills + other.kills,
                deaths + other.deaths, Math.max(currentStreak, other.currentStreak), Math.max(bestStreak, other.bestStreak));
    }
}
