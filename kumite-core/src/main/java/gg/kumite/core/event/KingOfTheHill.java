package gg.kumite.core.event;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * King of the hill: every second, the one player alone on the hill gets a point; the first to reach the target
 * wins. Nobody scores while the hill is empty or contested.
 */
public final class KingOfTheHill {

    private final int target;
    private final Map<UUID, Integer> points = new LinkedHashMap<>();

    public KingOfTheHill(int target) {
        if (target < 1) {
            throw new IllegalArgumentException("target must be positive");
        }
        this.target = target;
    }

    /**
     * One second passed.
     *
     * @param onHill the standing players inside the hill right now
     * @return the winner, once someone reached the target
     */
    public Optional<UUID> second(Collection<UUID> onHill) {
        if (onHill.size() != 1) {
            return Optional.empty();
        }
        UUID holder = onHill.iterator().next();
        int score = points.merge(holder, 1, Integer::sum);
        return score >= target ? Optional.of(holder) : Optional.empty();
    }

    public int points(UUID player) {
        return points.getOrDefault(player, 0);
    }

    /** Points of everyone who scored, in the order they first scored. */
    public Map<UUID, Integer> points() {
        return Map.copyOf(points);
    }

    public int target() {
        return target;
    }
}
