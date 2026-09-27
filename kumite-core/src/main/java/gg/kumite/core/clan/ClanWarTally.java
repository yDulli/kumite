package gg.kumite.core.clan;

import java.util.List;

/**
 * Counts the duels of a clan war: every won duel is a point, the side with more points wins the war. Draws and aborted
 * duels give no point to either side.
 */
public final class ClanWarTally {

    /** The result of one duel, from the first clan's view. */
    public enum Duel {
        FIRST, SECOND, DRAW
    }

    /** Who won the war. */
    public enum Outcome {
        FIRST, SECOND, DRAW
    }

    /** Points of both sides and the outcome. */
    public record Result(int first, int second, Outcome outcome) {

        /** The first clan's score for the rating: 1 won, 0.5 draw, 0 lost. */
        public double scoreOfFirst() {
            return switch (outcome) {
                case FIRST -> 1;
                case SECOND -> 0;
                case DRAW -> 0.5;
            };
        }
    }

    private ClanWarTally() {
    }

    public static Result count(List<Duel> duels) {
        int first = 0;
        int second = 0;
        for (Duel duel : duels) {
            if (duel == Duel.FIRST) {
                first++;
            } else if (duel == Duel.SECOND) {
                second++;
            }
        }
        Outcome outcome = first > second ? Outcome.FIRST : second > first ? Outcome.SECOND : Outcome.DRAW;
        return new Result(first, second, outcome);
    }
}
