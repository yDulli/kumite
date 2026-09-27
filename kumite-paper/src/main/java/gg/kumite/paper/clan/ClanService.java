package gg.kumite.paper.clan;

import static gg.kumite.paper.message.MessageService.component;
import static gg.kumite.paper.message.MessageService.placeholder;
import static gg.kumite.paper.message.MessageService.runCommand;

import gg.kumite.core.clan.Clan;
import gg.kumite.core.clan.ClanColor;
import gg.kumite.core.clan.ClanMember;
import gg.kumite.core.clan.ClanNames;
import gg.kumite.core.clan.ClanRecord;
import gg.kumite.core.clan.ClanRole;
import gg.kumite.core.log.DebugCategory;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.core.scheduler.TaskHandle;
import gg.kumite.paper.config.ClanSettings;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.ranked.SeasonService;
import gg.kumite.paper.scheduler.PaperScheduler;
import gg.kumite.paper.storage.ClanRepository;
import gg.kumite.paper.storage.Season;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * Clans: founding, invites, members and roles, disbanding, the clan chat, the tag in the tab list, and the ranking.
 *
 * <p>Every clan is kept in memory (loaded once at startup) as an immutable {@link Clan}; a change replaces it and is
 * written to the database in the background. Reads are safe from any thread (chat, web pages, placeholders);
 * changes happen on the main thread.
 */
public final class ClanService {

    /** Members whose best ratings make up the clan's strength. */
    static final int STRENGTH_MEMBERS = 5;
    private static final long DISBAND_CONFIRM_MILLIS = 30_000;

    /** An open invite into a clan. */
    public record Invite(long clan, UUID inviter, long expiresAt) {
    }

    private final ClanRepository repository;
    private final SeasonService seasons;
    private final MessageService messages;
    private final PaperScheduler scheduler;
    private final Supplier<ClanSettings> settings;
    private final KumiteLogger log;

    private final Map<Long, Clan> clans = new ConcurrentHashMap<>();
    private final Map<UUID, Long> memberOf = new ConcurrentHashMap<>();
    private final Map<Long, Integer> strength = new ConcurrentHashMap<>();
    private volatile List<Clan> ranking = List.of();
    private final Map<UUID, List<Invite>> invites = new HashMap<>();
    private final Map<Long, Long> disbandAsked = new HashMap<>();
    private final Set<UUID> founding = new HashSet<>();
    private final Set<UUID> tabNamed = new HashSet<>();
    private final List<Consumer<UUID>> listeners = new ArrayList<>();
    private final List<Consumer<Clan>> disbandListeners = new ArrayList<>();
    private volatile boolean loaded;
    private TaskHandle ticker;
    private TaskHandle strengthTicker;

    public ClanService(ClanRepository repository, SeasonService seasons, MessageService messages, PaperScheduler scheduler,
                       Supplier<ClanSettings> settings, KumiteLogger log) {
        this.repository = repository;
        this.seasons = seasons;
        this.messages = messages;
        this.scheduler = scheduler;
        this.settings = settings;
        this.log = log;
    }

    /** Loads every clan, then expires invites every second and refreshes the strengths every five minutes. */
    public CompletableFuture<Void> start() {
        ticker = scheduler.runSyncTimer(this::expire, 20, 20);
        return repository.loadAll().thenAcceptAsync(all -> {
            for (Clan clan : all) {
                put(clan);
            }
            loaded = true;
            log.info("Clans: " + all.size() + " loaded");
            Bukkit.getOnlinePlayers().forEach(this::refreshTabName);
            refreshStrength();
            strengthTicker = scheduler.runSyncTimer(this::refreshStrength, 20 * 300, 20 * 300);
        }, scheduler.syncExecutor()).exceptionally(error -> {
            log.error("Could not load the clans", error);
            return null;
        });
    }

    public void shutdown() {
        if (ticker != null) {
            ticker.cancel();
        }
        if (strengthTicker != null) {
            strengthTicker.cancel();
        }
    }

    /** Runs on the main thread for every player whose clan changed (joined, left, new role, disbanded). */
    public void onChange(Consumer<UUID> listener) {
        listeners.add(listener);
    }

    /** Runs on the main thread when a clan is disbanded (before its members are notified). */
    public void onDisband(Consumer<Clan> listener) {
        disbandListeners.add(listener);
    }

