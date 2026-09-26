package gg.kumite.paper.party;

import static gg.kumite.paper.message.MessageService.component;
import static gg.kumite.paper.message.MessageService.formatted;
import static gg.kumite.paper.message.MessageService.placeholder;

import gg.kumite.core.match.MatchMode;
import gg.kumite.core.party.Party;
import gg.kumite.paper.duel.DuelService;
import gg.kumite.paper.kit.KitService;
import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.match.MatchService;
import gg.kumite.paper.menu.Items;
import gg.kumite.paper.menu.Menu;
import gg.kumite.paper.menu.MenuLayout;
import gg.kumite.paper.menu.MenuLayouts;
import gg.kumite.paper.menu.MenuSounds.Feedback;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.queue.QueueService;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * The party menus: the party itself (members, invite, fight, leave), invites for players without a party, the
 * player list to invite from, the fight modes and the parties to challenge.
 */
public final class PartyMenus {

    private final PartyService parties;
    private final PartyFights fights;
    private final QueueService queues;
    private final DuelService duels;
    private final KitService kits;
    private final MessageService messages;
    private final MenuLayouts menus;

    public PartyMenus(PartyService parties, PartyFights fights, QueueService queues, DuelService duels, KitService kits,
                      MessageService messages, MenuLayouts menus) {
        this.parties = parties;
        this.fights = fights;
        this.queues = queues;
        this.duels = duels;
        this.kits = kits;
        this.messages = messages;
        this.menus = menus;
    }

    /** {@code /party}: the own party, or – without one – creating one and open invites. */
    public void open(Player player) {
        if (parties.party(player).isPresent()) {
            new PartyMenu(player).open(player);
        } else {
            new NoPartyMenu(player).open(player);
        }
    }

    /** The fight modes (leader only). */
    public void openFight(Player player) {
        if (parties.requireLeader(player) != null) {
            new FightMenu(player).open(player);
        }
    }

    private static Items head(UUID player) {
        return Items.head(player, PartyService.name(player));
    }

    // ─── The party ────────────────────────────────────────────────────────────

    private final class PartyMenu extends Menu {

        private final Player viewer;
        private final MenuLayout layout;

        PartyMenu(Player viewer) {
            super(menus.get("party").rows(0, "members"), messages.render(Message.PARTY_MENU_TITLE,
                    placeholder("player", parties.party(viewer).map(party -> PartyService.name(party.leader())).orElse("-"))));
            this.viewer = viewer;
            this.layout = menus.get("party");
        }

        @Override
        protected void render() {
            clear();
            Party party = parties.party(viewer).orElse(null);
            if (party == null) {
                viewer.closeInventory();
                return;
            }
            boolean leader = party.isLeader(viewer.getUniqueId());
            item(layout, "info", 4, head(party.leader()).text(messages.lines(Message.PARTY_MENU_INFO,
                    placeholder("player", PartyService.name(party.leader())), placeholder("size", party.size()),
                    placeholder("max", party.maxSize()))).build());
            List<UUID> members = party.members();
            List<Integer> slots = layout.content("members", members.size(), size());
            for (int i = 0; i < slots.size(); i++) {
                UUID member = members.get(i);
                String name = PartyService.name(member);
                List<net.kyori.adventure.text.Component> text = new ArrayList<>(messages.lines(
                        party.isLeader(member) ? Message.PARTY_MENU_LEADER : Message.PARTY_MENU_MEMBER,
                        placeholder("player", name)));
                if (leader && !party.isLeader(member)) {
                    text.addAll(messages.lines(Message.PARTY_MENU_MANAGE));
                }
                button(slots.get(i), head(member).text(text).glow(party.isLeader(member)).build(), click -> {
                    if (!leader || party.isLeader(member)) {
                        return;
                    }
                    if (click.isShift()) {
                        click.feedback(Feedback.SUCCESS);
                        parties.promote(click.player(), name);
                    } else if (click.isRight()) {
                        click.feedback(Feedback.TOGGLE_OFF);
                        parties.kick(click.player(), name);
                    } else {
                        return;
                    }
                    reopen();
                });
            }
            button(layout, "invite", 47, Items.of(Material.WRITABLE_BOOK).text(messages.lines(Message.PARTY_MENU_INVITE_ICON))
                    .build(), click -> {
                        if (!leader) {
                            click.deny(messages.lines(Message.PARTY_MENU_LEADER_ONLY));
                            return;
                        }
                        click.feedback(Feedback.NAVIGATE);
                        new InviteMenu(click.player()).open(click.player());
                    });
            button(layout, "fight", 49, Items.of(Material.DIAMOND_SWORD).text(messages.lines(Message.PARTY_MENU_FIGHT_ICON,
                    placeholder("size", party.size()))).build(), click -> {
                        if (!leader) {
                            click.deny(messages.lines(Message.PARTY_MENU_LEADER_ONLY));
                            return;
                        }
                        click.feedback(Feedback.NAVIGATE);
                        new FightMenu(click.player()).open(click.player());
                    });
            button(layout, "leave", 51, Items.of(Material.RED_DYE).text(messages.lines(leader
                    ? Message.PARTY_MENU_DISBAND_ICON : Message.PARTY_MENU_LEAVE_ICON)).build(), click -> {
                        click.quiet();
                        click.player().closeInventory();
                        if (leader && click.isShift()) {
                            parties.disband(click.player());
                        } else {
                            parties.leave(click.player(), false);
                        }
                    });
            fill(layout);
        }

