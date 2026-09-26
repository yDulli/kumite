package gg.kumite.paper.duel;

import static gg.kumite.paper.message.MessageService.formatted;
import static gg.kumite.paper.message.MessageService.placeholder;
import static gg.kumite.paper.message.MessageService.runCommand;

import gg.kumite.core.duel.DuelRequests;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.core.match.MatchMode;
import gg.kumite.core.party.Party;
import gg.kumite.core.scheduler.TaskHandle;
import gg.kumite.paper.config.MatchSettings;
import gg.kumite.paper.kit.KitService;
import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.match.Match;
import gg.kumite.paper.match.MatchService;
import gg.kumite.paper.menu.MenuLayouts;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.party.PartyService;
import gg.kumite.paper.player.PlayerStateService;
import gg.kumite.paper.player.SettingsService;
import gg.kumite.paper.scheduler.PaperScheduler;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * {@code /duel}: challenge a player to a 1v1 in a kit, accept or deny. Challenging someone who already challenged
 * you with the same kit accepts their request – so two players clicking "Rematch" meet right away.
 */
public final class DuelService implements Listener {

    private final DuelRequests requests = new DuelRequests();
    private final KitService kits;
    private final MatchService matches;
    private final PlayerStateService states;
    private final PartyService parties;
    private final SettingsService playerSettings;
    private final MessageService messages;
    private final MenuLayouts menus;
    private final PaperScheduler scheduler;
    private final Supplier<MatchSettings> settings;
    private final KumiteLogger log;
    private TaskHandle ticker;

    public DuelService(KitService kits, MatchService matches, PlayerStateService states, PartyService parties,
                       SettingsService playerSettings, MessageService messages, MenuLayouts menus,
                       PaperScheduler scheduler, Supplier<MatchSettings> settings, KumiteLogger log) {
        this.kits = kits;
        this.matches = matches;
        this.states = states;
        this.parties = parties;
        this.playerSettings = playerSettings;
        this.messages = messages;
        this.menus = menus;
        this.scheduler = scheduler;
        this.settings = settings;
        this.log = log;
    }

    /** Starts the expiry check. */
    public void start() {
        ticker = scheduler.runSyncTimer(this::expire, 20, 20);
    }

    public void shutdown() {
        if (ticker != null) {
            ticker.cancel();
        }
    }

    /** Opens the kit selection for a challenge. */
    public void openKitMenu(Player sender, Player target) {
        if (!canChallenge(sender, target)) {
            return;
        }
        List<LoadedKit> all = List.copyOf(kits.kits());
        if (all.isEmpty()) {
            messages.send(sender, Message.QUEUE_NO_KITS);
            return;
        }
        new DuelKitMenu(all, messages, menus.get("duel"), target, kit -> {
            Player current = Bukkit.getPlayer(target.getUniqueId());
            if (current == null) {
                messages.send(sender, Message.GENERAL_PLAYER_NOT_FOUND, placeholder("player", target.getName()));
                return;
            }
            challenge(sender, current, kit);
        }).open(sender);
    }

