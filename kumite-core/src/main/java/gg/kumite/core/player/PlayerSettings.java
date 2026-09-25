package gg.kumite.core.player;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * A player's personal settings.
 *
 * @param duelRequests    others may challenge the player to duels
 * @param allowSpectators others may watch the player's matches
 * @param scoreboard      show the sidebar scoreboard
 * @param showPlayers     see other players in the lobby
 * @param trims           armor trim per kit id, as {@code pattern|material} (e.g. {@code silence|gold})
 */
public record PlayerSettings(boolean duelRequests, boolean allowSpectators, boolean scoreboard, boolean showPlayers,
                             Map<String, String> trims) {

    public static final PlayerSettings DEFAULT = new PlayerSettings(true, true, true, true, Map.of());

    public PlayerSettings {
        trims = Map.copyOf(Objects.requireNonNull(trims));
    }

    /** A setting that can be switched on and off. */
    public enum Toggle {
        DUEL_REQUESTS("duel-requests"),
        ALLOW_SPECTATORS("allow-spectators"),
        SCOREBOARD("scoreboard"),
        SHOW_PLAYERS("show-players");

        private final String id;

        Toggle(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }
    }

    public boolean get(Toggle toggle) {
        return switch (toggle) {
            case DUEL_REQUESTS -> duelRequests;
            case ALLOW_SPECTATORS -> allowSpectators;
            case SCOREBOARD -> scoreboard;
            case SHOW_PLAYERS -> showPlayers;
        };
    }

    public PlayerSettings with(Toggle toggle, boolean value) {
        return new PlayerSettings(
                toggle == Toggle.DUEL_REQUESTS ? value : duelRequests,
                toggle == Toggle.ALLOW_SPECTATORS ? value : allowSpectators,
                toggle == Toggle.SCOREBOARD ? value : scoreboard,
                toggle == Toggle.SHOW_PLAYERS ? value : showPlayers,
                trims);
    }

    /** The armor trim chosen for a kit, or {@code null}. */
    public String trim(String kit) {
        return trims.get(kit);
    }

    /** Sets ({@code trim} = {@code pattern|material}) or removes ({@code null}) the trim of a kit. */
    public PlayerSettings withTrim(String kit, String trim) {
        Map<String, String> updated = new HashMap<>(trims);
        if (trim == null) {
            updated.remove(kit);
        } else {
            updated.put(kit, trim);
        }
        return new PlayerSettings(duelRequests, allowSpectators, scoreboard, showPlayers, updated);
    }
}
