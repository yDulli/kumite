package gg.kumite.paper.match;

import gg.kumite.core.match.CombatStats;
import gg.kumite.core.match.EndReason;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.inventory.ItemStack;

/**
 * A finished match as shown in the summary and the inventory view.
 *
 * @param id             match id
 * @param kitId          kit id
 * @param kitName        kit display name (MiniMessage)
 * @param arenaName      arena display name (MiniMessage)
 * @param durationMillis fight time
 * @param reason         why it ended
 * @param winner         winning team, -1 for draws and aborts
 * @param score          rounds like "2–1"
 * @param players        every participant
 */
public record FinishedMatch(String id, String kitId, String kitName, String arenaName, long durationMillis,
                            EndReason reason, int winner, String score, List<PlayerResult> players) {

    public FinishedMatch {
        players = List.copyOf(players);
    }

    /**
     * One player's end state.
     *
     * @param items  the 41 inventory slots at the end ({@code null} = empty), or {@code null} if unknown
     * @param health health at the end, -1 if unknown
     * @param food   food level at the end, -1 if unknown
     */
    public record PlayerResult(UUID uuid, String name, int team, double health, int food,
                               CombatStats.Summary stats, ItemStack[] items) {
    }

    public Optional<PlayerResult> player(UUID uuid) {
        return players.stream().filter(player -> player.uuid().equals(uuid)).findFirst();
    }

    /** Names of the winning team, comma separated; empty for draws and aborts. */
    public String winnerNames() {
        return String.join(", ", players.stream().filter(player -> player.team() == winner).map(PlayerResult::name).toList());
    }
}
