package gg.kumite.core.event;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A single-elimination bracket. Entrants are placed by seed in the usual order (1 meets the last seed, 2 the
 * second-to-last …), the size is the next power of two and missing places are byes: the best seeds skip the first
 * round. The winner of match {@code i} of a round plays in match {@code i / 2} of the next round.
 */
public final class Bracket {

    /** A player in the bracket. */
    public record Entrant(UUID player, String name) {
    }

    /** One match of the bracket; players are {@code null} while not known yet (or for a bye). */
    public static final class Match {
        private final int round;
        private final int index;
        private Entrant first;
        private Entrant second;
        private Entrant winner;
        private boolean bye;
        private String matchId;

        Match(int round, int index) {
            this.round = round;
            this.index = index;
        }

        /** 0 = first round. */
        public int round() {
            return round;
        }

        public int index() {
            return index;
        }

        public Entrant first() {
            return first;
        }

        public Entrant second() {
            return second;
        }

        public Entrant winner() {
            return winner;
        }

        /** Decided without a fight (one side was a bye). */
        public boolean bye() {
            return bye;
        }

        /** The stored match of this pairing, once it was played. */
        public String matchId() {
            return matchId;
        }

        public void matchId(String value) {
            this.matchId = value;
        }

        /** Both players known and no winner yet. */
        public boolean playable() {
            return first != null && second != null && winner == null;
        }

        public boolean involves(UUID player) {
            return first != null && first.player().equals(player) || second != null && second.player().equals(player);
        }
    }

    private final List<List<Match>> rounds = new ArrayList<>();

    private Bracket() {
    }

    /**
     * Builds a bracket.
     *
     * @param entrants in seed order (best first); at least two
     */
    public static Bracket seed(List<Entrant> entrants) {
        if (entrants.size() < 2) {
            throw new IllegalArgumentException("a bracket needs at least two players");
        }
        int size = Integer.highestOneBit(entrants.size() - 1) << 1;
        Bracket bracket = new Bracket();
        for (int round = 0, matches = size / 2; matches >= 1; round++, matches /= 2) {
            List<Match> list = new ArrayList<>();
            for (int i = 0; i < matches; i++) {
                list.add(new Match(round, i));
            }
            bracket.rounds.add(list);
        }
        List<Integer> order = seedOrder(size);
        List<Match> first = bracket.rounds.getFirst();
        for (int slot = 0; slot < size; slot++) {
            int seed = order.get(slot);
            Entrant entrant = seed <= entrants.size() ? entrants.get(seed - 1) : null;
            Match match = first.get(slot / 2);
            if (slot % 2 == 0) {
                match.first = entrant;
            } else {
                match.second = entrant;
            }
        }
        // Byes: the seeded player goes on without a fight.
        for (Match match : first) {
            if (match.first == null || match.second == null) {
                match.bye = true;
                bracket.advance(match, match.first != null ? match.first : match.second);
            }
        }
        return bracket;
    }

    /** 1, 16, 8, 9, 4, 13, 5, 12, … for the given power of two. */
    static List<Integer> seedOrder(int size) {
        List<Integer> order = new ArrayList<>(List.of(1, 2));
        while (order.size() < size) {
            int total = order.size() * 2 + 1;
            List<Integer> next = new ArrayList<>();
            for (int seed : order) {
                next.add(seed);
                next.add(total - seed);
            }
            order = next;
        }
        return order;
    }

    /** Every round, first round first. */
    public List<List<Match>> rounds() {
        List<List<Match>> copy = new ArrayList<>();
        for (List<Match> round : rounds) {
            copy.add(Collections.unmodifiableList(round));
        }
        return Collections.unmodifiableList(copy);
    }

    /** Matches that can be played now (both players known, no winner yet). */
    public List<Match> playable() {
        List<Match> playable = new ArrayList<>();
        for (List<Match> round : rounds) {
            for (Match match : round) {
                if (match.playable()) {
                    playable.add(match);
                }
            }
        }
        return playable;
    }

    /** Records the winner of a playable match and moves them on. */
    public void result(Match match, UUID winner) {
        if (!match.playable() || !match.involves(winner)) {
            throw new IllegalArgumentException("not a player of this open match");
        }
        advance(match, match.first.player().equals(winner) ? match.first : match.second);
    }

    private void advance(Match match, Entrant winner) {
        match.winner = winner;
        if (match.round + 1 >= rounds.size() || winner == null) {
            return;
        }
        Match next = rounds.get(match.round + 1).get(match.index / 2);
        if (match.index % 2 == 0) {
            next.first = winner;
        } else {
            next.second = winner;
        }
    }

    /** The open match of a player (to forfeit it when they leave). */
    public Optional<Match> openMatchOf(UUID player) {
        for (List<Match> round : rounds) {
            for (Match match : round) {
                if (match.winner == null && match.involves(player)) {
                    return Optional.of(match);
                }
            }
        }
        return Optional.empty();
    }

    /** The winner of the final, once decided. */
    public Optional<Entrant> champion() {
        return Optional.ofNullable(rounds.getLast().getFirst().winner);
    }

    /** The round a match belongs to, from the end: 0 = final, 1 = semi-finals, … */
    public int roundsLeft(Match match) {
        return rounds.size() - 1 - match.round;
    }
}
