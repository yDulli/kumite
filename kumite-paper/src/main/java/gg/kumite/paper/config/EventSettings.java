package gg.kumite.paper.config;

import java.time.Duration;

/**
 * config.yml → {@code events}.
 *
 * @param signupTime  how long players can sign up after an event was announced
 * @param minPlayers  fewest players an event starts with
 * @param maxPlayers  most players of an event
 * @param sumoPause   pause between two Sumo event fights
 * @param kothRadius  hill radius in blocks around the middle of the arena
 * @param kothPoints  seconds alone on the hill that win when the host names no number
 */
public record EventSettings(Duration signupTime, int minPlayers, int maxPlayers, Duration sumoPause, double kothRadius,
                            int kothPoints) {

    public static final EventSettings DEFAULT = new EventSettings(Duration.ofSeconds(60), 2, 64, Duration.ofSeconds(3),
            4, 60);
}
