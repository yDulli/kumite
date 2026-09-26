package gg.kumite.paper.config;

import java.time.Duration;

/**
 * config.yml → {@code party}.
 *
 * @param maxSize       most players in one party (leader included)
 * @param inviteTimeout how long an invite can be accepted
 * @param chatPrefix    chat messages starting with this go to the party only ("" = only /party chat)
 */
public record PartySettings(int maxSize, Duration inviteTimeout, String chatPrefix) {

    public static final PartySettings DEFAULT = new PartySettings(8, Duration.ofSeconds(60), "@");
}
