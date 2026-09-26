package gg.kumite.paper.party;

import static gg.kumite.paper.message.MessageService.placeholder;
import static gg.kumite.paper.message.MessageService.runCommand;

import gg.kumite.core.log.DebugCategory;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.core.party.Parties;
import gg.kumite.core.party.Party;
import gg.kumite.core.scheduler.TaskHandle;
import gg.kumite.paper.config.PartySettings;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.scheduler.PaperScheduler;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

/**
 * Parties: creating, invites, joining, leaving, kicks, the leader and the party chat. Parties live in memory only;
 * a player who quits leaves their party. Main thread, except {@link #isInParty}, which the chat thread may call.
 */
public final class PartyService {

    private final Parties parties = new Parties();
    // Readable from the async chat thread.
    private final Map<UUID, UUID> partyIds = new ConcurrentHashMap<>();
    private final MessageService messages;
    private final PaperScheduler scheduler;
    private final Supplier<PartySettings> settings;
    private final KumiteLogger log;
    private final List<Consumer<UUID>> listeners = new ArrayList<>();
    private TaskHandle ticker;

    public PartyService(MessageService messages, PaperScheduler scheduler, Supplier<PartySettings> settings,
                        KumiteLogger log) {
        this.messages = messages;
        this.scheduler = scheduler;
        this.settings = settings;
        this.log = log;
    }

    /** Runs on the main thread for every player whose party changed (joined, left, new leader, disbanded). */
    public void onChange(Consumer<UUID> listener) {
        listeners.add(listener);
    }

    /** Starts expiring invites. */
    public void start() {
        ticker = scheduler.runSyncTimer(this::expireInvites, 20, 20);
    }

    public void shutdown() {
        if (ticker != null) {
            ticker.cancel();
        }
    }

    public PartySettings settings() {
        return settings.get();
    }

    public Optional<Party> party(UUID player) {
        return parties.partyOf(player);
    }

    public Optional<Party> party(Player player) {
        return parties.partyOf(player.getUniqueId());
    }

    /** Safe from any thread (party chat). */
    public boolean isInParty(UUID player) {
        return partyIds.containsKey(player);
    }

    public boolean isLeader(Player player) {
        return party(player).map(party -> party.isLeader(player.getUniqueId())).orElse(false);
    }

    /** Every party. */
    public List<Party> parties() {
        return List.copyOf(parties.all());
    }

    /** Online members of a party, leader first. */
    public List<Player> online(Party party) {
        List<Player> result = new ArrayList<>();
        for (UUID member : party.members()) {
            Player player = Bukkit.getPlayer(member);
            if (player != null) {
                result.add(player);
            }
        }
        result.sort((a, b) -> Boolean.compare(!party.isLeader(a.getUniqueId()), !party.isLeader(b.getUniqueId())));
        return result;
    }

    public static String name(UUID player) {
        Player online = Bukkit.getPlayer(player);
        if (online != null) {
            return online.getName();
        }
        OfflinePlayer offline = Bukkit.getOfflinePlayer(player);
        return offline.getName() != null ? offline.getName() : player.toString().substring(0, 8);
    }

    // ─── Creating and inviting ────────────────────────────────────────────────

    /** Creates a party with the player as leader. */
    public Optional<Party> create(Player player) {
        if (party(player).isPresent()) {
            messages.send(player, Message.PARTY_ALREADY_IN);
            return Optional.empty();
        }
        Party party = parties.create(player.getUniqueId(), settings.get().maxSize());
        partyIds.put(player.getUniqueId(), party.id());
        messages.send(player, Message.PARTY_CREATED, placeholder("max", party.maxSize()));
        log.debug(DebugCategory.GENERAL, () -> player.getName() + " created a party");
        changed(player.getUniqueId());
        return Optional.of(party);
    }