    /**
     * Sends a challenge, or accepts the target's open challenge with the same kit. Between two party leaders it is a
     * challenge of the whole parties.
     */
    public void challenge(Player sender, Player target, LoadedKit kit) {
        if (!canChallenge(sender, target)) {
            return;
        }
        boolean party = parties.party(sender).isPresent();
        long now = System.currentTimeMillis();
        boolean mutual = requests.find(target.getUniqueId(), sender.getUniqueId(), now)
                .filter(request -> request.kit().equals(kit.id()) && request.party() == party)
                .isPresent();
        if (mutual && !states.isBusy(sender) && !states.isBusy(target)) {
            accept(sender, target);
            return;
        }
        long seconds = settings.get().duelTimeout().toSeconds();
        requests.send(sender.getUniqueId(), target.getUniqueId(), kit.id(), now + settings.get().duelTimeout().toMillis(),
                party);
        if (party) {
            Party own = parties.party(sender).orElseThrow();
            Party other = parties.party(target).orElseThrow();
            messages.send(sender, Message.DUEL_PARTY_SENT, placeholder("player", target.getName()),
                    placeholder("size", other.size()), formatted("kit", kit.kit().displayName()),
                    placeholder("seconds", seconds));
            messages.send(target, Message.DUEL_PARTY_RECEIVED, placeholder("player", sender.getName()),
                    placeholder("size", own.size()), formatted("kit", kit.kit().displayName()),
                    placeholder("seconds", seconds),
                    runCommand("accept", "/duel accept " + sender.getName()),
                    runCommand("deny", "/duel deny " + sender.getName()));
            return;
        }
        messages.send(sender, Message.DUEL_SENT, placeholder("player", target.getName()),
                formatted("kit", kit.kit().displayName()), placeholder("seconds", seconds));
        messages.send(target, Message.DUEL_RECEIVED, placeholder("player", sender.getName()),
                formatted("kit", kit.kit().displayName()), placeholder("seconds", seconds),
                runCommand("accept", "/duel accept " + sender.getName()),
                runCommand("deny", "/duel deny " + sender.getName()));
    }

    /**
     * Players whose match already ended may challenge and be challenged (the rematch button). Players who turned off
     * duel requests can't be challenged.
     */
    private boolean canChallenge(Player sender, Player target) {
        if (sender.equals(target)) {
            messages.send(sender, Message.DUEL_SELF);
            return false;
        }
        Party own = parties.party(sender).orElse(null);
        Party other = parties.party(target).orElse(null);
        if (own != null) {
            // Parties challenge parties: leader to leader.
            if (!own.isLeader(sender.getUniqueId())) {
                messages.send(sender, Message.PARTY_NOT_LEADER);
                return false;
            }
            if (other == null || other == own) {
                messages.send(sender, Message.DUEL_NOT_A_PARTY, placeholder("player", target.getName()));
                return false;
            }
            if (!other.isLeader(target.getUniqueId())) {
                messages.send(sender, Message.DUEL_NOT_PARTY_LEADER, placeholder("player", target.getName()),
                        placeholder("leader", PartyService.name(other.leader())));
                return false;
            }
        } else if (other != null) {
            messages.send(sender, Message.DUEL_TARGET_IN_PARTY, placeholder("player", target.getName()));
            return false;
        }
        if (states.isBusy(sender) && !matches.isFinishing(sender.getUniqueId())) {
            messages.send(sender, Message.GENERAL_BUSY);
            return false;
        }
        if (states.isBusy(target) && !matches.isFinishing(target.getUniqueId())) {
            messages.send(sender, Message.DUEL_TARGET_BUSY, placeholder("player", target.getName()));
            return false;
        }
        // Players who turned off duel requests can still be answered: their own challenge is open.
        if (!playerSettings.get(target.getUniqueId()).duelRequests()
                && requests.find(target.getUniqueId(), sender.getUniqueId(), System.currentTimeMillis()).isEmpty()) {
            messages.send(sender, Message.DUEL_DISABLED, placeholder("player", target.getName()));
            return false;
        }
        return true;
    }

    /** {@code target} accepts the open challenge of {@code sender}. */
    public void accept(Player target, Player sender) {
        DuelRequests.Request request = requests.take(sender.getUniqueId(), target.getUniqueId(),
                System.currentTimeMillis()).orElse(null);
        if (request == null) {
            messages.send(target, Message.DUEL_NO_REQUEST, placeholder("player", sender.getName()));
            return;
        }
        LoadedKit kit = kits.kit(request.kit()).orElse(null);
        if (kit == null) {
            messages.send(target, Message.DUEL_NO_REQUEST, placeholder("player", sender.getName()));
            return;
        }
        if (states.isBusy(target)) {
            messages.send(target, Message.GENERAL_BUSY);
            return;
        }
        if (states.isBusy(sender)) {
            messages.send(target, Message.DUEL_TARGET_BUSY, placeholder("player", sender.getName()));
            return;
        }
        if (request.party()) {
            acceptParty(target, sender, kit);
            return;
        }
        MatchService.StartResult result = matches.start(sender, target, kit, Match.Origin.DUEL, false);
        switch (result) {
            case STARTED -> {
                requests.removeAll(sender.getUniqueId());
                requests.removeAll(target.getUniqueId());
            }
            case NO_ARENA -> {
                for (Player player : List.of(sender, target)) {
                    messages.send(player, Message.MATCH_NO_ARENA, formatted("kit", kit.kit().displayName()));
                }
            }
            default -> log.warn("Duel " + sender.getName() + " vs " + target.getName() + " could not start: " + result);
        }
    }

