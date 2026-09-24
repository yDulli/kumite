package gg.kumite.paper.match;

import gg.kumite.core.arena.BlockPositions;
import gg.kumite.core.match.CombatStats;
import gg.kumite.core.match.MatchCore;
import gg.kumite.core.match.MatchState;
import gg.kumite.core.rating.PlayerRating;
import gg.kumite.core.scheduler.TaskHandle;
import gg.kumite.core.util.LongHashSet;
import gg.kumite.paper.arena.ArenaInstance;
import gg.kumite.paper.kit.LoadedKit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * One running match: the platform-free rules ({@link MatchCore}) plus everything that lives on the server – arena
 * instance, participants with their statistics, spectators and the current timer. Main thread only.
 */
public final class Match {

    /** How the match came about. */
    public enum Origin {
        QUEUE,
        DUEL
    }

    /** A player of the match. */
    public static final class Participant {

        private final UUID uuid;
        private final String name;
        private final int team;
        private final CombatStats stats = new CombatStats();
        private int kills;
        private int deaths;
        private UUID lastAttacker;
        private long lastAttackedAt;
        private ItemStack[] finalItems;
        private double finalHealth;
        private int finalFood;
        private boolean left;

        Participant(UUID uuid, String name, int team) {
            this.uuid = uuid;
            this.name = name;
            this.team = team;
        }

        public UUID uuid() {
            return uuid;
        }

        public String name() {
            return name;
        }

        public int team() {
            return team;
        }

        public CombatStats stats() {
            return stats;
        }

        /** Whether the player left the match (quit, /leave). */
        public boolean hasLeft() {
            return left;
        }

        void markLeft() {
            left = true;
        }

        public int kills() {
            return kills;
        }

        public int deaths() {
            return deaths;
        }

        /** Remembers who hit this player last (credited with the kill if the player is defeated soon after). */
        public void attackedBy(UUID attacker, long now) {
            lastAttacker = attacker;
            lastAttackedAt = now;
        }

        /** Remembers the player's items, health and food as the end state shown in the summary. */
        void capture(Player player, boolean defeated) {
            finalItems = Arrays.stream(player.getInventory().getContents())
                    .map(item -> item == null || item.isEmpty() ? null : item.clone())
                    .toArray(ItemStack[]::new);
            finalHealth = defeated ? 0 : player.getHealth();
            finalFood = player.getFoodLevel();
        }

        ItemStack[] finalItems() {
            return finalItems;
        }

        double finalHealth() {
            return finalHealth;
        }

        int finalFood() {
            return finalFood;
        }
    }

    /** A kill counts for the last attacker if the defeat follows within this time (e.g. knocked off in Sumo). */
    private static final long KILL_CREDIT_MILLIS = 15_000;

    private final String id;
    private final LoadedKit kit;
    private final String arenaId;
    private final Origin origin;
    private final Ranked ranked;
    private final MatchCore core;
    private final long createdAt;
    private final Map<UUID, Participant> participants = new LinkedHashMap<>();
    private final Set<UUID> spectators = new LinkedHashSet<>();
    private final LongHashSet placedBlocks = new LongHashSet();
    private ArenaInstance arena;
    private long fightStartedAt;
    private long deadline = Long.MAX_VALUE;
    private double fallLevel = Double.NEGATIVE_INFINITY;
    private TaskHandle timer;

    /**
     * Ranked details of a match.
     *
     * @param season  season id
     * @param ratings every player's rating when the match started
     */
    public record Ranked(int season, Map<UUID, PlayerRating> ratings) {

        public Ranked {
            ratings = Map.copyOf(ratings);
        }
    }

    Match(String id, LoadedKit kit, String arenaId, Origin origin, Ranked ranked, List<List<Player>> teams,
          long createdAt) {
        this.id = id;
        this.kit = kit;
        this.arenaId = arenaId;
        this.origin = origin;
        this.ranked = ranked;
        this.createdAt = createdAt;
        List<List<UUID>> ids = new ArrayList<>();
        for (int team = 0; team < teams.size(); team++) {
            List<UUID> members = new ArrayList<>();
            for (Player player : teams.get(team)) {
                participants.put(player.getUniqueId(), new Participant(player.getUniqueId(), player.getName(), team));
                members.add(player.getUniqueId());
            }
            ids.add(members);
        }
        this.core = new MatchCore(ids, kit.kit().rounds());
    }

