package gg.kumite.core.clan;

/**
 * A clan's standing from clan wars: an Elo rating and the war record.
 *
 * @param rating starts at {@link #START_RATING}
 */
public record ClanRecord(double rating, int wars, int wins, int losses, int draws) {

    public static final double START_RATING = 1000;

    public static final ClanRecord NEW = new ClanRecord(START_RATING, 0, 0, 0, 0);

    public int displayRating() {
        return (int) Math.round(rating);
    }

    /** The record after one more war. */
    public ClanRecord after(double newRating, ClanWarTally.Outcome outcome, boolean first) {
        boolean won = outcome == (first ? ClanWarTally.Outcome.FIRST : ClanWarTally.Outcome.SECOND);
        boolean lost = outcome == (first ? ClanWarTally.Outcome.SECOND : ClanWarTally.Outcome.FIRST);
        return new ClanRecord(newRating, wars + 1, wins + (won ? 1 : 0), losses + (lost ? 1 : 0),
                draws + (outcome == ClanWarTally.Outcome.DRAW ? 1 : 0));
    }
}
