package gg.kumite.core.clan;

import java.util.UUID;

/**
 * One member of a clan.
 *
 * @param name     the player's last known name
 * @param joinedAt epoch milliseconds
 */
public record ClanMember(UUID player, String name, ClanRole role, long joinedAt) {

    public ClanMember withRole(ClanRole value) {
        return new ClanMember(player, name, value, joinedAt);
    }

    public ClanMember withName(String value) {
        return new ClanMember(player, value, role, joinedAt);
    }
}
