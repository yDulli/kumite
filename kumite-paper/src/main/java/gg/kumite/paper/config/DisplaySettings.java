package gg.kumite.paper.config;

/**
 * Scoreboard and tab list settings from config.yml.
 *
 * @param scoreboard      show Kumite's sidebar
 * @param healthBelowName show the health of other players below their name in matches
 * @param tablist         show Kumite's tab list header and footer
 */
public record DisplaySettings(boolean scoreboard, boolean healthBelowName, boolean tablist) {

    public static final DisplaySettings DEFAULT = new DisplaySettings(true, true, true);
}
