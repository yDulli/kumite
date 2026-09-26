package gg.kumite.paper.match;

import gg.kumite.core.match.CombatStats;
import gg.kumite.core.match.EndReason;
import gg.kumite.core.rating.Belt;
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
 * @param rematchCommand command of the rematch button for fights that are no duel (bots), or {@code null}
 * @param stored         the match is stored (and has a page); bot fights are not
 */
public record FinishedMatch(String id, String kitId, String kitName, String arenaName, long durationMillis,
                            EndReason reason, int winner, String score, boolean ranked, List<PlayerResult> players,
                            String rematchCommand, boolean stored) {

    public FinishedMatch {
        players = List.copyOf(players);
    }

    /**
     * One player's end state.
     *
     * @param items  the 41 inventory slots at the end ({@code null} = empty), or {@code null} if unknown
     * @param health health at the end, -1 if unknown
     * @param food   food level at the end, -1 if unknown
     * @param rating the rating change of a ranked match, or {@code null}
     */
    public record PlayerResult(UUID uuid, String name, int team, double health, int food,
                               CombatStats.Summary stats, ItemStack[] items, RatingLine rating) {
    }

    /**
     * What a ranked match did to a player's rating.
     *
     * @param placementsLeft placement games still to play after this match
     * @param belt           belt after the match
     * @param promoted       reached a higher belt
     * @param justPlaced     this was the last placement game
     * @param factor         share of the rating change that counted (repeated opponent)
     */
    public record RatingLine(int before, int after, int placementsLeft, Belt belt, boolean promoted,
                             boolean justPlaced, double factor) {
    }

    public Optional<PlayerResult> player(UUID uuid) {
        return players.stream().filter(player -> player.uuid().equals(uuid)).findFirst();
    }

    /** Names of the winning team, comma separated; empty for draws and aborts. */
    public String winnerNames() {
        return String.join(", ", players.stream().filter(player -> player.team() == winner).map(PlayerResult::name).toList());
    }
}