        private void reopen() {
            if (parties.party(viewer).isPresent()) {
                render();
            } else {
                viewer.closeInventory();
            }
        }
    }

    // ─── Without a party ──────────────────────────────────────────────────────

    private final class NoPartyMenu extends Menu {

        private final Player viewer;
        private final MenuLayout layout;

        NoPartyMenu(Player viewer) {
            super(menus.get("party-none").rows(0, "invites"), messages.render(Message.PARTY_NONE_TITLE));
            this.viewer = viewer;
            this.layout = menus.get("party-none");
        }

        @Override
        protected void render() {
            clear();
            button(layout, "create", 4, Items.of(Material.NETHER_STAR).text(messages.lines(Message.PARTY_NONE_CREATE_ICON,
                    placeholder("max", parties.settings().maxSize()))).build(), click -> {
                        click.quiet();
                        if (parties.create(click.player()).isPresent()) {
                            new PartyMenu(click.player()).open(click.player());
                        }
                    });
            List<Party> invites = parties.invitesFor(viewer);
            if (invites.isEmpty()) {
                item(layout, "empty", 22, Items.of(Material.PAPER).text(messages.lines(Message.PARTY_NONE_EMPTY)).build());
            }
            List<Integer> slots = layout.content("invites", invites.size(), size());
            for (int i = 0; i < slots.size(); i++) {
                Party party = invites.get(i);
                String leader = PartyService.name(party.leader());
                button(slots.get(i), head(party.leader()).text(messages.lines(Message.PARTY_NONE_INVITE,
                        placeholder("player", leader), placeholder("size", party.size()),
                        placeholder("max", party.maxSize()))).build(), click -> {
                            click.quiet();
                            if (click.isRight()) {
                                parties.deny(click.player(), leader);
                                render();
                            } else {
                                parties.accept(click.player(), leader);
                                if (parties.party(click.player()).isPresent()) {
                                    new PartyMenu(click.player()).open(click.player());
                                }
                            }
                        });
            }
            fill(layout);
        }
    }

    // ─── Inviting ─────────────────────────────────────────────────────────────

    private final class InviteMenu extends Menu {

        private final Player viewer;
        private final MenuLayout layout;

        InviteMenu(Player viewer) {
            super(menus.get("party-invite").rows(Bukkit.getOnlinePlayers().size(), "players"),
                    messages.render(Message.PARTY_INVITE_TITLE));
            this.viewer = viewer;
            this.layout = menus.get("party-invite");
        }

