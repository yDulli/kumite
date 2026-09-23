package gg.kumite.core.match;

/**
 * Life cycle of a match. With several rounds the match returns from {@link #FIGHTING} to {@link #PREPARING}
 * until a team has won enough rounds.
 */
public enum MatchState {
    /** Arena and players are being set up. */
    PREPARING,
    /** Players are in place; "3 · 2 · 1 · Hajime!". Nobody can move or take damage. */
    COUNTDOWN,
    /** The fight is on. */
    FIGHTING,
    /** "Yame!" – the result is known; short pause before everyone leaves. */
    ENDING,
    /** Players return to the lobby, the arena is reset, the record is saved. */
    CLEANUP,
    /** Nothing left to do. */
    FINISHED
}