    public String id() {
        return id;
    }

    public LoadedKit kit() {
        return kit;
    }

    public String arenaId() {
        return arenaId;
    }

    public Origin origin() {
        return origin;
    }

    public boolean isRanked() {
        return ranked != null;
    }

    /** Ranked details, or {@code null} for unranked matches. */
    public Ranked ranked() {
        return ranked;
    }

    /** Counts a defeat: a death for the player, a kill for whoever hit them last (or the only opponent). */
    void recordDefeat(UUID victim, long now) {
        Participant defeated = participants.get(victim);
        if (defeated == null) {
            return;
        }
        defeated.deaths++;
        Participant killer = null;
        if (defeated.lastAttacker != null && now - defeated.lastAttackedAt <= KILL_CREDIT_MILLIS) {
            killer = participants.get(defeated.lastAttacker);
        }
        if (killer == null) {
            List<Participant> opponents = participants.values().stream()
                    .filter(participant -> participant.team() != defeated.team()).toList();
            killer = opponents.size() == 1 ? opponents.getFirst() : null;
        }
        if (killer != null && killer.team() != defeated.team()) {
            killer.kills++;
        }
    }

    public MatchCore core() {
        return core;
    }

    public MatchState state() {
        return core.state();
    }

    public long createdAt() {
        return createdAt;
    }

    /** The arena instance, {@code null} until it is ready. */
    public ArenaInstance arena() {
        return arena;
    }

    void arena(ArenaInstance arena) {
        this.arena = arena;
        double lowestSpawn = Double.POSITIVE_INFINITY;
        for (int i = 0; i < arena.arena().definition().spawns().size(); i++) {
            lowestSpawn = Math.min(lowestSpawn, arena.spawn(i).getY());
        }
        // Sumo: a player whose feet are 1.5 blocks below the lowest spawn has left the platform.
        this.fallLevel = lowestSpawn - 1.5;
    }

    /** Height below which a player loses the round in kits with the {@code fall} win condition. */
    public double fallLevel() {
        return fallLevel;
    }

    public Participant participant(UUID player) {
        return participants.get(player);
    }

    public Collection<Participant> participants() {
        return Collections.unmodifiableCollection(participants.values());
    }

    /** Whether two players are in the same team. */
    public boolean sameTeam(UUID a, UUID b) {
        Participant first = participants.get(a);
        Participant second = participants.get(b);
        return first != null && second != null && first.team() == second.team();
    }

    public Set<UUID> spectators() {
        return spectators;
    }

    /** Remembers a block placed by a player, so it may be broken again (only placed blocks can be broken). */
    public void placed(int x, int y, int z) {
        placedBlocks.add(BlockPositions.pack(x, y, z));
    }

    public boolean wasPlaced(int x, int y, int z) {
        return placedBlocks.contains(BlockPositions.pack(x, y, z));
    }

    void clearPlacedBlocks() {
        placedBlocks.clear();
    }

    /** Epoch millis of the first "Hajime!", 0 before. */
    public long fightStartedAt() {
        return fightStartedAt;
    }

    /** Epoch millis when the maximum duration is reached. */
    long deadline() {
        return deadline;
    }

    void fightStarted(long now) {
        if (fightStartedAt == 0) {
            fightStartedAt = now;
            deadline = now + kit.kit().rules().maxDuration().toMillis();
        }
    }

    /** Replaces the running timer (countdown, round break, end delay), cancelling the previous one. */
    void timer(TaskHandle timer) {
        cancelTimer();
        this.timer = timer;
    }

    void cancelTimer() {
        if (timer != null) {
            timer.cancel();
            timer = null;
        }
    }

    /** Current score like "2–1". */
    public String score() {
        StringBuilder score = new StringBuilder();
        for (int team = 0; team < core.teams().size(); team++) {
            if (team > 0) {
                score.append('–');
            }
            score.append(core.score(team));
        }
        return score.toString();
    }
}