    public ClanSettings settings() {
        return settings.get();
    }

    public boolean enabled() {
        return settings.get().enabled();
    }

    // ─── Reading (any thread) ─────────────────────────────────────────────────

    public Optional<Clan> clan(UUID player) {
        Long id = memberOf.get(player);
        return id == null ? Optional.empty() : Optional.ofNullable(clans.get(id));
    }

    public Optional<Clan> clan(long id) {
        return Optional.ofNullable(clans.get(id));
    }

    public Optional<Clan> byTag(String tag) {
        String key = ClanNames.key(tag);
        return clans.values().stream().filter(clan -> clan.tagKey().equals(key)).findFirst();
    }

    /** The player's clan tag, or {@code null}. Safe from the chat thread. */
    public String tagOf(UUID player) {
        return enabled() ? clan(player).map(Clan::tag).orElse(null) : null;
    }

    /** All clans, best first (rating, then strength, then tag). */
    public List<Clan> ranking() {
        return ranking;
    }

    /** 1-based place in the ranking, 0 if unknown. */
    public int rank(Clan clan) {
        List<Clan> list = ranking;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id() == clan.id()) {
                return i + 1;
            }
        }
        return 0;
    }

    /** The average best rating of the strongest members (placed, current season), 0 if none is placed. */
    public int strength(Clan clan) {
        return strength.getOrDefault(clan.id(), 0);
    }

    /** "–" for clans without placed members. */
    public String strengthText(Clan clan) {
        int value = strength(clan);
        return value == 0 ? "–" : String.valueOf(value);
    }

    public List<Invite> invitesFor(Player player) {
        long now = System.currentTimeMillis();
        return invites.getOrDefault(player.getUniqueId(), List.of()).stream()
                .filter(invite -> invite.expiresAt() > now && clans.containsKey(invite.clan())).toList();
    }

    public String roleName(ClanRole role) {
        return messages.raw(switch (role) {
            case LEADER -> Message.CLAN_ROLE_LEADER;
            case OFFICER -> Message.CLAN_ROLE_OFFICER;
            case MEMBER -> Message.CLAN_ROLE_MEMBER;
        });
    }

    // ─── Founding and invites ─────────────────────────────────────────────────

    public void create(Player player, String tag, String name) {
        if (!usable(player)) {
            return;
        }
        String cleanName = name.strip();
        if (clan(player.getUniqueId()).isPresent() || founding.contains(player.getUniqueId())) {
            messages.send(player, Message.CLAN_ALREADY_IN);
            return;
        }
        Optional<ClanNames.Problem> problem = ClanNames.checkTag(tag).or(() -> ClanNames.checkName(cleanName));
        if (problem.isPresent()) {
            switch (problem.get()) {
                case TAG_LENGTH -> messages.send(player, Message.CLAN_TAG_LENGTH, placeholder("min", ClanNames.TAG_MIN),
                        placeholder("max", ClanNames.TAG_MAX));
                case TAG_CHARACTERS -> messages.send(player, Message.CLAN_TAG_CHARACTERS);
                case TAG_RESERVED -> messages.send(player, Message.CLAN_TAG_RESERVED, placeholder("tag", tag));
                case NAME_LENGTH -> messages.send(player, Message.CLAN_NAME_LENGTH,
                        placeholder("min", ClanNames.NAME_MIN), placeholder("max", ClanNames.NAME_MAX));
                case NAME_CHARACTERS -> messages.send(player, Message.CLAN_NAME_CHARACTERS);
            }
            return;
        }
        if (byTag(tag).isPresent()) {
            messages.send(player, Message.CLAN_TAG_TAKEN, placeholder("tag", tag));
            return;
        }
        UUID id = player.getUniqueId();
        founding.add(id);
        repository.create(tag, cleanName, id, player.getName(), System.currentTimeMillis())
                .whenCompleteAsync((created, error) -> {
                    founding.remove(id);
                    if (error != null) {
                        log.error("Could not found the clan " + tag, error);
                        return;
                    }
                    switch (created) {
                        case ClanRepository.Created.Done done -> {
                            put(done.clan());
                            recalculateRanking();
                            messages.send(player, Message.CLAN_CREATED, placeholder("tag", tag),
                                    placeholder("name", cleanName));
                            log.info(player.getName() + " founded the clan [" + tag + "] " + cleanName);
                            changed(List.of(id));
                        }
                        case ClanRepository.Created.TagTaken taken ->
                                messages.send(player, Message.CLAN_TAG_TAKEN, placeholder("tag", tag));
                        case ClanRepository.Created.NameTaken taken ->
                                messages.send(player, Message.CLAN_NAME_TAKEN, placeholder("name", cleanName));
                    }
                }, scheduler.syncExecutor());
    }

    public void invite(Player inviter, Player target) {
        Clan clan = requireRole(inviter, ClanRole::canInvite, Message.CLAN_NOT_OFFICER);
        if (clan == null) {
            return;
        }
        if (inviter.equals(target)) {
            messages.send(inviter, Message.CLAN_INVITE_SELF);
            return;
        }
        Optional<Clan> targetClan = clan(target.getUniqueId());
        if (targetClan.isPresent()) {
            messages.send(inviter, targetClan.get().id() == clan.id() ? Message.CLAN_INVITE_ALREADY_MEMBER
                    : Message.CLAN_INVITE_IN_OTHER_CLAN, placeholder("player", target.getName()));
            return;
        }
        if (clan.size() >= settings.get().maxMembers()) {
            messages.send(inviter, Message.CLAN_FULL, placeholder("max", settings.get().maxMembers()));
            return;
        }
        long seconds = settings.get().inviteTimeout().toSeconds();
        List<Invite> open = invites.computeIfAbsent(target.getUniqueId(), unused -> new ArrayList<>());
        open.removeIf(invite -> invite.clan() == clan.id());
        open.add(new Invite(clan.id(), inviter.getUniqueId(),
                System.currentTimeMillis() + settings.get().inviteTimeout().toMillis()));
        messages.send(inviter, Message.CLAN_INVITE_SENT, placeholder("player", target.getName()),
                placeholder("seconds", seconds));
        messages.send(target, Message.CLAN_INVITE_RECEIVED, placeholder("player", inviter.getName()),
                placeholder("tag", clan.tag()), placeholder("name", clan.name()), placeholder("seconds", seconds),
                runCommand("accept", "/clan accept " + clan.tag()), runCommand("deny", "/clan deny " + clan.tag()));
    }

    /** Accepts the invite of the clan with the tag, or the newest one if {@code tag} is {@code null}. */
    public void accept(Player player, String tag) {
        if (!usable(player)) {
            return;
        }
        Invite invite = invite(player, tag);
        if (invite == null) {
            messages.send(player, Message.CLAN_NO_INVITE, placeholder("tag", tag == null ? "-" : tag));
            return;
        }
        if (clan(player.getUniqueId()).isPresent()) {
            messages.send(player, Message.CLAN_ALREADY_IN);
            return;
        }
        Clan clan = clans.get(invite.clan());
        if (clan.size() >= settings.get().maxMembers()) {
            messages.send(player, Message.CLAN_FULL, placeholder("max", settings.get().maxMembers()));
            return;
        }
        invites.remove(player.getUniqueId());
        ClanMember member = new ClanMember(player.getUniqueId(), player.getName(), ClanRole.MEMBER,
                System.currentTimeMillis());
        Clan changed = clan.withMember(member);
        put(changed);
        write(repository.addMember(clan.id(), member), "add " + player.getName() + " to [" + clan.tag() + "]");
        messages.send(player, Message.CLAN_YOU_JOINED, placeholder("tag", clan.tag()), placeholder("name", clan.name()),
                placeholder("size", changed.size()), placeholder("max", settings.get().maxMembers()));
        broadcast(changed, player.getUniqueId(), Message.CLAN_JOINED, placeholder("player", player.getName()),
                placeholder("size", changed.size()), placeholder("max", settings.get().maxMembers()));
        changed(List.of(player.getUniqueId()));
    }

    public void deny(Player player, String tag) {
        Invite invite = invite(player, tag);
        if (invite == null) {
            messages.send(player, Message.CLAN_NO_INVITE, placeholder("tag", tag == null ? "-" : tag));
            return;
        }
        invites.get(player.getUniqueId()).remove(invite);
        Clan clan = clans.get(invite.clan());
        messages.send(player, Message.CLAN_YOU_DENIED, placeholder("tag", clan.tag()));
        Player inviter = Bukkit.getPlayer(invite.inviter());
        if (inviter != null) {
            messages.send(inviter, Message.CLAN_DENIED, placeholder("player", player.getName()));
        }
    }

    private Invite invite(Player player, String tag) {
        List<Invite> open = invitesFor(player);
        if (tag == null) {
            return open.isEmpty() ? null : open.getLast();
        }
        for (Invite invite : open) {
            if (clans.get(invite.clan()).tagKey().equals(ClanNames.key(tag))) {
                return invite;
            }
        }
        return null;
    }

    private void expire() {
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, List<Invite>> entry : invites.entrySet()) {
            entry.getValue().removeIf(invite -> {
                if (invite.expiresAt() > now) {
                    return false;
                }
                Player inviter = Bukkit.getPlayer(invite.inviter());
                if (inviter != null && clans.containsKey(invite.clan())) {
                    messages.send(inviter, Message.CLAN_INVITE_EXPIRED, placeholder("player", name(entry.getKey())));
                }
                return true;
            });
        }
        invites.values().removeIf(List::isEmpty);
        disbandAsked.values().removeIf(until -> until < now);
    }

    // ─── Members and roles ────────────────────────────────────────────────────

    public void leave(Player player) {
        Clan clan = requireClan(player);
        if (clan == null) {
            return;
        }
        if (clan.leader().player().equals(player.getUniqueId())) {
            if (clan.size() == 1) {
                disbandNow(clan, player);
            } else {
                messages.send(player, Message.CLAN_LEADER_CANNOT_LEAVE);
            }
            return;
        }
        Clan changed = clan.without(player.getUniqueId());
        put(changed);
        memberOf.remove(player.getUniqueId());
        write(repository.removeMember(player.getUniqueId()), "remove " + player.getName() + " from [" + clan.tag() + "]");
        messages.send(player, Message.CLAN_YOU_LEFT, placeholder("tag", clan.tag()));
        broadcast(changed, null, Message.CLAN_LEFT, placeholder("player", player.getName()),
                placeholder("size", changed.size()), placeholder("max", settings.get().maxMembers()));
        changed(List.of(player.getUniqueId()));
    }

    public void kick(Player actor, String targetName) {
        Clan clan = requireRole(actor, role -> role != ClanRole.MEMBER, Message.CLAN_NOT_OFFICER);
        if (clan == null) {
            return;
        }
        ClanMember target = memberNamed(clan, targetName);
        if (target == null) {
            messages.send(actor, Message.CLAN_NOT_MEMBER, placeholder("player", targetName));
            return;
        }
        if (target.player().equals(actor.getUniqueId())) {
            messages.send(actor, Message.CLAN_KICK_SELF);
            return;
        }
        if (!clan.member(actor.getUniqueId()).orElseThrow().role().canKick(target.role())) {
            messages.send(actor, Message.CLAN_CANNOT_KICK, placeholder("player", target.name()));
            return;
        }
        Clan changed = clan.without(target.player());
        put(changed);
        memberOf.remove(target.player());
        write(repository.removeMember(target.player()), "kick " + target.name() + " from [" + clan.tag() + "]");
        Player kicked = Bukkit.getPlayer(target.player());
        if (kicked != null) {
            messages.send(kicked, Message.CLAN_YOU_WERE_KICKED, placeholder("tag", clan.tag()),
                    placeholder("player", actor.getName()));
        }
        broadcast(changed, null, Message.CLAN_KICKED, placeholder("player", target.name()),
                placeholder("size", changed.size()), placeholder("max", settings.get().maxMembers()));
        changed(List.of(target.player()));
    }

    /** Makes a member an officer ({@code up}) or an officer a member again. */
    public void setOfficer(Player actor, String targetName, boolean up) {
        Clan clan = requireRole(actor, ClanRole::canManageRoles, Message.CLAN_NOT_LEADER);
        if (clan == null) {
            return;
        }
        ClanMember target = memberNamed(clan, targetName);
        if (target == null || target.role() == ClanRole.LEADER) {
            messages.send(actor, Message.CLAN_NOT_MEMBER, placeholder("player", targetName));
            return;
        }
        ClanRole role = up ? ClanRole.OFFICER : ClanRole.MEMBER;
        if (target.role() == role) {
            messages.send(actor, up ? Message.CLAN_ALREADY_OFFICER : Message.CLAN_ALREADY_MEMBER,
                    placeholder("player", target.name()));
            return;
        }
        Clan changed = clan.withRole(target.player(), role);
        put(changed);
        write(repository.setRole(target.player(), role), "set the role of " + target.name());
        broadcast(changed, null, up ? Message.CLAN_PROMOTED : Message.CLAN_DEMOTED, placeholder("player", target.name()));
        changed(List.of(target.player()));
    }

    /** Hands the lead to another member. */
    public void transfer(Player actor, String targetName) {
        Clan clan = requireRole(actor, ClanRole::canManageRoles, Message.CLAN_NOT_LEADER);
        if (clan == null) {
            return;
        }
        ClanMember target = memberNamed(clan, targetName);
        if (target == null || target.player().equals(actor.getUniqueId())) {
            messages.send(actor, Message.CLAN_NOT_MEMBER, placeholder("player", targetName));
            return;
        }
        Clan changed = clan.withLeader(target.player());
        put(changed);
        write(repository.transfer(actor.getUniqueId(), target.player()), "hand over [" + clan.tag() + "]");
        broadcast(changed, null, Message.CLAN_NEW_LEADER, placeholder("player", target.name()));
        changed(List.of(actor.getUniqueId(), target.player()));
    }

    /** The leader gives the tag a color ({@code none} takes it away). */
    public void setColor(Player actor, String colorName) {
        Clan clan = requireRole(actor, ClanRole::canManageRoles, Message.CLAN_NOT_LEADER);
        if (clan == null) {
            return;
        }
        ClanColor color = ClanColor.byId(colorName).orElse(null);
        if (color == null && !colorName.equalsIgnoreCase("none")) {
            messages.send(actor, Message.CLAN_COLOR_UNKNOWN, placeholder("colors",
                    String.join(", ", java.util.Arrays.stream(ClanColor.values()).map(ClanColor::id).toList())));
            return;
        }
        Clan changed = clan.withColor(color);
        put(changed);
        write(repository.setColor(clan.id(), color), "color [" + clan.tag() + "]");
        broadcast(changed, null, Message.CLAN_COLOR_SET, tag(changed),
                placeholder("color", color == null ? "none" : color.id()));
        changed(List.copyOf(changed.members().keySet()));
    }

    /** The tag as a placeholder {@code <tag>}: in the clan's color, or plain text (then the message decides). */
    public TagResolver tag(Clan clan) {
        if (clan.color() == null) {
            return placeholder("tag", clan.tag());
        }
        NamedTextColor color = NamedTextColor.NAMES.value(clan.color().id());
        return component("tag", Component.text(clan.tag(), color));
    }

    /** Asks the leader to confirm; {@link #confirmDisband} then dissolves the clan. */
    public void disband(Player actor) {
        Clan clan = requireRole(actor, ClanRole::canManageRoles, Message.CLAN_NOT_LEADER);
        if (clan == null) {
            return;
        }
        disbandAsked.put(clan.id(), System.currentTimeMillis() + DISBAND_CONFIRM_MILLIS);
        messages.send(actor, Message.CLAN_DISBAND_CONFIRM, placeholder("tag", clan.tag()),
                placeholder("seconds", DISBAND_CONFIRM_MILLIS / 1000), runCommand("confirm", "/clan disband confirm"));
    }

    public void confirmDisband(Player actor) {
        Clan clan = requireRole(actor, ClanRole::canManageRoles, Message.CLAN_NOT_LEADER);
        if (clan == null) {
            return;
        }
        Long until = disbandAsked.remove(clan.id());
        if (until == null || until < System.currentTimeMillis()) {
            disband(actor);
            return;
        }
        disbandNow(clan, actor);
    }

    private void disbandNow(Clan clan, Player actor) {
        disbandListeners.forEach(listener -> listener.accept(clan));
        broadcast(clan, null, Message.CLAN_DISBANDED, placeholder("tag", clan.tag()), placeholder("player", actor.getName()));
        clans.remove(clan.id());
        strength.remove(clan.id());
        List<UUID> members = List.copyOf(clan.members().keySet());
        members.forEach(memberOf::remove);
        invites.values().forEach(list -> list.removeIf(invite -> invite.clan() == clan.id()));
        recalculateRanking();
        write(repository.disband(clan.id()), "disband [" + clan.tag() + "]");
        log.info(actor.getName() + " disbanded the clan [" + clan.tag() + "] " + clan.name());
        changed(members);
    }

    // ─── Chat, info, tab list ─────────────────────────────────────────────────

    public void chat(Player player, String text) {
        Clan clan = requireClan(player);
        if (clan == null) {
            return;
        }
        String message = text.strip();
        if (message.isEmpty()) {
            return;
        }
        broadcast(clan, null, Message.CLAN_CHAT, placeholder("tag", clan.tag()), placeholder("player", player.getName()),
                placeholder("message", message));
        log.info("[Clan " + clan.tag() + "] " + player.getName() + ": " + message);
    }

    /** /clan info: the sender's own clan without a tag. */
    public void info(CommandSender sender, String tag) {
        if (!enabled()) {
            messages.send(sender, Message.CLAN_DISABLED);
            return;
        }
        Optional<Clan> clan = tag != null ? byTag(tag)
                : sender instanceof Player player ? clan(player.getUniqueId()) : Optional.empty();
        if (clan.isEmpty()) {
            messages.send(sender, tag == null ? Message.CLAN_NOT_IN : Message.CLAN_UNKNOWN,
                    placeholder("tag", tag == null ? "-" : tag));
            return;
        }
        messages.send(sender, Message.CLAN_INFO, details(clan.get()));
    }

    /** The placeholders of {@link Message#CLAN_INFO} and the menu head. */
    public TagResolver details(Clan clan) {
        ClanRecord record = clan.record();
        return TagResolver.resolver(placeholder("tag", clan.tag()), placeholder("name", clan.name()),
                placeholder("rating", record.displayRating()), placeholder("rank", rank(clan)),
                placeholder("wars", record.wars()), placeholder("wins", record.wins()),
                placeholder("losses", record.losses()), placeholder("draws", record.draws()),
                placeholder("members", clan.size()), placeholder("max", settings.get().maxMembers()),
                placeholder("leader", clan.leader().name()), placeholder("strength", strengthText(clan)));
    }

    /** The chat tag of a player, empty without a clan. Safe from the chat thread. */
    public Component chatTag(UUID player) {
        Clan clan = enabled() ? clan(player).orElse(null) : null;
        return clan == null ? Component.empty() : messages.render(Message.CLAN_CHAT_TAG, tag(clan));
    }

    /**
     * What goes in front of the name above the head: the team (one per clan) and its prefix, or {@code null}
     * without a clan or with name tags switched off.
     */
    public NameTag nameTag(UUID player) {
        Clan clan = enabled() && settings.get().nameTag() ? clan(player).orElse(null) : null;
        return clan == null ? null : new NameTag("kc_" + clan.tagKey(), messages.render(Message.CLAN_CHAT_TAG, tag(clan)));
    }

    /**
     * A clan's name tag.
     *
     * @param team   scoreboard team name, the same for every member
     * @param prefix shown in front of the name
     */
    public record NameTag(String team, Component prefix) {
    }

    /** Puts the clan tag in front of the player's name in the tab list (or takes it away). */
    public void refreshTabName(Player player) {
        Clan clan = settings.get().tabListTag() && enabled() ? clan(player.getUniqueId()).orElse(null) : null;
        if (clan != null) {
            player.playerListName(messages.render(Message.CLAN_TABLIST_NAME, tag(clan),
                    placeholder("player", player.getName())));
            tabNamed.add(player.getUniqueId());
        } else if (tabNamed.remove(player.getUniqueId())) {
            player.playerListName(null);
        }
    }

    /** Keeps the member's name current (renames) and shows the tag in the tab list. */
    public void join(Player player) {
        clan(player.getUniqueId()).ifPresent(clan -> {
            ClanMember member = clan.member(player.getUniqueId()).orElseThrow();
            if (!member.name().equals(player.getName())) {
                put(clan.withMember(member.withName(player.getName())));
            }
        });
        refreshTabName(player);
    }

    public void quit(Player player) {
        tabNamed.remove(player.getUniqueId());
        invites.remove(player.getUniqueId());
    }

    // ─── Ranking ──────────────────────────────────────────────────────────────

    /** A war changed both clans' standing (the war service stores it). */
    void applyRecords(long first, ClanRecord firstRecord, long second, ClanRecord secondRecord) {
        clan(first).ifPresent(clan -> put(clan.withRecord(firstRecord)));
        clan(second).ifPresent(clan -> put(clan.withRecord(secondRecord)));
        recalculateRanking();
    }

    /** Reads the members' best ratings of the active season and recalculates every clan's strength. */
    public void refreshStrength() {
        Optional<Season> season = seasons.active();
        if (season.isEmpty() || clans.isEmpty()) {
            recalculateRanking();
            return;
        }
        repository.bestRatings(season.get().id()).thenAcceptAsync(best -> {
            strength.clear();
            best.forEach((clan, ratings) -> strength.put(clan, strengthOf(ratings)));
            recalculateRanking();
        }, scheduler.syncExecutor()).exceptionally(error -> {
            log.warn("Could not read the clan strengths: " + error);
            return null;
        });
    }

    /** The average of the best {@link #STRENGTH_MEMBERS} ratings, rounded. */
    static int strengthOf(List<Double> ratings) {
        return (int) Math.round(ratings.stream().sorted(Comparator.reverseOrder()).limit(STRENGTH_MEMBERS)
                .mapToDouble(Double::doubleValue).average().orElse(0));
    }

    private void recalculateRanking() {
        List<Clan> list = new ArrayList<>(clans.values());
        list.sort(Comparator.comparingDouble((Clan clan) -> -clan.record().rating())
                .thenComparingInt(clan -> -strength(clan))
                .thenComparing(Clan::tagKey));
        ranking = List.copyOf(list);
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────

    /** Online members of a clan. */
    public List<Player> online(Clan clan) {
        List<Player> players = new ArrayList<>();
        for (ClanMember member : clan.memberList()) {
            Player player = Bukkit.getPlayer(member.player());
            if (player != null) {
                players.add(player);
            }
        }
        return players;
    }

    /** Sends a message to every online member except {@code except}. */
    public void broadcast(Clan clan, UUID except, Message message, TagResolver... placeholders) {
        for (Player player : online(clan)) {
            if (!player.getUniqueId().equals(except)) {
                messages.send(player, message, placeholders);
            }
        }
    }

    /** The player's clan, or {@code null} after telling them why not. */
    Clan requireClan(Player player) {
        if (!usable(player)) {
            return null;
        }
        Clan clan = clan(player.getUniqueId()).orElse(null);
        if (clan == null) {
            messages.send(player, Message.CLAN_NOT_IN);
        }
        return clan;
    }

    /** The player's clan if their role allows something, or {@code null} after telling them why not. */
    Clan requireRole(Player player, java.util.function.Predicate<ClanRole> allowed, Message denied) {
        Clan clan = requireClan(player);
        if (clan == null) {
            return null;
        }
        if (!allowed.test(clan.member(player.getUniqueId()).orElseThrow().role())) {
            messages.send(player, denied);
            return null;
        }
        return clan;
    }

    private boolean usable(CommandSender sender) {
        if (!enabled() || !loaded) {
            messages.send(sender, Message.CLAN_DISABLED);
            return false;
        }
        return true;
    }

    private static ClanMember memberNamed(Clan clan, String name) {
        return clan.members().values().stream().filter(member -> member.name().equalsIgnoreCase(name)).findFirst()
                .orElse(null);
    }

    private void put(Clan clan) {
        clans.put(clan.id(), clan);
        for (UUID member : clan.members().keySet()) {
            memberOf.put(member, clan.id());
        }
    }

    private void write(CompletableFuture<Void> write, String what) {
        write.whenComplete((ignored, error) -> {
            if (error != null) {
                log.error("Could not " + what, error);
            } else {
                log.debug(DebugCategory.STORAGE, () -> "Clans: " + what);
            }
        });
    }

    private void changed(List<UUID> players) {
        for (UUID player : players) {
            Player online = Bukkit.getPlayer(player);
            if (online != null) {
                refreshTabName(online);
            }
            listeners.forEach(listener -> listener.accept(player));
        }
    }

    static String name(UUID player) {
        Player online = Bukkit.getPlayer(player);
        if (online != null) {
            return online.getName();
        }
        String name = Bukkit.getOfflinePlayer(player).getName();
        return name != null ? name : player.toString().substring(0, 8);
    }
}
