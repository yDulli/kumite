package gg.kumite.core.clan;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * A clan: tag, name, war record and members. Immutable – every change returns a new clan, so other threads (chat, web
 * pages, placeholders) can read a clan while the main thread replaces it.
 *
 * @param id        database id
 * @param createdAt epoch milliseconds
 * @param record    rating and war record
 * @param color     the tag's color, {@code null} for the theme's accent color
 * @param members   by player; {@link #memberList()} lists them leader first, then officers, then members, oldest first
 */
public record Clan(long id, String tag, String name, long createdAt, ClanRecord record, ClanColor color,
                   Map<UUID, ClanMember> members) {

    private static final Comparator<ClanMember> ORDER = Comparator.comparing(ClanMember::role)
            .thenComparingLong(ClanMember::joinedAt).thenComparing(member -> member.name().toLowerCase(Locale.ROOT));

    public Clan {
        members = Map.copyOf(members);
        long leaders = members.values().stream().filter(member -> member.role() == ClanRole.LEADER).count();
        if (!members.isEmpty() && leaders != 1) {
            throw new IllegalArgumentException("a clan has exactly one leader, not " + leaders);
        }
    }

    /** A new clan with its founder as leader. */
    public static Clan found(long id, String tag, String name, ClanMember founder) {
        return new Clan(id, tag, name, founder.joinedAt(), ClanRecord.NEW, null,
                Map.of(founder.player(), founder.withRole(ClanRole.LEADER)));
    }

    public String tagKey() {
        return ClanNames.key(tag);
    }

    /** Leader first, then officers, then members; oldest first within a role. */
    public List<ClanMember> memberList() {
        List<ClanMember> list = new ArrayList<>(members.values());
        list.sort(ORDER);
        return list;
    }

    public Optional<ClanMember> member(UUID player) {
        return Optional.ofNullable(members.get(player));
    }

    public boolean isMember(UUID player) {
        return members.containsKey(player);
    }

    public ClanMember leader() {
        return members.values().stream().filter(member -> member.role() == ClanRole.LEADER).findFirst().orElseThrow();
    }

    public int size() {
        return members.size();
    }

    public Clan withMember(ClanMember member) {
        Map<UUID, ClanMember> changed = new LinkedHashMap<>(members);
        changed.put(member.player(), member);
        return new Clan(id, tag, name, createdAt, record, color, changed);
    }

    public Clan without(UUID player) {
        Map<UUID, ClanMember> changed = new LinkedHashMap<>(members);
        changed.remove(player);
        return new Clan(id, tag, name, createdAt, record, color, changed);
    }

    /** Officer or member (the lead changes only with {@link #withLeader}). */
    public Clan withRole(UUID player, ClanRole role) {
        if (role == ClanRole.LEADER) {
            throw new IllegalArgumentException("use withLeader to hand over the lead");
        }
        ClanMember member = members.get(player);
        if (member == null || member.role() == ClanRole.LEADER) {
            throw new IllegalArgumentException("not a member or the leader");
        }
        return withMember(member.withRole(role));
    }

    /** Hands the lead to another member; the old leader becomes an officer. */
    public Clan withLeader(UUID player) {
        ClanMember next = members.get(player);
        if (next == null) {
            throw new IllegalArgumentException("not a member");
        }
        Map<UUID, ClanMember> changed = new LinkedHashMap<>(members);
        ClanMember old = leader();
        changed.put(old.player(), old.withRole(ClanRole.OFFICER));
        changed.put(player, next.withRole(ClanRole.LEADER));
        return new Clan(id, tag, name, createdAt, record, color, changed);
    }

    public Clan withRecord(ClanRecord value) {
        return new Clan(id, tag, name, createdAt, value, color, members);
    }

    public Clan withColor(ClanColor value) {
        return new Clan(id, tag, name, createdAt, record, value, members);
    }
}