    /** Invites a player; creates a party first if the inviter has none. */
    public void invite(Player inviter, Player target) {
        if (inviter.equals(target)) {
            messages.send(inviter, Message.PARTY_INVITE_SELF);
            return;
        }
        Party party = party(inviter).orElse(null);
        if (party == null) {
            party = create(inviter).orElse(null);
            if (party == null) {
                return;
            }
        }
        if (!party.isLeader(inviter.getUniqueId())) {
            messages.send(inviter, Message.PARTY_NOT_LEADER);
            return;
        }
        long seconds = settings.get().inviteTimeout().toSeconds();
        switch (parties.invite(party, target.getUniqueId(), System.currentTimeMillis()
                + settings.get().inviteTimeout().toMillis())) {
            case INVITED -> {
                messages.send(inviter, Message.PARTY_INVITE_SENT, placeholder("player", target.getName()),
                        placeholder("seconds", seconds));
                messages.send(target, Message.PARTY_INVITE_RECEIVED, placeholder("player", inviter.getName()),
                        placeholder("seconds", seconds),
                        runCommand("accept", "/party accept " + inviter.getName()),
                        runCommand("deny", "/party deny " + inviter.getName()));
            }
            case ALREADY_MEMBER -> messages.send(inviter, Message.PARTY_INVITE_ALREADY_MEMBER,
                    placeholder("player", target.getName()));
            case IN_OTHER_PARTY -> messages.send(inviter, Message.PARTY_INVITE_IN_OTHER_PARTY,
                    placeholder("player", target.getName()));
            case FULL -> messages.send(inviter, Message.PARTY_FULL, placeholder("max", party.maxSize()));
        }
    }

    /**
     * Accepts an invite: from the party of {@code leaderName}, or the newest one if {@code null}.
     */
    public void accept(Player player, String leaderName) {
        long now = System.currentTimeMillis();
        Party party = invitingParty(player, leaderName, now);
        if (party == null) {
            messages.send(player, Message.PARTY_NO_INVITE, placeholder("player", leaderName == null ? "-" : leaderName));
            return;
        }
        switch (parties.accept(player.getUniqueId(), party, now)) {
            case JOINED -> {
                partyIds.put(player.getUniqueId(), party.id());
                messages.send(player, Message.PARTY_YOU_JOINED, placeholder("player", name(party.leader())),
                        placeholder("size", party.size()), placeholder("max", party.maxSize()));
                broadcast(party, player.getUniqueId(), Message.PARTY_JOINED, placeholder("player", player.getName()),
                        placeholder("size", party.size()), placeholder("max", party.maxSize()));
                changed(party.members());
            }
            case ALREADY_IN_PARTY -> messages.send(player, Message.PARTY_ALREADY_IN);
            case FULL -> messages.send(player, Message.PARTY_FULL, placeholder("max", party.maxSize()));
            case NO_INVITE -> messages.send(player, Message.PARTY_NO_INVITE, placeholder("player", name(party.leader())));
        }
    }

    /** Declines an invite (of {@code leaderName}, or the newest one). */
    public void deny(Player player, String leaderName) {
        Party party = invitingParty(player, leaderName, System.currentTimeMillis());
        if (party == null || !parties.deny(player.getUniqueId(), party)) {
            messages.send(player, Message.PARTY_NO_INVITE, placeholder("player", leaderName == null ? "-" : leaderName));
            return;
        }
        messages.send(player, Message.PARTY_YOU_DENIED, placeholder("player", name(party.leader())));
        Player leader = Bukkit.getPlayer(party.leader());
        if (leader != null) {
            messages.send(leader, Message.PARTY_DENIED, placeholder("player", player.getName()));
        }
    }

    /** Parties whose invite the player may accept, newest last. */
    public List<Party> invitesFor(Player player) {
        return parties.invitesFor(player.getUniqueId(), System.currentTimeMillis());
    }

    private Party invitingParty(Player player, String leaderName, long now) {
        List<Party> invites = parties.invitesFor(player.getUniqueId(), now);
        if (leaderName == null) {
            return invites.isEmpty() ? null : invites.getLast();
        }
        for (Party party : invites) {
            if (name(party.leader()).equalsIgnoreCase(leaderName)) {
                return party;
            }
        }
        return null;
    }

    private void expireInvites() {
        for (Parties.Expired expired : parties.expireInvites(System.currentTimeMillis())) {
            Player leader = Bukkit.getPlayer(expired.party().leader());
            if (leader != null) {
                messages.send(leader, Message.PARTY_INVITE_EXPIRED, placeholder("player", name(expired.invitee())));
            }
        }
    }

    // ─── Leaving ──────────────────────────────────────────────────────────────

