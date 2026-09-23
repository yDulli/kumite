package gg.kumite.core.match;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * The rules of a match without any platform code: states, rounds, eliminations, forfeits, draws.
 *
 * <p>Teams are lists of players (1v1 = two teams of one; parties later use bigger teams). A round ends when only one
 * team has players left standing; the match ends when a team has won {@code bestOf / 2 + 1} rounds, a team has no
 * players left in the match at all (forfeit), the time runs out (draw) or the match is aborted.
 */
public final class MatchCore {

    /** What an event changed. */
    public sealed interface Outcome {

        /** Nothing decided yet. */
        record Continue() implements Outcome {
        }

        /** A round went to a team; the match continues with the next round (state is {@link MatchState#PREPARING}). */
        record RoundWon(int team, int round) implements Outcome {
        }

        /** The match is over (state is {@link MatchState#ENDING}). {@code winner} is -1 for draws and aborts. */
        record MatchOver(int winner, EndReason reason) implements Outcome {

            public boolean isDraw() {
                return winner < 0;
            }
        }
    }

    private static final Outcome CONTINUE = new Outcome.Continue();

    private final List<List<UUID>> teams;
    private final int roundsToWin;
    private final int[] score;
    private final Set<UUID> eliminated = new HashSet<>();
    private final Set<UUID> left = new HashSet<>();
    private MatchState state = MatchState.PREPARING;
    private int round = 1;
    private int winner = -1;
    private EndReason endReason;

    /**
     * @param teams  at least two non-empty teams, no player in two teams
     * @param bestOf odd number of rounds, e.g. 1 or 3
     */
    public MatchCore(List<List<UUID>> teams, int bestOf) {
        if (teams.size() < 2 || teams.stream().anyMatch(List::isEmpty)) {
            throw new IllegalArgumentException("A match needs at least two non-empty teams");
        }
        if (bestOf < 1 || bestOf % 2 == 0) {
            throw new IllegalArgumentException("bestOf must be odd and positive: " + bestOf);
        }
        Set<UUID> seen = new HashSet<>();
        for (List<UUID> team : teams) {
            for (UUID player : team) {
                if (!seen.add(player)) {
                    throw new IllegalArgumentException("Player " + player + " is in two teams");
                }
            }
        }
        this.teams = teams.stream().map(List::copyOf).toList();
        this.roundsToWin = bestOf / 2 + 1;
        this.score = new int[teams.size()];
    }

    public void startCountdown() {
        require(MatchState.PREPARING);
        state = MatchState.COUNTDOWN;
    }

    public void startFight() {
        require(MatchState.COUNTDOWN);
        state = MatchState.FIGHTING;
    }

    /**
     * A player was defeated in the current round (death, fell out of the arena). Eliminations that arrive after the
     * round was already decided (e.g. both players died in the same explosion) are ignored.
     */
    public Outcome eliminate(UUID player) {
        requirePlayer(player);
        if (state != MatchState.FIGHTING) {
            return CONTINUE;
        }
        if (left.contains(player) || !eliminated.add(player)) {
            return CONTINUE;
        }
        return checkRound();
    }

    /**
     * A player left the match (quit, /leave). Before the match is decided this is a forfeit: if their team has
     * nobody left in the match, the other team wins – also during the countdown.
     */
    public Outcome leave(UUID player) {
        requirePlayer(player);
        if (state == MatchState.ENDING || state == MatchState.CLEANUP || state == MatchState.FINISHED) {
            return CONTINUE;
        }
        if (!left.add(player)) {
            return CONTINUE;
        }
        List<Integer> remaining = teamsInMatch();
        if (remaining.size() == 1) {
            return end(remaining.getFirst(), EndReason.FORFEIT);
        }
        return state == MatchState.FIGHTING ? checkRound() : CONTINUE;
    }

    /** The maximum duration was reached: draw. */
    public Outcome timeout() {
        require(MatchState.FIGHTING);
        return end(-1, EndReason.TIMEOUT);
    }

    /** The match cannot continue (server stop, arena failure): no result. */
    public Outcome abort() {
        if (state == MatchState.ENDING || state == MatchState.CLEANUP || state == MatchState.FINISHED) {
            return CONTINUE;
        }
        return end(-1, EndReason.ABORTED);
    }

    public void beginCleanup() {
        require(MatchState.ENDING);
        state = MatchState.CLEANUP;
    }

    public void finish() {
        require(MatchState.CLEANUP);
        state = MatchState.FINISHED;
    }

    private Outcome checkRound() {
        List<Integer> standing = new ArrayList<>();
        for (int team = 0; team < teams.size(); team++) {
            for (UUID player : teams.get(team)) {
                if (!eliminated.contains(player) && !left.contains(player)) {
                    standing.add(team);
                    break;
                }
            }
        }
        if (standing.size() != 1) {
            return CONTINUE;
        }
        int team = standing.getFirst();
        score[team]++;
        if (score[team] >= roundsToWin) {
            return end(team, EndReason.VICTORY);
        }
        int wonRound = round++;
        eliminated.clear();
        state = MatchState.PREPARING;
        return new Outcome.RoundWon(team, wonRound);
    }

    private Outcome end(int winningTeam, EndReason reason) {
        winner = winningTeam;
        endReason = reason;
        state = MatchState.ENDING;
        return new Outcome.MatchOver(winningTeam, reason);
    }

    private List<Integer> teamsInMatch() {
        List<Integer> remaining = new ArrayList<>();
        for (int team = 0; team < teams.size(); team++) {
            for (UUID player : teams.get(team)) {
                if (!left.contains(player)) {
                    remaining.add(team);
                    break;
                }
            }
        }
        return remaining;
    }

    public MatchState state() {
        return state;
    }

    /** Current round, starting at 1. */
    public int round() {
        return round;
    }

    public int score(int team) {
        return score[team];
    }

    public int roundsToWin() {
        return roundsToWin;
    }

    public List<List<UUID>> teams() {
        return teams;
    }

    /** Team index of a player, or -1. */
    public int teamOf(UUID player) {
        for (int team = 0; team < teams.size(); team++) {
            if (teams.get(team).contains(player)) {
                return team;
            }
        }
        return -1;
    }

    /** Whether the player is still standing in the current round. */
    public boolean isStanding(UUID player) {
        return teamOf(player) >= 0 && !eliminated.contains(player) && !left.contains(player);
    }

    public boolean hasLeft(UUID player) {
        return left.contains(player);
    }

    /** Winning team once the match is over; empty for draws, aborts and running matches. */
    public OptionalInt winner() {
        return winner >= 0 ? OptionalInt.of(winner) : OptionalInt.empty();
    }

    /** Why the match ended, or {@code null} while it runs. */
    public EndReason endReason() {
        return endReason;
    }

    private void require(MatchState expected) {
        if (state != expected) {
            throw new IllegalStateException("Match is " + state + ", expected " + expected);
        }
    }

    private void requirePlayer(UUID player) {
        if (teamOf(player) < 0) {
            throw new IllegalArgumentException("Not part of this match: " + player);
        }
    }
}
