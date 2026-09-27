package gg.kumite.paper.config;

import java.time.Duration;

/**
 * config.yml → {@code clans}.
 *
 * @param enabled          clans on or off (commands, tags, wars)
 * @param maxMembers       most members per clan (leader included)
 * @param inviteTimeout    how long an invite can be accepted
 * @param chatPrefix       chat messages starting with this go to the clan only ("" = only /clan chat)
 * @param tabListTag       the clan tag in front of names in the tab list
 * @param nameTag          the clan tag in front of names above the heads
 * @param challengeTimeout how long a war challenge waits for an answer
 * @param gatherTime       how long members can sign up for an accepted war
 * @param defaultSize      duels per war when the challenger names no size
 * @param maxSize          most duels per war
 * @param kFactor          largest rating change of one war (Elo K)
 * @param announce         tell the whole server who won a war
 * @param repeatWindow     wars between the same two clans within this time count less for the rating (zero = off)
 */
public record ClanSettings(boolean enabled, int maxMembers, Duration inviteTimeout, String chatPrefix, boolean tabListTag,
                           boolean nameTag, Duration challengeTimeout, Duration gatherTime, int defaultSize, int maxSize,
                           double kFactor, boolean announce, Duration repeatWindow) {

    public static final ClanSettings DEFAULT = new ClanSettings(true, 20, Duration.ofSeconds(60), "#", true, true,
            Duration.ofSeconds(60), Duration.ofSeconds(60), 3, 5, 32, true, Duration.ofHours(24));
}