    /** The player leaves their party (also on quit). */
    public boolean leave(Player player, boolean quitting) {
        Optional<Parties.Left> left = parties.leave(player.getUniqueId());
        if (left.isEmpty()) {
            if (!quitting) {
                messages.send(player, Message.PARTY_NOT_IN);
            }
            return false;
        }
        partyIds.remove(player.getUniqueId());
        Party party = left.get().party();
        if (!quitting) {
            messages.send(player, Message.PARTY_YOU_LEFT);
        }
        if (!left.get().disbanded()) {
            broadcast(party, null, Message.PARTY_LEFT, placeholder("player", player.getName()),
                    placeholder("size", party.size()), placeholder("max", party.maxSize()));
            if (left.get().newLeader() != null) {
                broadcast(party, null, Message.PARTY_NEW_LEADER, placeholder("player", name(left.get().newLeader())));
            }
        }
        List<UUID> affected = new ArrayList<>(party.members());
        affected.add(player.getUniqueId());
        changed(affected);
        return true;
    }

    /** The leader removes a member. */
    public void kick(Player leader, String targetName) {
        Party party = requireLeader(leader);
        if (party == null) {
            return;
        }
        UUID target = party.members().stream().filter(member -> name(member).equalsIgnoreCase(targetName))
                .findFirst().orElse(null);
        if (target == null) {
            messages.send(leader, Message.PARTY_NOT_MEMBER, placeholder("player", targetName));
            return;
        }
        if (target.equals(leader.getUniqueId())) {
            messages.send(leader, Message.PARTY_KICK_SELF);
            return;
        }
        parties.leave(target);
        partyIds.remove(target);
        Player kicked = Bukkit.getPlayer(target);
        if (kicked != null) {
            messages.send(kicked, Message.PARTY_YOU_WERE_KICKED, placeholder("player", leader.getName()));
        }
        broadcast(party, null, Message.PARTY_KICKED, placeholder("player", name(target)),
                placeholder("size", party.size()), placeholder("max", party.maxSize()));
        List<UUID> affected = new ArrayList<>(party.members());
        affected.add(target);
        changed(affected);
    }

    /** Hands the lead to another member. */
    public void promote(Player leader, String targetName) {
        Party party = requireLeader(leader);
        if (party == null) {
            return;
        }
        UUID target = party.members().stream().filter(member -> name(member).equalsIgnoreCase(targetName))
                .findFirst().orElse(null);
        if (target == null || !parties.promote(party, target)) {
            messages.send(leader, Message.PARTY_NOT_MEMBER, placeholder("player", targetName));
            return;
        }
        broadcast(party, null, Message.PARTY_NEW_LEADER, placeholder("player", name(target)));
        changed(party.members());
    }

    /** The leader dissolves the party. */
    public void disband(Player leader) {
        Party party = requireLeader(leader);
        if (party == null) {
            return;
        }
        broadcast(party, null, Message.PARTY_DISBANDED, placeholder("player", leader.getName()));
        List<UUID> members = parties.disband(party);
        members.forEach(partyIds::remove);
        changed(members);
    }

    /** The party of a leader, or {@code null} after telling the player why not. */
    Party requireLeader(Player player) {
        Party party = party(player).orElse(null);
        if (party == null) {
            messages.send(player, Message.PARTY_NOT_IN);
            return null;
        }
        if (!party.isLeader(player.getUniqueId())) {
            messages.send(player, Message.PARTY_NOT_LEADER);
            return null;
        }
        return party;
    }

    // ─── Chat ─────────────────────────────────────────────────────────────────

    /** Sends a message to every member of the player's party. */
    public void chat(Player player, String text) {
        Party party = party(player).orElse(null);
        if (party == null) {
            messages.send(player, Message.PARTY_NOT_IN);
            return;
        }
        String message = text.strip();
        if (message.isEmpty()) {
            return;
        }
        broadcast(party, null, Message.PARTY_CHAT, placeholder("player", player.getName()),
                placeholder("message", message));
        log.info("[Party " + name(party.leader()) + "] " + player.getName() + ": " + message);
    }

    /** Sends a message to every online member except {@code except}. */
    public void broadcast(Party party, UUID except, Message message,
                          net.kyori.adventure.text.minimessage.tag.resolver.TagResolver... placeholders) {
        for (UUID member : party.members()) {
            Player player = Bukkit.getPlayer(member);
            if (player != null && !member.equals(except)) {
                messages.send(player, message, placeholders);
            }
        }
    }

    private void changed(UUID player) {
        changed(List.of(player));
    }

    private void changed(List<UUID> players) {
        for (UUID player : players) {
            listeners.forEach(listener -> listener.accept(player));
        }
    }
}