        @Override
        protected void render() {
            clear();
            List<Player> candidates = Bukkit.getOnlinePlayers().stream()
                    .filter(player -> !player.equals(viewer) && !parties.isInParty(player.getUniqueId()))
                    .sorted(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER))
                    .map(player -> (Player) player)
                    .toList();
            if (candidates.isEmpty()) {
                item(layout, "empty", 22, Items.of(Material.PAPER).text(messages.lines(Message.PARTY_INVITE_NOBODY)).build());
            }
            List<Integer> slots = layout.content("players", candidates.size(), size());
            for (int i = 0; i < slots.size(); i++) {
                Player candidate = candidates.get(i);
                button(slots.get(i), Items.head(candidate.getUniqueId(), candidate.getName())
                        .text(messages.lines(Message.PARTY_INVITE_PLAYER, placeholder("player", candidate.getName())))
                        .build(), click -> {
                            click.quiet();
                            click.pulse();
                            Player target = Bukkit.getPlayer(candidate.getUniqueId());
                            if (target != null) {
                                parties.invite(click.player(), target);
                            }
                        });
            }
            button(layout, "back", 49, Items.of(Material.ARROW).text(messages.lines(Message.KIT_PREVIEW_BACK_ICON)).build(),
                    click -> {
                        click.feedback(Feedback.NAVIGATE);
                        open(click.player());
                    });
            fill(layout);
        }
    }

    // ─── Fighting ─────────────────────────────────────────────────────────────

    private final class FightMenu extends Menu {

        private final Player viewer;
        private final MenuLayout layout;

        FightMenu(Player viewer) {
            super(menus.get("party-fight").rows(0, "none"), messages.render(Message.PARTY_FIGHT_TITLE));
            this.viewer = viewer;
            this.layout = menus.get("party-fight");
        }

        @Override
        protected void render() {
            clear();
            Party party = parties.party(viewer).orElse(null);
            if (party == null) {
                viewer.closeInventory();
                return;
            }
            int size = party.size();
            button(layout, "duo", 19, Items.of(Material.IRON_SWORD).text(messages.lines(Message.PARTY_FIGHT_DUO_ICON,
                    placeholder("size", size))).build(), click -> {
                        if (size != 2) {
                            click.deny(messages.lines(Message.PARTY_FIGHT_DUO_DENIED, placeholder("size", size)));
                            return;
                        }
                        click.feedback(Feedback.NAVIGATE);
                        chooseKit(click.player(), MatchMode.DUO, kit -> queues.join(click.player(), kit, QueueService.Type.DUO));
                    });
            button(layout, "split", 21, Items.of(Material.SHIELD).text(messages.lines(Message.PARTY_FIGHT_SPLIT_ICON,
                    placeholder("size", size))).build(), click -> {
                        if (size < 2) {
                            click.deny(messages.lines(Message.PARTY_FIGHT_TOO_SMALL));
                            return;
                        }
                        click.feedback(Feedback.NAVIGATE);
                        chooseKit(click.player(), MatchMode.SPLIT, kit -> fights.split(click.player(), kit));
                    });
            button(layout, "ffa", 23, Items.of(Material.NETHERITE_AXE).text(messages.lines(Message.PARTY_FIGHT_FFA_ICON,
                    placeholder("size", size))).build(), click -> {
                        if (size < 2) {
                            click.deny(messages.lines(Message.PARTY_FIGHT_TOO_SMALL));
                            return;
                        }
                        click.feedback(Feedback.NAVIGATE);
                        chooseKit(click.player(), MatchMode.FFA, kit -> fights.freeForAll(click.player(), kit));
                    });
            button(layout, "duel", 25, Items.of(Material.GOLDEN_SWORD).text(messages.lines(Message.PARTY_FIGHT_DUEL_ICON))
                    .build(), click -> {
                        click.feedback(Feedback.NAVIGATE);
                        new PartiesMenu(click.player()).open(click.player());
                    });
            button(layout, "back", 49, Items.of(Material.ARROW).text(messages.lines(Message.KIT_PREVIEW_BACK_ICON)).build(),
                    click -> {
                        click.feedback(Feedback.NAVIGATE);
                        open(click.player());
                    });
            fill(layout);
        }
    }

    /** Opens the kit selection of a party fight mode. */
    private void chooseKit(Player player, MatchMode mode, Consumer<LoadedKit> choose) {
        List<LoadedKit> all = List.copyOf(kits.kits());
        new KitMenu(player, mode, all, choose).open(player);
    }

    private final class KitMenu extends Menu {

        private final Player viewer;
        private final MatchMode mode;
        private final List<LoadedKit> kits;
        private final Consumer<LoadedKit> choose;
        private final MenuLayout layout;

        KitMenu(Player viewer, MatchMode mode, List<LoadedKit> kits, Consumer<LoadedKit> choose) {
            super(menus.get("party-kits").rows(kits.size(), "kits"), messages.render(Message.PARTY_KITS_TITLE,
                    component("mode", messages.render(MatchService.modeLabel(mode)))));
            this.viewer = viewer;
            this.mode = mode;
            this.kits = kits;
            this.choose = choose;
            this.layout = menus.get("party-kits");
        }

        @Override
        protected void render() {
            clear();
            item(layout, "info", 4, Items.of(Material.NETHER_STAR).text(messages.lines(Message.PARTY_KITS_INFO,
                    component("mode", messages.render(MatchService.modeLabel(mode))))).build());
            List<Integer> slots = layout.content("kits", kits.size(), size());
            for (int i = 0; i < slots.size(); i++) {
                LoadedKit kit = kits.get(i);
                button(slots.get(i), Items.from(kit.icon()).text(messages.lines(Message.PARTY_KITS_KIT,
                        formatted("kit", kit.kit().displayName()))).build(), click -> {
                            click.quiet();
                            click.player().closeInventory();
                            choose.accept(kit);
                        });
            }
            button(layout, "back", 49, Items.of(Material.ARROW).text(messages.lines(Message.KIT_PREVIEW_BACK_ICON)).build(),
                    click -> {
                        click.feedback(Feedback.NAVIGATE);
                        new FightMenu(click.player()).open(click.player());
                    });
            fill(layout);
        }
    }

    /** Other parties to challenge: click a party, then a kit. */
    private final class PartiesMenu extends Menu {

        private final Player viewer;
        private final MenuLayout layout;

        PartiesMenu(Player viewer) {
            super(menus.get("party-duel").rows(parties.parties().size(), "parties"),
                    messages.render(Message.PARTY_DUEL_TITLE));
            this.viewer = viewer;
            this.layout = menus.get("party-duel");
        }

        @Override
        protected void render() {
            clear();
            Party own = parties.party(viewer).orElse(null);
            List<Party> others = parties.parties().stream().filter(party -> party != own).toList();
            if (others.isEmpty()) {
                item(layout, "empty", 22, Items.of(Material.PAPER).text(messages.lines(Message.PARTY_DUEL_NONE)).build());
            }
            List<Integer> slots = layout.content("parties", others.size(), size());
            for (int i = 0; i < slots.size(); i++) {
                Party party = others.get(i);
                String leader = PartyService.name(party.leader());
                button(slots.get(i), head(party.leader()).text(messages.lines(Message.PARTY_DUEL_PARTY,
                        placeholder("player", leader), placeholder("size", party.size()))).build(), click -> {
                            Player target = Bukkit.getPlayer(party.leader());
                            if (target == null) {
                                click.deny(messages.lines(Message.PARTY_DUEL_NONE));
                                return;
                            }
                            click.feedback(Feedback.NAVIGATE);
                            chooseKit(click.player(), MatchMode.PARTY, kit -> duels.challenge(click.player(), target, kit));
                        });
            }
            button(layout, "back", 49, Items.of(Material.ARROW).text(messages.lines(Message.KIT_PREVIEW_BACK_ICON)).build(),
                    click -> {
                        click.feedback(Feedback.NAVIGATE);
                        new FightMenu(click.player()).open(click.player());
                    });
            fill(layout);
        }
    }
}
