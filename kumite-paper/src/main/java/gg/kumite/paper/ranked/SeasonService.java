package gg.kumite.paper.ranked;

import gg.kumite.core.log.KumiteLogger;
import gg.kumite.core.rating.Belt;
import gg.kumite.core.rating.BeltLadder;
import gg.kumite.core.scheduler.TaskHandle;
import gg.kumite.paper.config.RankedSettings;
import gg.kumite.paper.config.RankedSettings.SeasonReward;
import gg.kumite.paper.kit.KitService;
import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.scheduler.PaperScheduler;
import gg.kumite.paper.storage.RatingRepository;
import gg.kumite.paper.storage.Season;
import gg.kumite.paper.storage.SeasonRepository;
import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import org.bukkit.Bukkit;

/**
 * Ranked seasons: exactly one is active at a time (created automatically on the first start). Starting a new season
 * ends the active one, runs its rewards and copies every rating soft-reset into the new season.
 */
public final class SeasonService {

    /** Reward commands dispatched per tick at the end of a season. */
    private static final int COMMANDS_PER_TICK = 20;

    private final SeasonRepository repository;
    private final RatingRepository ratings;
    private final KitService kits;
    private final Supplier<RankedSettings> settings;
    private final PaperScheduler scheduler;
    private final KumiteLogger log;
    private final List<Runnable> listeners = new ArrayList<>();
    private final Deque<String> pendingCommands = new ArrayDeque<>();
    private volatile List<Season> seasons = List.of();
    private TaskHandle dispatcher;

    public SeasonService(SeasonRepository repository, RatingRepository ratings, KitService kits,
                         Supplier<RankedSettings> settings, PaperScheduler scheduler, KumiteLogger log) {
        this.repository = repository;
        this.ratings = ratings;
        this.kits = kits;
        this.settings = settings;
        this.scheduler = scheduler;
        this.log = log;
    }

    /** Loads the seasons; creates the first one on a fresh install. Startup only (blocking). */
    public void startBlocking() throws SQLException {
        seasons = repository.loadBlocking();
        if (seasons.isEmpty()) {
            RankedSettings current = settings.get();
            repository.start(current.firstSeasonName(), System.currentTimeMillis(), null, current.softReset(),
                    current.rules()).join();
            seasons = repository.loadBlocking();
            log.info("Created the first ranked season: " + current.firstSeasonName());
        }
    }

    /** Runs after a season started or ended (on the main thread). */
    public void onChange(Runnable listener) {
        listeners.add(listener);
    }

    public Optional<Season> active() {
        return seasons.stream().filter(Season::active).findFirst();
    }

    /** All seasons, oldest first. */
    public List<Season> all() {
        return seasons;
    }

    public Optional<Season> season(int id) {
        return seasons.stream().filter(season -> season.id() == id).findFirst();
    }

    /** The season before/after {@code id} (for browsing leaderboards). */
    public Optional<Season> neighbour(int id, int direction) {
        for (int i = 0; i < seasons.size(); i++) {
            if (seasons.get(i).id() == id) {
                int other = i + direction;
                return other >= 0 && other < seasons.size() ? Optional.of(seasons.get(other)) : Optional.empty();
            }
        }
        return Optional.empty();
    }

    /**
     * Starts a new season. Ratings are copied soft-reset from the active season, or from the latest one if ranked
     * is between seasons. Completes on the main thread.
     */
    public CompletableFuture<SeasonRepository.Started> start(String name) {
        RankedSettings current = settings.get();
        Season previous = active().orElse(seasons.isEmpty() ? null : seasons.getLast());
        boolean endsActive = previous != null && previous.active();
        return repository.start(name, System.currentTimeMillis(), previous, current.softReset(), current.rules())
                .thenCompose(started -> repository.load().thenApplyAsync(loaded -> {
                    seasons = loaded;
                    listeners.forEach(Runnable::run);
                    if (endsActive) {
                        reward(started.previous());
                    }
                    return started;
                }, scheduler.syncExecutor()));
    }

