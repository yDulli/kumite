package gg.kumite.core.kit;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The rules of a kit room: a player's inventory may hold the kit's own items (at most as many as the kit has) plus
 * any number of items from the kit's pool. Items are compared by an identity (the platform uses a hash of the item
 * without its amount), so this check is platform-free.
 */
public final class KitRoom {

    /**
     * An inventory stack.
     *
     * @param identity what the item is, regardless of the amount
     * @param amount   stack size
     */
    public record Stack(String identity, int amount) {
    }

    private final Map<String, Integer> kitAmounts;
    private final Set<String> pool;

    /**
     * @param kitItems the kit's own stacks
     * @param pool     identities players may add freely
     */
    public KitRoom(List<Stack> kitItems, Set<String> pool) {
        Map<String, Integer> amounts = new HashMap<>();
        for (Stack stack : kitItems) {
            amounts.merge(stack.identity(), stack.amount(), Integer::sum);
        }
        this.kitAmounts = Map.copyOf(amounts);
        this.pool = Set.copyOf(pool);
    }

    /** Whether the stacks only contain kit items (not more than the kit has) and pool items. */
    public boolean allows(List<Stack> stacks) {
        Map<String, Integer> used = new HashMap<>();
        for (Stack stack : stacks) {
            if (stack.amount() <= 0 || pool.contains(stack.identity())) {
                continue;
            }
            int allowed = kitAmounts.getOrDefault(stack.identity(), 0);
            if (used.merge(stack.identity(), stack.amount(), Integer::sum) > allowed) {
                return false;
            }
        }
        return true;
    }

    public boolean inPool(String identity) {
        return pool.contains(identity);
    }
}
