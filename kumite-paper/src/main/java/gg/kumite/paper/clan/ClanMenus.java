package gg.kumite.paper.clan;

import static gg.kumite.paper.message.MessageService.component;
import static gg.kumite.paper.message.MessageService.placeholder;

import gg.kumite.core.clan.Clan;
import gg.kumite.core.clan.ClanMember;
import gg.kumite.core.clan.ClanRole;
import gg.kumite.paper.menu.Items;
import gg.kumite.paper.menu.Menu;
import gg.kumite.paper.menu.MenuLayout;
import gg.kumite.paper.menu.MenuLayouts;
import gg.kumite.paper.menu.MenuSounds.Feedback;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** The clan menus: the own clan (or how to get one, with open invites) and the clan ranking. */
public final class ClanMenus {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneId.systemDefault());

    private final ClanService clans;
    private final MessageService messages;
    private final MenuLayouts menus;

    public ClanMenus(ClanService clans, MessageService messages, MenuLayouts menus) {
        this.clans = clans;
        this.messages = messages;
        this.menus = menus;
    }

    /** {@code /clan}: the own clan, or – without one – how to found one and open invites. */
    public void open(Player player) {
        if (!clans.enabled()) {
            messages.send(player, Message.CLAN_DISABLED);
            return;
        }
        Clan clan = clans.clan(player.getUniqueId()).orElse(null);
        if (clan != null) {
            new ClanMenu(player, clan).open(player);
        } else {
            new NoClanMenu(player).open(player);
        }
    }

    /** {@code /clan top}. */
    public void openTop(Player player) {
        if (!clans.enabled()) {
            messages.send(player, Message.CLAN_DISABLED);
            return;
        }
        new TopMenu().open(player);
    }

    // ─── The own clan ─────────────────────────────────────────────────────────

    private final class ClanMenu extends Menu {

        private final Player viewer;
        private final MenuLayout layout;

        ClanMenu(Player viewer, Clan clan) {
            super(menus.get("clan").rows(0, "members"), messages.render(Message.CLAN_MENU_TITLE,
                    placeholder("tag", clan.tag())));
            this.viewer = viewer;
            this.layout = menus.get("clan");
        }

        @Override
        protected void render() {
            clear();
            Clan clan = clans.clan(viewer.getUniqueId()).orElse(null);
            if (clan == null) {
                viewer.closeInventory();
                return;
            }
            ClanRole own = clan.member(viewer.getUniqueId()).orElseThrow().role();
            item(layout, "info", 4, Items.of(banner(clan)).text(messages.lines(Message.CLAN_MENU_INFO,
                    clans.details(clan))).build());
            List<ClanMember> members = clan.memberList();
            List<Integer> slots = layout.content("members", members.size(), size());
            for (int i = 0; i < slots.size(); i++) {
                ClanMember member = members.get(i);
                boolean online = Bukkit.getPlayer(member.player()) != null;
                List<Component> text = new ArrayList<>(messages.lines(Message.CLAN_MENU_MEMBER,
                        placeholder("player", member.name()), placeholder("role", clans.roleName(member.role())),
                        component("status", messages.render(online ? Message.CLAN_STATUS_ONLINE
                                : Message.CLAN_STATUS_OFFLINE)),
                        placeholder("joined", DATE.format(Instant.ofEpochMilli(member.joinedAt())))));
                boolean self = member.player().equals(viewer.getUniqueId());
                if (!self && own == ClanRole.LEADER) {
                    text.addAll(messages.lines(Message.CLAN_MENU_MEMBER_HINT_LEADER, placeholder("player", member.name())));
                } else if (!self && own.canKick(member.role())) {
                    text.addAll(messages.lines(Message.CLAN_MENU_MEMBER_HINT_OFFICER, placeholder("player", member.name())));
                }
                button(slots.get(i), Items.head(member.player(), member.name()).text(text)
                        .glow(member.role() == ClanRole.LEADER).build(), click -> {
                            if (self) {
                                return;
                            }
                            if (click.isShift() && own.canKick(member.role())) {
                                click.feedback(Feedback.TOGGLE_OFF);
                                clans.kick(click.player(), member.name());
                            } else if (!click.isShift() && own == ClanRole.LEADER) {
                                click.feedback(member.role() == ClanRole.MEMBER ? Feedback.TOGGLE_ON : Feedback.TOGGLE_OFF);
                                clans.setOfficer(click.player(), member.name(), member.role() == ClanRole.MEMBER);
                            } else {
                                return;
                            }
                            render();
                        });
            }
            button(layout, "top", 47, Items.of(Material.GOLDEN_HELMET).text(messages.lines(Message.CLAN_MENU_TOP)).build(),
                    click -> {
                        click.feedback(Feedback.NAVIGATE);
                        click.player().performCommand("clan top");
                    });
            item(layout, "war", 49, Items.of(Material.IRON_SWORD).text(messages.lines(Message.CLAN_MENU_WAR,
                    placeholder("size", clans.settings().defaultSize()), placeholder("max", clans.settings().maxSize())))
                    .build());
            boolean leader = own == ClanRole.LEADER;
            button(layout, "leave", 51, Items.of(Material.RED_DYE).text(messages.lines(leader
                    ? Message.CLAN_MENU_DISBAND : Message.CLAN_MENU_LEAVE)).build(), click -> {
                        click.quiet();
                        click.player().closeInventory();
                        if (leader && clan.size() > 1) {
                            clans.disband(click.player());
                        } else {
                            clans.leave(click.player());
                        }
                    });
            fill(layout);
        }
    }

    /** The clan's icon: a banner in its color (a shield without one). */
    static Material banner(Clan clan) {
        if (clan.color() == null) {
            return Material.SHIELD;
        }
        return switch (clan.color()) {
            case RED, DARK_RED -> Material.RED_BANNER;
            case GOLD -> Material.ORANGE_BANNER;
            case YELLOW -> Material.YELLOW_BANNER;
            case GREEN -> Material.LIME_BANNER;
            case DARK_GREEN -> Material.GREEN_BANNER;
            case AQUA -> Material.LIGHT_BLUE_BANNER;
            case DARK_AQUA -> Material.CYAN_BANNER;
            case BLUE, DARK_BLUE -> Material.BLUE_BANNER;
            case LIGHT_PURPLE -> Material.MAGENTA_BANNER;
            case DARK_PURPLE -> Material.PURPLE_BANNER;
            case WHITE -> Material.WHITE_BANNER;
            case GRAY -> Material.LIGHT_GRAY_BANNER;
        };
    }

    // ─── Without a clan ───────────────────────────────────────────────────────

    private final class NoClanMenu extends Menu {

        private final Player viewer;
        private final MenuLayout layout;

        NoClanMenu(Player viewer) {
            super(menus.get("clan-none").rows(0, "invites"), messages.render(Message.CLAN_MENU_TITLE,
                    placeholder("tag", "–")));
            this.viewer = viewer;
            this.layout = menus.get("clan-none");
        }

        @Override
        protected void render() {
            clear();
            item(layout, "info", 4, Items.of(Material.SHIELD).text(messages.lines(Message.CLAN_MENU_NONE)).build());
            List<ClanService.Invite> invites = clans.invitesFor(viewer);
            List<Integer> slots = layout.content("invites", invites.size(), size());
            for (int i = 0; i < slots.size(); i++) {
                ClanService.Invite invite = invites.get(i);
                Clan clan = clans.clan(invite.clan()).orElse(null);
                if (clan == null) {
                    continue;
                }
                button(slots.get(i), Items.head(invite.inviter(), ClanService.name(invite.inviter()))
                        .text(messages.lines(Message.CLAN_MENU_INVITE, placeholder("tag", clan.tag()),
                                placeholder("name", clan.name()), placeholder("player", ClanService.name(invite.inviter()))))
                        .build(), click -> {
                            click.quiet();
                            click.player().closeInventory();
                            clans.accept(click.player(), clan.tag());
                        });
            }
            button(layout, "top", 49, Items.of(Material.GOLDEN_HELMET).text(messages.lines(Message.CLAN_MENU_TOP)).build(),
                    click -> {
                        click.feedback(Feedback.NAVIGATE);
                        click.player().performCommand("clan top");
                    });
            fill(layout);
        }
    }

    // ─── Ranking ──────────────────────────────────────────────────────────────

    private final class TopMenu extends Menu {

        private final MenuLayout layout;

        TopMenu() {
            super(menus.get("clan-top").rows(0, "entries"), messages.render(Message.CLAN_TOP_TITLE));
            this.layout = menus.get("clan-top");
        }

        @Override
        protected void render() {
            clear();
            List<Clan> ranking = clans.ranking();
            if (ranking.isEmpty()) {
                item(layout, "empty", 22, Items.of(Material.PAPER).text(messages.lines(Message.CLAN_TOP_EMPTY)).build());
            }
            List<Integer> slots = layout.content("entries", ranking.size(), size());
            for (int i = 0; i < slots.size(); i++) {
                Clan clan = ranking.get(i);
                int position = i + 1;
                ClanMember leader = clan.leader();
                button(slots.get(i), Items.head(leader.player(), leader.name()).amount(position)
                        .text(messages.lines(Message.CLAN_TOP_ENTRY, placeholder("position", position),
                                placeholder("tag", clan.tag()), placeholder("name", clan.name()),
                                placeholder("rating", clan.record().displayRating()),
                                placeholder("wins", clan.record().wins()), placeholder("losses", clan.record().losses()),
                                placeholder("draws", clan.record().draws()), placeholder("members", clan.size()),
                                placeholder("strength", clans.strengthText(clan))))
                        .glow(position == 1).build(), click -> {
                            click.quiet();
                            click.player().closeInventory();
                            clans.info(click.player(), clan.tag());
                        });
            }
            button(layout, "back", 49, Items.of(Material.ARROW).text(messages.lines(Message.CLAN_TOP_BACK)).build(), click -> {
                click.feedback(Feedback.NAVIGATE);
                click.player().performCommand("clan");
            });
            fill(layout);
        }
    }
}