    /**
     * Ends the active season; ranked pauses until the next one starts.
     *
     * @return the ended season, empty if none was active
     */
    public CompletableFuture<Optional<Season>> end() {
        Optional<Season> ending = active();
        if (ending.isEmpty()) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        long now = System.currentTimeMillis();
        return repository.end(now).thenCompose(ignored -> repository.load()).thenApplyAsync(loaded -> {
            Season ended = new Season(ending.get().id(), ending.get().name(), ending.get().startsAt(), now, false);
            seasons = loaded;
            listeners.forEach(Runnable::run);
            reward(ended);
            return Optional.of(ended);
        }, scheduler.syncExecutor());
    }

    /** Collects the reward commands of an ended season (off the main thread) and runs them spread over ticks. */
    private void reward(Season ended) {
        List<SeasonReward> rewards = settings.get().rewards();
        if (rewards.isEmpty()) {
            return;
        }
        BeltLadder ladder = settings.get().belts();
        List<CompletableFuture<List<String>>> perKit = new ArrayList<>();
        for (LoadedKit kit : kits.kits()) {
            perKit.add(ratings.top(ended.id(), kit.id(), Integer.MAX_VALUE).thenApply(entries -> {
                List<String> commands = new ArrayList<>();
                for (RatingRepository.LeaderboardEntry entry : entries) {
                    Belt belt = ladder.belt(entry.rating().rating());
                    for (SeasonReward reward : rewards) {
                        boolean top = reward.top() > 0 && entry.position() <= reward.top();
                        boolean beltReached = reward.belt() != null && reachedBelt(ladder, belt, reward.belt());
                        if (top || beltReached) {
                            for (String command : reward.commands()) {
                                commands.add(command
                                        .replace("{player}", entry.name())
                                        .replace("{uuid}", entry.player().toString())
                                        .replace("{kit}", kit.id())
                                        .replace("{belt}", belt.name())
                                        .replace("{rank}", String.valueOf(entry.position()))
                                        .replace("{rating}", String.valueOf(entry.rating().displayRating()))
                                        .replace("{season}", ended.name()));
                            }
                        }
                    }
                }
                return commands;
            }));
        }
        CompletableFuture.allOf(perKit.toArray(CompletableFuture[]::new)).whenCompleteAsync((ignored, error) -> {
            if (error != null) {
                log.error("Could not collect the rewards of " + ended.name(), error);
                return;
            }
            int count = 0;
            for (CompletableFuture<List<String>> commands : perKit) {
                pendingCommands.addAll(commands.join());
                count += commands.join().size();
            }
            log.info("Season " + ended.name() + " ended: running " + count + " reward command(s)");
            dispatchPending();
        }, scheduler.syncExecutor());
    }

    private static boolean reachedBelt(BeltLadder ladder, Belt reached, String required) {
        List<Belt> belts = ladder.belts();
        int requiredIndex = -1;
        for (int i = 0; i < belts.size(); i++) {
            if (belts.get(i).name().equalsIgnoreCase(required)) {
                requiredIndex = i;
            }
        }
        return requiredIndex >= 0 && belts.indexOf(reached) >= requiredIndex;
    }

    private void dispatchPending() {
        if (dispatcher != null || pendingCommands.isEmpty()) {
            return;
        }
        dispatcher = scheduler.runSyncTimer(() -> {
            for (int i = 0; i < COMMANDS_PER_TICK && !pendingCommands.isEmpty(); i++) {
                String command = pendingCommands.pollFirst();
                try {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command.startsWith("/") ? command.substring(1) : command);
                } catch (RuntimeException e) {
                    log.warn("Season reward command failed: '" + command + "' (" + e.getMessage() + ")");
                }
            }
            if (pendingCommands.isEmpty()) {
                dispatcher.cancel();
                dispatcher = null;
            }
        }, 1, 1);
    }

    /** A season name for commands: 1-64 visible characters. */
    public static boolean isValidName(String name) {
        return !name.isBlank() && name.length() <= 64 && name.strip().equals(name)
                && name.chars().noneMatch(Character::isISOControl) && !name.toLowerCase(Locale.ROOT).contains("<");
    }
}
