package gg.kumite.core.clan;

import java.util.Locale;
import java.util.Optional;

/** A member's role in a clan, highest first. */
public enum ClanRole {
    /** Founded or took over the clan: everything, including disbanding and handing over the lead. */
    LEADER,
    /** Invites, kicks members, challenges other clans and accepts challenges. */
    OFFICER,
    /** Chats, fights in clan wars, leaves. */
    MEMBER;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<ClanRole> byId(String id) {
        for (ClanRole role : values()) {
            if (role.id().equalsIgnoreCase(id)) {
                return Optional.of(role);
            }
        }
        return Optional.empty();
    }

    public boolean canInvite() {
        return this != MEMBER;
    }

    /** Challenging other clans and accepting their challenges. */
    public boolean canManageWars() {
        return this != MEMBER;
    }

    /** Only lower roles can be kicked: officers kick members, the leader kicks everyone. */
    public boolean canKick(ClanRole target) {
        return this != MEMBER && target.ordinal() > ordinal();
    }

    /** Making members officers and back, handing over the lead, disbanding. */
    public boolean canManageRoles() {
        return this == LEADER;
    }
}
