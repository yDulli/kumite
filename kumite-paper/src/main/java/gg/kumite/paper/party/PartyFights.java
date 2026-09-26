package gg.kumite.paper.party;

import static gg.kumite.paper.message.MessageService.formatted;
import static gg.kumite.paper.message.MessageService.placeholder;

import gg.kumite.core.log.KumiteLogger;
import gg.kumite.core.match.MatchMode;
import gg.kumite.core.party.Party;
import gg.kumite.core.party.TeamSplit;
import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.match.Match;
import gg.kumite.paper.match.MatchService;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.player.PlayerStateService;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Matches inside a party: split into two teams, or everyone against everyone. Only the leader starts them, and
 * every member has to be free (not queued, fighting or in the kit editor).
 */
public final class PartyFights {

    private final PartyService parties;
    private final MatchService matches;
    private final PlayerStateService states;
    private final MessageService messages;
    private final KumiteLogger log;

    public PartyFights(PartyService parties, MatchService matches, PlayerStateService states, MessageService messages,
                       KumiteLogger log) {
        this.parties = parties;
        this.matches = matches;
        this.states = states;
        this.messages = messages;
        this.log = log;
    }

    /** The party split into two random teams. */
    public void split(Player leader, LoadedKit kit) {
        Party party = parties.requireLeader(leader);
        List<Player> members = party == null ? null : ready(leader, party);
        if (members == null) {
            return;
        }
        List<List<UUID>> teams = TeamSplit.split(members.stream().map(Player::getUniqueId).toList(),
                ThreadLocalRandom.current());
        start(leader, party, teams, kit, MatchMode.SPLIT);
    }

    /** Everyone of the party against everyone. */
    public void freeForAll(Player leader, LoadedKit kit) {
        Party party = parties.requireLeader(leader);
        List<Player> members = party == null ? null : ready(leader, party);
        if (members == null) {
            return;
        }
        start(leader, party, TeamSplit.freeForAll(members.stream().map(Player::getUniqueId).toList()), kit,
                MatchMode.FFA);
    }

    /** Every member online and free, at least two; otherwise tells the leader why not and returns {@code null}. */
    private List<Player> ready(Player leader, Party party) {
        List<Player> members = parties.online(party);
        if (members.size() < 2) {
            messages.send(leader, Message.PARTY_TOO_SMALL);
            return null;
        }
        List<String> busy = new ArrayList<>();
        for (Player member : members) {
            if (states.isBusy(member)) {
                busy.add(member.getName());
            }
        }
        if (!busy.isEmpty()) {
            messages.send(leader, Message.PARTY_MEMBERS_BUSY, placeholder("players", String.join(", ", busy)));
            return null;
        }
        return members;
    }

    private void start(Player leader, Party party, List<List<UUID>> ids, LoadedKit kit, MatchMode mode) {
        List<List<Player>> teams = new ArrayList<>();
        for (List<UUID> team : ids) {
            teams.add(team.stream().map(Bukkit::getPlayer).toList());
        }
        switch (matches.start(teams, kit, Match.Origin.PARTY, mode, false)) {
            case STARTED -> log.info(leader.getName() + "'s party started a " + mode.id() + " match (" + kit.id() + ", "
                    + party.size() + " players)");
            case NO_ARENA -> messages.send(leader, Message.MATCH_NO_ARENA, formatted("kit", kit.kit().displayName()));
            case PLAYER_BUSY, PLAYER_OFFLINE -> messages.send(leader, Message.PARTY_MEMBERS_BUSY,
                    placeholder("players", "-"));
            case NO_SEASON -> {
            }
        }
    }
}