    /** Starts a party against party match, if both leaders still lead and every member is free. */
    private void acceptParty(Player targetLeader, Player senderLeader, LoadedKit kit) {
        Party senderParty = parties.party(senderLeader).filter(party -> party.isLeader(senderLeader.getUniqueId()))
                .orElse(null);
        Party targetParty = parties.party(targetLeader).filter(party -> party.isLeader(targetLeader.getUniqueId()))
                .orElse(null);
        if (senderParty == null || targetParty == null || senderParty == targetParty) {
            messages.send(targetLeader, Message.DUEL_NO_REQUEST, placeholder("player", senderLeader.getName()));
            return;
        }
        List<Player> first = parties.online(senderParty);
        List<Player> second = parties.online(targetParty);
        List<String> busy = new ArrayList<>();
        for (Player member : concat(first, second)) {
            if (states.isBusy(member)) {
                busy.add(member.getName());
            }
        }
        if (!busy.isEmpty()) {
            for (Player leader : List.of(senderLeader, targetLeader)) {
                messages.send(leader, Message.PARTY_MEMBERS_BUSY, placeholder("players", String.join(", ", busy)));
            }
            return;
        }
        MatchService.StartResult result = matches.start(List.of(first, second), kit, Match.Origin.DUEL, MatchMode.PARTY,
                false);
        if (result == MatchService.StartResult.STARTED) {
            requests.removeAll(senderLeader.getUniqueId());
            requests.removeAll(targetLeader.getUniqueId());
        } else if (result == MatchService.StartResult.NO_ARENA) {
            for (Player leader : List.of(senderLeader, targetLeader)) {
                messages.send(leader, Message.MATCH_NO_ARENA, formatted("kit", kit.kit().displayName()));
            }
        } else {
            log.warn("Party duel " + senderLeader.getName() + " vs " + targetLeader.getName() + " could not start: "
                    + result);
        }
    }

    private static List<Player> concat(List<Player> first, List<Player> second) {
        List<Player> all = new ArrayList<>(first);
        all.addAll(second);
        return all;
    }

    /** {@code target} denies the open challenge of {@code sender}. */
    public void deny(Player target, Player sender) {
        if (requests.take(sender.getUniqueId(), target.getUniqueId(), System.currentTimeMillis()).isEmpty()) {
            messages.send(target, Message.DUEL_NO_REQUEST, placeholder("player", sender.getName()));
            return;
        }
        messages.send(target, Message.DUEL_DENIED_BY_YOU, placeholder("player", sender.getName()));
        messages.send(sender, Message.DUEL_DENIED, placeholder("player", target.getName()));
    }

    /** Names of players with an open challenge to the player (for suggestions). */
    public List<String> senderNames(UUID target) {
        return requests.sendersTo(target, System.currentTimeMillis()).stream()
                .map(Bukkit::getPlayer)
                .filter(player -> player != null)
                .map(Player::getName)
                .toList();
    }

    private void expire() {
        for (DuelRequests.Request request : requests.expire(System.currentTimeMillis())) {
            Player sender = Bukkit.getPlayer(request.sender());
            Player target = Bukkit.getPlayer(request.target());
            if (sender != null && target != null) {
                messages.send(sender, Message.DUEL_EXPIRED, placeholder("player", target.getName()));
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        requests.removeAll(event.getPlayer().getUniqueId());
    }
}
